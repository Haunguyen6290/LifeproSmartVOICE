package com.lifepro.smartvoice.action

import android.content.Context
import android.content.Intent
import android.net.Uri
import com.lifepro.smartvoice.apps.AppRegistry

class NavigationManager(private val context: Context) {

    fun navigate(destination: String, appId: String?): ActionResult {
        if (destination.isBlank()) return ActionResult.Failure("EMPTY_DESTINATION")
        val target = AppRegistry.findNavigationApp(appId)
        val encoded = Uri.encode(destination)
        return when (target?.id) {
            "vietmapLive" -> launchUri("vietmap://search?q=$encoded", "geo:0,0?q=$encoded")
            "gofa" -> launchUri("gofa://search?q=$encoded", "geo:0,0?q=$encoded")
            else -> {
                // Google Maps
                val navUri = "google.navigation:q=$encoded"
                val intent = Intent(Intent.ACTION_VIEW, Uri.parse(navUri)).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    setPackage("com.google.android.apps.maps")
                }
                try {
                    if (intent.resolveActivity(context.packageManager) != null) {
                        context.startActivity(intent); ActionResult.Success
                    } else {
                        launchUri("geo:0,0?q=$encoded", null)
                    }
                } catch (e: Exception) { ActionResult.Failure(e.message ?: "NAV_FAILED") }
            }
        }
    }

    fun searchPlace(category: String, lat: Double?, lng: Double?): ActionResult {
        if (category.isBlank()) return ActionResult.Failure("EMPTY_CATEGORY")
        val encoded = Uri.encode(category)
        val uri = if (lat != null && lng != null) "geo:$lat,$lng?q=$encoded" else "geo:0,0?q=$encoded"
        return launchUri(uri, null)
    }

    private fun launchUri(primary: String, fallback: String?): ActionResult {
        return try {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(primary)).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
            if (intent.resolveActivity(context.packageManager) != null) {
                context.startActivity(intent); ActionResult.Success
            } else if (fallback != null) {
                val fb = Intent(Intent.ACTION_VIEW, Uri.parse(fallback)).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
                context.startActivity(fb); ActionResult.Success
            } else {
                ActionResult.Failure("NO_APP_FOR_URI")
            }
        } catch (e: Exception) { ActionResult.Failure(e.message ?: "NAV_FAILED") }
    }
}
