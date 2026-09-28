package com.lifepro.smartvoice.diagnostics

import android.content.Context
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.speech.SpeechRecognizer
import com.lifepro.smartvoice.apps.AppRegistry

data class DiagnosticsState(
    val assistantActive: Boolean,
    val sessionReady: Boolean,
    val micAvailable: Boolean,
    val speechAvailable: Boolean,
    val networkOnline: Boolean,
    val mapsInstalled: Boolean,
    val vietmapInstalled: Boolean,
    val gofaInstalled: Boolean,
    val youtubeInstalled: Boolean,
    val locationAvailable: Boolean,
    val aiReady: Boolean
)

class DiagnosticsManager(private val context: Context) {

    fun check(): DiagnosticsState {
        val pm = context.packageManager
        return DiagnosticsState(
            assistantActive = isAssistantActive(),
            sessionReady = true,
            micAvailable = true,
            speechAvailable = SpeechRecognizer.isRecognitionAvailable(context),
            networkOnline = isNetworkOnline(),
            mapsInstalled = AppRegistry.isInstalled(pm, "googleMaps"),
            vietmapInstalled = AppRegistry.isInstalled(pm, "vietmapLive"),
            gofaInstalled = AppRegistry.isInstalled(pm, "gofa"),
            youtubeInstalled = AppRegistry.isInstalled(pm, "youtube"),
            locationAvailable = hasLocationPermission(),
            aiReady = isNetworkOnline()
        )
    }

    private fun isAssistantActive(): Boolean {
        return try {
            if (isAssistantRoleHeld()) return true
            val cr = context.contentResolver
            val pkg = context.packageName
            // Box that that luu o key "assistant" thay vi "voice_interaction_service" (hay ca 2)
            for (key in listOf("assistant", "voice_interaction_service")) {
                val v = android.provider.Settings.Secure.getString(cr, key)
                if (v != null && v.contains(pkg, ignoreCase = true)) return true
            }
            false
        } catch (_: Exception) { false }
    }

    /**
     * RoleManager chỉ có từ API 29, còn app hỗ trợ từ API 28 (minSdk).
     * Trên Android 9 (API 28) tham chiếu tới class này ném NoClassDefFoundError (không phải
     * Exception, try/catch(Exception) không đỡ được) làm app crash — phải chặn bằng SDK_INT trước.
     */
    private fun isAssistantRoleHeld(): Boolean {
        if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.Q) return false
        return try {
            val rm = context.getSystemService(android.app.role.RoleManager::class.java)
            rm?.isRoleHeld(android.app.role.RoleManager.ROLE_ASSISTANT) == true
        } catch (_: Exception) { false }
    }

    private fun isNetworkOnline(): Boolean {
        return try {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return false
            val net = cm.activeNetwork ?: return false
            val caps = cm.getNetworkCapabilities(net) ?: return false
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        } catch (_: Exception) { false }
    }

    private fun hasLocationPermission(): Boolean {
        return androidx.core.content.ContextCompat.checkSelfPermission(context, android.Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
            androidx.core.content.ContextCompat.checkSelfPermission(context, android.Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
    }
}
