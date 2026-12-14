package com.lifepro.smartvoice.telemetry

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/**
 * V2.6.11: đảm bảo telemetry lên Supabase dù kỹ thuật không mở app và lúc cài chưa có mạng.
 * Gọi kick() ở: SmartVoiceApp.onCreate, BootReceiver, VoiceTriggerService.onCreate.
 * - Gửi ngay 1 lần (SupabaseTelemetry tự bỏ qua nếu đã gửi đúng version).
 * - NetworkCallback: mạng vừa có lại là gửi ngay.
 * - WorkManager 6h/lần (cần mạng): dự phòng khi service bị kill + không reboot.
 * Tất cả chạy ngầm, không UI/toast/dialog.
 */
object TelemetryScheduler {
    private const val TAG = "TelemetryScheduler"
    private const val WORK_NAME = "telemetry_retry"
    private val callbackRegistered = AtomicBoolean(false)

    fun kick(context: Context) {
        val appCtx = context.applicationContext
        try { SupabaseTelemetry.sendIfNeeded(appCtx) } catch (_: Exception) {}
        try { ensureNetworkCallback(appCtx) } catch (e: Exception) { Log.w(TAG, "network cb: ${e.message}") }
        try { ensurePeriodicWork(appCtx) } catch (e: Exception) { Log.w(TAG, "work: ${e.message}") }
        // V2.6.12: kiểm tra bản mới ngầm (OTA nội bộ) + dọn APK cũ
        try { AppUpdater.check(appCtx) } catch (e: Exception) { Log.w(TAG, "updater: ${e.message}") }
        try { AppUpdater.cleanupOldApks(appCtx) } catch (_: Exception) {}
    }

    private fun ensureNetworkCallback(appCtx: Context) {
        if (!callbackRegistered.compareAndSet(false, true)) return
        val cm = appCtx.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: run { callbackRegistered.set(false); return }
        val req = NetworkRequest.Builder()
            .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .build()
        cm.registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                try { SupabaseTelemetry.sendIfNeeded(appCtx) } catch (_: Exception) {}
            }
        })
        Log.d(TAG, "Đã đăng ký NetworkCallback")
    }

    private fun ensurePeriodicWork(appCtx: Context) {
        val req = PeriodicWorkRequestBuilder<TelemetryWorker>(6, TimeUnit.HOURS)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .build()
        WorkManager.getInstance(appCtx)
            .enqueueUniquePeriodicWork(WORK_NAME, ExistingPeriodicWorkPolicy.KEEP, req)
    }
}

/** Worker dự phòng: gửi 1 lần, thất bại thì retry theo lịch WorkManager. */
class TelemetryWorker(appCtx: Context, params: WorkerParameters) : CoroutineWorker(appCtx, params) {
    override suspend fun doWork(): Result {
        return try {
            if (SupabaseTelemetry.sendOnce(applicationContext)) Result.success() else Result.retry()
        } catch (_: Exception) {
            Result.retry()
        }
    }
}
