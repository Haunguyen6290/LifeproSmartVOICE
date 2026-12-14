package com.lifepro.smartvoice.telemetry

import android.app.DownloadManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.util.Log
import androidx.core.content.FileProvider
import com.lifepro.smartvoice.BuildConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

/**
 * V2.6.12: tự kiểm tra bản mới (OTA nội bộ, không qua CH Play).
 * - Hỏi ngầm bảng app_releases: bản active mới nhất có version_code > hiện tại không.
 * - Nếu có: tải APK về Download/, hiện 1 dialog hệ thống "Có bản mới, bấm để cài".
 * - Không ép cài ngầm (Android cấm cài app không qua tay người dùng, trừ device owner/root).
 * - Chạy ngầm, chỉ hiện UI đúng lúc có bản mới. Gọi từ TelemetryScheduler.kick().
 */
object AppUpdater {
    private const val TAG = "AppUpdater"
    private const val CHECK_COOLDOWN_MS = 15L * 60L * 1000L // 15 phút
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val checking = AtomicBoolean(false)
    private val lastCheckedAtMs = AtomicLong(0L)

    /** app_id gửi lên Supabase: 'lifepro' (bản JIDO ghi đè thành 'jido'). */
    var appId: String = "lifepro"

    fun check(context: Context, force: Boolean = false) {
        val now = System.currentTimeMillis()
        if (!force && now - lastCheckedAtMs.get() < CHECK_COOLDOWN_MS) {
            Log.d(TAG, "Vừa kiểm tra cập nhật gần đây, bỏ qua")
            return
        }
        if (!checking.compareAndSet(false, true)) {
            Log.d(TAG, "Đang có luồng kiểm tra cập nhật khác chạy, bỏ qua")
            return
        }
        val appCtx = context.applicationContext
        scope.launch {
            try {
                lastCheckedAtMs.set(System.currentTimeMillis())
                val rel = fetchLatest(appCtx) ?: return@launch
                if (rel.versionCode <= BuildConfig.VERSION_CODE) {
                    Log.d(TAG, "Đang ở bản mới nhất (${BuildConfig.VERSION_CODE})")
                    return@launch
                }
                Log.i(TAG, "Có bản mới: ${rel.versionName} (code ${rel.versionCode}), force=${rel.force}")
                val file = downloadApk(appCtx, rel) ?: return@launch
                withContext(Dispatchers.Main) { promptInstall(appCtx, file, rel) }
            } catch (e: Exception) {
                Log.w(TAG, "check update: ${e.message}")
            } finally {
                checking.set(false)
            }
        }
    }

    private data class Release(
        val versionCode: Int,
        val versionName: String,
        val apkPath: String,
        val notes: String,
        val force: Boolean
    )

    private fun supabaseUrl(): String = try { BuildConfig.SUPABASE_URL } catch (_: Exception) { "" }
    private fun supabaseKey(): String = try { BuildConfig.SUPABASE_KEY } catch (_: Exception) { "" }

    /** Lấy bản active mới nhất của app này. */
    private suspend fun fetchLatest(appCtx: Context): Release? = withContext(Dispatchers.IO) {
        val key = supabaseKey()
        if (key.isBlank() || supabaseUrl().isBlank()) return@withContext null
        val url = URL("${supabaseUrl()}/rest/v1/app_releases?app_id=eq.$appId&is_active=eq.true&order=version_code.desc&limit=1")
        val conn = (url.openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            setRequestProperty("apikey", key)
            setRequestProperty("Authorization", "Bearer $key")
            connectTimeout = 15000
            readTimeout = 15000
        }
        try {
            if (conn.responseCode !in 200..299) {
                Log.w(TAG, "releases HTTP ${conn.responseCode}")
                return@withContext null
            }
            val body = conn.inputStream.bufferedReader().readText()
            val arr = JSONArray(body)
            if (arr.length() == 0) return@withContext null
            val o = arr.getJSONObject(0)
            Release(
                versionCode = o.getInt("version_code"),
                versionName = o.getString("version_name"),
                apkPath = o.getString("apk_path"),
                notes = o.optString("release_notes", ""),
                force = o.optBoolean("force_update", false)
            )
        } finally {
            conn.disconnect()
        }
    }

    /** Tải APK bằng DownloadManager (tự resume, hiện % trong notification hệ thống). */
    private suspend fun fetchDownloadUrl(apkPath: String): String? = withContext(Dispatchers.IO) {
        // Bucket 'apks' là Private nên ký URL tạm bằng service_role key qua Storage API.
        // Đơn giản nhất: dùng public URL nếu bucket để Public; nếu Private thì endpoint createSignedUrl.
        val key = supabaseKey()
        val url = URL("${supabaseUrl()}/storage/v1/object/sign/apks/$apkPath")
        val conn = (url.openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            setRequestProperty("apikey", key)
            setRequestProperty("Authorization", "Bearer $key")
            setRequestProperty("Content-Type", "application/json")
            doOutput = true
            connectTimeout = 15000
            readTimeout = 15000
        }
        try {
            conn.outputStream.use { it.write("""{"expiresIn":3600}""".toByteArray()) }
            if (conn.responseCode !in 200..299) {
                Log.w(TAG, "sign URL HTTP ${conn.responseCode}: ${conn.errorStream?.bufferedReader()?.readText()}")
                return@withContext null
            }
            val body = conn.inputStream.bufferedReader().readText()
            val signed = org.json.JSONObject(body).optString("signedURL", "")
            if (signed.isBlank()) return@withContext null
            "${supabaseUrl()}/storage/v1$signed"
        } finally {
            conn.disconnect()
        }
    }

    private suspend fun downloadApk(appCtx: Context, rel: Release): File? = withContext(Dispatchers.IO) {
        val rawName = rel.apkPath.substringAfterLast("/").ifBlank { "update_${rel.versionCode}.apk" }
        val fileName = "ota_c${rel.versionCode}_$rawName"
        val dest = File(appCtx.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS), fileName)
        if (dest.exists() && dest.length() > 0) {
            // Xác thực file APK đã tải trước đó còn nguyên vẹn (không bị lỗi/tải dở)
            val validInfo = try { appCtx.packageManager.getPackageArchiveInfo(dest.absolutePath, 0) } catch (_: Exception) { null }
            if (validInfo != null) {
                Log.d(TAG, "APK đã tải trước đó (hợp lệ): $dest")
                return@withContext dest
            } else {
                Log.w(TAG, "APK cũ bị hỏng/tải dở, xóa để tải lại: $dest")
                try { dest.delete() } catch (_: Exception) {}
            }
        }
        val dlUrl = fetchDownloadUrl(rel.apkPath) ?: return@withContext null
        try {
            val dm = appCtx.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
            val req = DownloadManager.Request(Uri.parse(dlUrl))
                .setTitle("Tải bản mới ${rel.versionName}")
                .setDescription("Lifepro SmartVOICE ${rel.versionName}")
                .setDestinationUri(Uri.fromFile(dest))
                .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE)
                .setAllowedOverMetered(true)
            val id = dm.enqueue(req)
            // Chờ tải xong (tối đa ~10 phút), kiểm tra mỗi 2s
            repeat(300) {
                kotlinx.coroutines.delay(2000)
                val q = dm.query(DownloadManager.Query().setFilterById(id))
                try {
                    if (q.moveToFirst()) {
                        val status = q.getInt(q.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS))
                        if (status == DownloadManager.STATUS_SUCCESSFUL) return@withContext dest
                        if (status == DownloadManager.STATUS_FAILED) {
                            Log.w(TAG, "Download thất bại")
                            return@withContext null
                        }
                    }
                } finally {
                    q.close()
                }
            }
            Log.w(TAG, "Download quá lâu, bỏ qua")
            null
        } catch (e: Exception) {
            Log.w(TAG, "download: ${e.message}")
            null
        }
    }

    /** Mở màn hình cài đặt APK của hệ thống — người dùng bấm "Cài đặt" 1 cái. */
    private fun promptInstall(appCtx: Context, file: File, rel: Release) {
        try {
            val uri = FileProvider.getUriForFile(appCtx, "${appCtx.packageName}.fileprovider", file)
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            // Nếu là bản ép (force) mà box cho phép overlay thì mở ngay; bản thường cũng mở ngay
            // vì DownloadManager đã báo xong — người dùng bấm vào là cài.
            appCtx.startActivity(intent)
            Log.i(TAG, "Đã mở màn hình cài đặt ${rel.versionName}")
        } catch (e: Exception) {
            Log.w(TAG, "promptInstall: ${e.message}")
            // Rơi xuống: mở thư mục Download để người dùng bấm tay
            try {
                val fallback = Intent(DownloadManager.ACTION_VIEW_DOWNLOADS).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                appCtx.startActivity(fallback)
            } catch (_: Exception) {}
        }
    }

    /** Dọn file APK cũ (versionCode <= bản đang chạy) để tránh đầy bộ nhớ box. */
    fun cleanupOldApks(context: Context) {
        try {
            val dir = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: return
            val pm = context.packageManager
            val curCode = BuildConfig.VERSION_CODE.toLong()
            dir.listFiles { f -> f.isFile && f.name.endsWith(".apk") }?.forEach { f ->
                try {
                    val pkgInfo = pm.getPackageArchiveInfo(f.absolutePath, 0)
                    val apkCode: Long? = if (pkgInfo != null) {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                            pkgInfo.longVersionCode
                        } else {
                            @Suppress("DEPRECATION")
                            pkgInfo.versionCode.toLong()
                        }
                    } else {
                        Regex("""ota_c(\d+)_""").find(f.name)?.groupValues?.getOrNull(1)?.toLongOrNull()
                    }
                    if (apkCode != null && apkCode <= curCode) {
                        f.delete()
                    }
                } catch (_: Exception) {}
            }
        } catch (_: Exception) {}
    }
}
