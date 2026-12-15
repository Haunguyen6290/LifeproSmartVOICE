package com.lifepro.smartvoice.telemetry

import android.app.DownloadManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.Settings
import android.util.Log
import androidx.core.content.FileProvider
import com.lifepro.smartvoice.BuildConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

/**
 * V3.0.5: OTA tự động qua GitHub Releases (giống MVtube — không cần API key, không lộ secret).
 * - Hỏi ngầm: GET https://api.github.com/repos/Haunguyen6290/LifeproSmartVOICE/releases/latest
 * - So sánh tag_name (VD "v3.0.6") với BuildConfig.VERSION_NAME.
 * - Nếu mới hơn: tải file .apk từ release assets bằng DownloadManager, xác thực APK rồi mở trình cài đặt.
 * - Hỗ trợ cả kiểm tra ngầm (cooldown 15 phút) lẫn kiểm tra thủ công từ nút trong Cài đặt.
 */
object AppUpdater {
    private const val TAG = "AppUpdater"
    private const val GITHUB_REPO = "Haunguyen6290/LifeproSmartVOICE"
    private const val LATEST_RELEASE_API = "https://api.github.com/repos/$GITHUB_REPO/releases/latest"
    private const val CHECK_COOLDOWN_MS = 15L * 60L * 1000L // 15 phút

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val checking = AtomicBoolean(false)
    private val lastCheckedAtMs = AtomicLong(0L)

    data class Release(
        val versionName: String,
        val downloadUrl: String,
        val fileName: String,
        val notes: String
    )

    /**
     * Kiểm tra bản mới.
     * @param force true khi người dùng bấm nút "Kiểm tra cập nhật" (bỏ qua cooldown).
     * @param onStatus callback chạy trên Main thread để hiển thị trạng thái (tùy chọn).
     */
    fun check(context: Context, force: Boolean = false, onStatus: ((String) -> Unit)? = null) {
        val now = System.currentTimeMillis()
        if (!force && now - lastCheckedAtMs.get() < CHECK_COOLDOWN_MS) {
            Log.d(TAG, "Vừa kiểm tra cập nhật gần đây, bỏ qua")
            return
        }
        if (!checking.compareAndSet(false, true)) {
            Log.d(TAG, "Đang có luồng kiểm tra cập nhật khác chạy, bỏ qua")
            if (force && onStatus != null) {
                scope.launch(Dispatchers.Main) { onStatus("Đang kiểm tra cập nhật...") }
            }
            return
        }
        val appCtx = context.applicationContext
        scope.launch {
            try {
                lastCheckedAtMs.set(System.currentTimeMillis())
                val rel = fetchLatestFromGitHub()
                if (rel == null) {
                    if (force && onStatus != null) {
                        withContext(Dispatchers.Main) { onStatus("Đang ở bản mới nhất (${BuildConfig.VERSION_NAME})") }
                    }
                    return@launch
                }
                Log.i(TAG, "Có bản mới từ GitHub: ${rel.versionName} (${rel.fileName})")
                if (onStatus != null) {
                    withContext(Dispatchers.Main) { onStatus("Tìm thấy bản mới v${rel.versionName}, đang tải...") }
                }
                val file = downloadApk(appCtx, rel)
                if (file == null) {
                    if (force && onStatus != null) {
                        withContext(Dispatchers.Main) { onStatus("Tải bản v${rel.versionName} thất bại, thử lại sau") }
                    }
                    return@launch
                }
                withContext(Dispatchers.Main) {
                    val opened = promptInstall(appCtx, file, rel)
                    if (onStatus != null) {
                        onStatus(
                            if (opened) "Đã tải xong v${rel.versionName}, bấm Cài đặt để nâng cấp"
                            else "Hãy bật quyền 'Cài đặt ứng dụng không xác định' rồi thử lại"
                        )
                    }
                }
            } catch (e: Exception) {
                Log.w(TAG, "check update: ${e.message}")
                if (force && onStatus != null) {
                    withContext(Dispatchers.Main) { onStatus("Không kiểm tra được cập nhật: ${e.message}") }
                }
            } finally {
                checking.set(false)
            }
        }
    }

    /** Lấy bản release mới nhất trên GitHub nếu version mới hơn BuildConfig.VERSION_NAME. */
    private suspend fun fetchLatestFromGitHub(): Release? = withContext(Dispatchers.IO) {
        val url = URL(LATEST_RELEASE_API)
        val conn = (url.openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            setRequestProperty("Accept", "application/vnd.github+json")
            setRequestProperty("User-Agent", "LifeproSmartVOICE/${BuildConfig.VERSION_NAME}")
            connectTimeout = 15000
            readTimeout = 15000
        }
        try {
            val code = conn.responseCode
            if (code !in 200..299) {
                Log.w(TAG, "GitHub releases HTTP $code")
                return@withContext null
            }
            val body = conn.inputStream.bufferedReader().readText()
            val json = JSONObject(body)
            val tagName = json.optString("tag_name").trim()
            val remoteVersion = tagName.removePrefix("v").removePrefix("V")
            if (!isNewerVersion(remoteVersion, BuildConfig.VERSION_NAME)) {
                Log.d(TAG, "Đang ở bản mới nhất (${BuildConfig.VERSION_NAME}, remote=$remoteVersion)")
                return@withContext null
            }

            val assets = json.optJSONArray("assets") ?: return@withContext null
            var apkUrl: String? = null
            var apkName: String? = null
            for (i in 0 until assets.length()) {
                val asset = assets.optJSONObject(i) ?: continue
                val name = asset.optString("name")
                if (name.endsWith(".apk", ignoreCase = true)) {
                    apkUrl = asset.optString("browser_download_url")
                    apkName = name
                    break
                }
            }
            if (apkUrl.isNullOrBlank() || !isTrustedDownloadUrl(apkUrl)) {
                Log.w(TAG, "Không tìm thấy APK hợp lệ trong release $tagName")
                return@withContext null
            }
            Release(
                versionName = remoteVersion,
                downloadUrl = apkUrl,
                fileName = apkName ?: "SmartVOICE_v${remoteVersion}_release.apk",
                notes = json.optString("body", "").trim()
            )
        } finally {
            conn.disconnect()
        }
    }

    internal fun isTrustedDownloadUrl(url: String): Boolean {
        return url.startsWith("https://github.com/$GITHUB_REPO/") ||
            url.startsWith("https://objects.githubusercontent.com/")
    }

    internal fun isNewerVersion(remote: String, current: String): Boolean {
        val rParts = remote.split(".").mapNotNull { it.takeWhile { c -> c.isDigit() }.toIntOrNull() }
        val cParts = current.split(".").mapNotNull { it.takeWhile { c -> c.isDigit() }.toIntOrNull() }
        if (rParts.isEmpty() || cParts.isEmpty()) return false
        val maxLen = maxOf(rParts.size, cParts.size)
        for (i in 0 until maxLen) {
            val r = rParts.getOrElse(i) { 0 }
            val c = cParts.getOrElse(i) { 0 }
            if (r != c) return r > c
        }
        return false
    }

    private suspend fun downloadApk(appCtx: Context, rel: Release): File? = withContext(Dispatchers.IO) {
        val safeName = "ota_v${rel.versionName}_${rel.fileName.substringAfterLast('/')}"
        val dest = File(appCtx.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS), safeName)
        if (dest.exists() && dest.length() > 0) {
            val validInfo = try { appCtx.packageManager.getPackageArchiveInfo(dest.absolutePath, 0) } catch (_: Exception) { null }
            if (validInfo != null) {
                Log.d(TAG, "APK đã tải trước đó (hợp lệ): $dest")
                return@withContext dest
            } else {
                Log.w(TAG, "APK cũ bị hỏng/tải dở, xóa để tải lại: $dest")
                try { dest.delete() } catch (_: Exception) {}
            }
        }
        try {
            val dm = appCtx.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
            val req = DownloadManager.Request(Uri.parse(rel.downloadUrl))
                .setTitle("Tải bản mới v${rel.versionName}")
                .setDescription("Lifepro SmartVOICE v${rel.versionName}")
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

    /** Mở màn hình cài đặt APK của hệ thống — kiểm tra quyền cài từ nguồn không xác định trước. */
    private fun promptInstall(appCtx: Context, file: File, rel: Release): Boolean {
        if (!appCtx.packageManager.canRequestPackageInstalls()) {
            try {
                val permIntent = Intent(
                    Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:${appCtx.packageName}")
                ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                appCtx.startActivity(permIntent)
            } catch (_: Exception) {}
            return false
        }
        return try {
            val uri = FileProvider.getUriForFile(appCtx, "${appCtx.packageName}.fileprovider", file)
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            appCtx.startActivity(intent)
            Log.i(TAG, "Đã mở màn hình cài đặt v${rel.versionName}")
            true
        } catch (e: Exception) {
            Log.w(TAG, "promptInstall: ${e.message}")
            try {
                val fallback = Intent(DownloadManager.ACTION_VIEW_DOWNLOADS).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                appCtx.startActivity(fallback)
            } catch (_: Exception) {}
            false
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
                    } else null
                    if (apkCode != null && apkCode <= curCode) {
                        f.delete()
                    }
                } catch (_: Exception) {}
            }
        } catch (_: Exception) {}
    }
}
