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

    private fun isAssistantActive(): Boolean =
        try { com.lifepro.smartvoice.assistant.AssistantRoleHelper.isAssistantDefault(context) } catch (_: Exception) { false }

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
