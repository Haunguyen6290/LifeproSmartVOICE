package com.lifepro.smartvoice.telemetry

import android.app.DownloadManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.Settings
import android.util.Log
import androidx.core.content.FileProvider
import com.lifepro.smartvoice.BuildConfig
import com.lifepro.smartvoice.R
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
 * V3.0.8: OTA tự động qua GitHub Releases (giống MVtube — không cần API key, không lộ secret).
 * - Kiểm tra ngầm (force=false): tải APK về, xác thực chữ ký/packageName/versionCode rồi hiện Notification
 *   "Có bản mới — bấm để cài" (KHÔNG tự bật Activity đè lên bản đồ khi đang lái).
 * - Kiểm tra thủ công (force=true): mở thẳng màn hình cài đặt sau khi tải & xác thực xong.
 */
object AppUpdater {
    private const val TAG = "AppUpdater"
    private const val GITHUB_REPO = "Haunguyen6290/LifeproSmartVOICE"
    private const val LATEST_RELEASE_API = "https://api.github.com/repos/$GITHUB_REPO/releases/latest"
    private const val CHECK_COOLDOWN_MS = 15L * 60L * 1000L // 15 phút
    private const val NOTIF_CHANNEL_ID = "smartvoice_ota"
    private const val NOTIF_ID_OTA = 3001

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val checking = AtomicBoolean(false)
    private val lastCheckedAtMs = AtomicLong(0L)

    data class Release(
        val versionName: String,
        val downloadUrl: String,
        val fileName: String,
        val notes: String
    )

    private sealed class FetchResult {
        data class UpdateAvailable(val release: Release) : FetchResult()
        object UpToDate : FetchResult()
        data class Error(val message: String) : FetchResult()
    }

    /**
     * Kiểm tra bản mới.
     * @param force true khi người dùng bấm nút "Kiểm tra cập nhật" (bỏ qua cooldown, mở installer trực tiếp).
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
                when (val res = fetchLatestFromGitHub()) {
                    is FetchResult.UpToDate -> {
                        lastCheckedAtMs.set(System.currentTimeMillis())
                        if (force && onStatus != null) {
                            withContext(Dispatchers.Main) { onStatus("Đang ở bản mới nhất (${BuildConfig.VERSION_NAME})") }
                        }
                    }
                    is FetchResult.Error -> {
                        // Không ghi lastCheckedAtMs khi lỗi mạng/HTTP để có mạng lại sẽ kiểm tra ngay
                        Log.w(TAG, "OTA check lỗi: ${res.message}")
                        if (force && onStatus != null) {
                            withContext(Dispatchers.Main) { onStatus("Không kiểm tra được cập nhật: ${res.message}") }
                        }
                    }
                    is FetchResult.UpdateAvailable -> {
                        lastCheckedAtMs.set(System.currentTimeMillis())
                        val rel = res.release
                        Log.i(TAG, "Có bản mới từ GitHub: ${rel.versionName} (${rel.fileName})")
                        if (onStatus != null) {
                            withContext(Dispatchers.Main) { onStatus("Tìm thấy bản mới v${rel.versionName}, đang tải...") }
                        }
                        val file = downloadApk(appCtx, rel)
                        if (file == null) {
                            if (force && onStatus != null) {
                                withContext(Dispatchers.Main) { onStatus("Tải hoặc xác thực bản v${rel.versionName} thất bại, thử lại sau") }
                            }
                            return@launch
                        }
                        withContext(Dispatchers.Main) {
                            if (force) {
                                val opened = promptInstall(appCtx, file, rel)
                                if (onStatus != null) {
                                    onStatus(
                                        if (opened) "Đã tải xong v${rel.versionName}, bấm Cài đặt để nâng cấp"
                                        else "Hãy bật quyền 'Cài đặt ứng dụng không xác định' rồi thử lại"
                                    )
                                }
                            } else {
                                // Chạy ngầm: hiện thông báo để người lái chủ động bấm cài khi dừng xe, không chen ngang bản đồ
                                showUpdateNotification(appCtx, file, rel)
                            }
                        }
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
    private suspend fun fetchLatestFromGitHub(): FetchResult = withContext(Dispatchers.IO) {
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
                return@withContext FetchResult.Error("HTTP $code")
            }
            val body = conn.inputStream.bufferedReader().readText()
            val json = JSONObject(body)
            val tagName = json.optString("tag_name").trim()
            val remoteVersion = tagName.removePrefix("v").removePrefix("V")
            if (!isNewerVersion(remoteVersion, BuildConfig.VERSION_NAME)) {
                Log.d(TAG, "Đang ở bản mới nhất (${BuildConfig.VERSION_NAME}, remote=$remoteVersion)")
                return@withContext FetchResult.UpToDate
            }

            val assets = json.optJSONArray("assets") ?: return@withContext FetchResult.Error("Release $tagName chưa có file APK")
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
                return@withContext FetchResult.Error("Link tải APK không hợp lệ")
            }
            FetchResult.UpdateAvailable(
                Release(
                    versionName = remoteVersion,
                    downloadUrl = apkUrl,
                    fileName = apkName ?: "SmartVOICE_v${remoteVersion}_release.apk",
                    notes = json.optString("body", "").trim()
                )
            )
        } catch (e: Exception) {
            FetchResult.Error(e.message ?: "Lỗi kết nối")
        } finally {
            conn.disconnect()
        }
    }

    internal fun isTrustedDownloadUrl(url: String): Boolean {
        return url.startsWith("https://github.com/$GITHUB_REPO/releases/download/")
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

    internal fun sanitizeFileName(raw: String): String =
        raw.replace(Regex("[^a-zA-Z0-9._-]"), "_").trim('_').ifBlank { "update.apk" }

    private fun isValidUpdateApk(appCtx: Context, file: File): Boolean {
        if (!file.exists() || file.length() <= 0L) return false
        return try {
            val info = appCtx.packageManager.getPackageArchiveInfo(file.absolutePath, 0) ?: return false
            if (info.packageName != appCtx.packageName) {
                Log.w(TAG, "APK sai packageName: ${info.packageName} != ${appCtx.packageName}")
                return false
            }
            val apkCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                info.longVersionCode
            } else {
                @Suppress("DEPRECATION")
                info.versionCode.toLong()
            }
            if (apkCode <= BuildConfig.VERSION_CODE.toLong()) {
                Log.w(TAG, "APK versionCode ($apkCode) <= hiện tại (${BuildConfig.VERSION_CODE})")
                return false
            }
            true
        } catch (e: Exception) {
            Log.w(TAG, "Xác thực APK lỗi: ${e.message}")
            false
        }
    }

    private suspend fun downloadApk(appCtx: Context, rel: Release): File? = withContext(Dispatchers.IO) {
        val dir = appCtx.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: run {
            Log.w(TAG, "Thư mục Download không khả dụng")
            return@withContext null
        }
        val safeVer = sanitizeFileName(rel.versionName)
        val safeBase = sanitizeFileName(rel.fileName.substringAfterLast('/'))
        val dest = File(dir, "ota_v${safeVer}_$safeBase")
        if (dest.exists()) {
            if (isValidUpdateApk(appCtx, dest)) {
                Log.d(TAG, "APK đã tải trước đó (hợp lệ): $dest")
                return@withContext dest
            } else {
                Log.w(TAG, "APK cũ bị hỏng/không hợp lệ, xóa để tải lại: $dest")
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
                        if (status == DownloadManager.STATUS_SUCCESSFUL) {
                            if (isValidUpdateApk(appCtx, dest)) {
                                return@withContext dest
                            } else {
                                Log.w(TAG, "APK vừa tải không hợp lệ/hỏng, xóa bỏ: $dest")
                                try { dest.delete() } catch (_: Exception) {}
                                return@withContext null
                            }
                        }
                        if (status == DownloadManager.STATUS_FAILED) {
                            Log.w(TAG, "Download thất bại")
                            try { dest.delete() } catch (_: Exception) {}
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

    private fun buildInstallIntent(appCtx: Context, file: File): Intent? {
        if (!appCtx.packageManager.canRequestPackageInstalls()) {
            return Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${appCtx.packageName}")
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return try {
            val uri = FileProvider.getUriForFile(appCtx, "${appCtx.packageName}.fileprovider", file)
            Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        } catch (e: Exception) {
            Log.w(TAG, "buildInstallIntent: ${e.message}")
            null
        }
    }

    /** Hiện thông báo bấm vào để cài — an toàn khi đang lái xe (không bật đè Activity từ nền). */
    private fun showUpdateNotification(appCtx: Context, file: File, rel: Release) {
        try {
            val nm = appCtx.getSystemService(NotificationManager::class.java) ?: return
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val ch = NotificationChannel(
                    NOTIF_CHANNEL_ID,
                    "Cập nhật Lifepro SmartVOICE",
                    NotificationManager.IMPORTANCE_DEFAULT
                )
                nm.createNotificationChannel(ch)
            }
            val installIntent = buildInstallIntent(appCtx, file) ?: return
            val pi = PendingIntent.getActivity(
                appCtx,
                NOTIF_ID_OTA,
                installIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val notif = Notification.Builder(appCtx, NOTIF_CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_notif_mic)
                .setContentTitle("Có bản mới Lifepro SmartVOICE v${rel.versionName}")
                .setContentText("Bấm vào đây để cài đặt bản cập nhật")
                .setContentIntent(pi)
                .setAutoCancel(true)
                .build()
            nm.notify(NOTIF_ID_OTA, notif)
            Log.i(TAG, "Đã hiện thông báo cài bản mới v${rel.versionName}")
        } catch (e: Exception) {
            Log.w(TAG, "showUpdateNotification: ${e.message}")
        }
    }

    /** Mở màn hình cài đặt APK của hệ thống — dùng khi người dùng chủ động bấm kiểm tra cập nhật. */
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
            val intent = buildInstallIntent(appCtx, file) ?: return false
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

    /** Dọn file APK cũ (versionCode <= bản đang chạy) và file ota_v* tải dở/hỏng để tránh đầy bộ nhớ box. */
    fun cleanupOldApks(context: Context) {
        try {
            val dir = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: return
            val pm = context.packageManager
            val curCode = BuildConfig.VERSION_CODE.toLong()
            dir.listFiles { f -> f.isFile && f.name.endsWith(".apk") }?.forEach { f ->
                try {
                    val pkgInfo = pm.getPackageArchiveInfo(f.absolutePath, 0)
                    if (pkgInfo == null) {
                        // Xóa file ota tải dở/hỏng (chỉ xóa file do chính AppUpdater tạo ra)
                        if (f.name.startsWith("ota_")) f.delete()
                        return@forEach
                    }
                    val apkCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                        pkgInfo.longVersionCode
                    } else {
                        @Suppress("DEPRECATION")
                        pkgInfo.versionCode.toLong()
                    }
                    if (apkCode <= curCode) {
                        f.delete()
                    }
                } catch (_: Exception) {}
            }
        } catch (_: Exception) {}
    }
}
