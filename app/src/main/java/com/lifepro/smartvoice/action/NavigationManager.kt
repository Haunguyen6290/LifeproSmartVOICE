package com.lifepro.smartvoice.action

import android.content.Context
import android.content.Intent
import android.net.Uri
import com.lifepro.smartvoice.apps.AppRegistry

class NavigationManager(private val context: Context) {

    fun navigate(destination: String, appId: String?, origin: String? = null, previewOnly: Boolean = false): ActionResult {
        if (destination.isBlank()) return ActionResult.Failure("EMPTY_DESTINATION")
        // Ưu tiên: app nói mồm trong câu ("bằng Vietmap/Gofa") đè mặc định; không nói thì dùng mặc định đã chọn trong Cài đặt.
        val effectiveAppId = appId ?: try { com.lifepro.smartvoice.settings.SmartVoiceSettings(context).defaultNavAppBlocking() } catch (_: Exception) { null }
        val target = AppRegistry.findNavigationApp(effectiveAppId)
        val encoded = Uri.encode(destination)
        return when (target?.id) {
            "vietmapLive" -> {
                val pkg = AppRegistry.getInstalledPackage(context.packageManager, "vietmapLive")
                // Vietmap: thu nhieu scheme vi moi ban/package khai khac nhau; uu tien mo dung package
                // Neu pkg == null thi bao loi de biet cai thieu, khong roi xuong chooser Maps/Waze gay hieu nham
                if (pkg == null) return ActionResult.Failure("NOT_INSTALLED:Vietmap Live")
                val candidates = listOf(
                    "vietmap://search?q=$encoded",
                    "vietmaplive://search?q=$encoded",
                    "vieomap://search?q=$encoded",
                    "geo:0,0?q=$encoded"
                )
                // Thu tung URI voi dung package (khong dung resolveActivity de tranh queries thieu)
                for (uri in candidates) {
                    try {
                        val i = Intent(Intent.ACTION_VIEW, Uri.parse(uri)).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK); setPackage(pkg) }
                        context.startActivity(i); return ActionResult.Success
                    } catch (_: Exception) {}
                }
                // Cuoi cung thu khong setPackage (de hien chooser neu that su khong bat duoc)
                return launchUri(candidates.first(), "geo:0,0?q=$encoded")
            }
            "gofa" -> {
                val pkg = AppRegistry.getInstalledPackage(context.packageManager, "gofa")
                if (pkg == null) return ActionResult.Failure("NOT_INSTALLED:GOFA")
                val candidates = listOf(
                    "gofa://search?q=$encoded",
                    "geo:0,0?q=$encoded"
                )
                for (uri in candidates) {
                    try {
                        val i = Intent(Intent.ACTION_VIEW, Uri.parse(uri)).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK); setPackage(pkg) }
                        context.startActivity(i); return ActionResult.Success
                    } catch (_: Exception) {}
                }
                return launchUri(candidates.first(), "geo:0,0?q=$encoded")
            }
            else -> {
                // Google Maps: dam bao noi len foreground, khong chay ngam sau overlay
                try { com.lifepro.smartvoice.assistant.VoiceOverlayManager.dismiss() } catch (_: Exception) {}
                try { com.lifepro.smartvoice.assistant.VoiceVisibility.isShowing = false } catch (_: Exception) {}
                try { com.lifepro.smartvoice.assistant.VoiceGate.release() } catch (_: Exception) {}
                val pkg = AppRegistry.getInstalledPackage(context.packageManager, "googleMaps") ?: "com.google.android.apps.maps"
                val candidates = mutableListOf<String>()
                if (!origin.isNullOrBlank()) {
                    candidates += "https://www.google.com/maps/dir/?api=1&origin=${Uri.encode(origin)}&destination=$encoded&travelmode=driving"
                } else {
                    if (previewOnly) candidates += "https://www.google.com/maps/search/?api=1&query=$encoded"
                    else candidates += "google.navigation:q=$encoded"
                }
                candidates += "geo:0,0?q=$encoded"
                // Thu tung URI voi dung package truoc (khong qua resolveActivity de tranh queries chan)
                for (uri in candidates) {
                    try {
                        val i = Intent(Intent.ACTION_VIEW, Uri.parse(uri)).apply {
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                            setPackage(pkg)
                        }
                        context.startActivity(i); return ActionResult.Success
                    } catch (_: Exception) {}
                }
                // Thu khong setPackage
                for (uri in candidates) {
                    try {
                        val i = Intent(Intent.ACTION_VIEW, Uri.parse(uri)).apply {
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                        }
                        context.startActivity(i); return ActionResult.Success
                    } catch (_: Exception) {}
                }
                return ActionResult.Failure("NAV_FAILED")
            }
        }
    }

    fun searchPlace(category: String, location: String?, lat: Double?, lng: Double?): ActionResult {
        if (category.isBlank()) return ActionResult.Failure("EMPTY_CATEGORY")
        val query = if (!location.isNullOrBlank()) "$category $location" else category
        val encoded = Uri.encode(query)
        val uri = if (lat != null && lng != null) "geo:$lat,$lng?q=$encoded" else "geo:0,0?q=$encoded"
        return launchUri(uri, null)
    }

    private fun launchUriWithPackage(primary: String, fallback: String?, pkg: String?): ActionResult {
        // Thu gui dung package da cai (box hay chan VIEW chung nhung cho phep dung package)
        if (pkg != null) {
            try {
                val i = Intent(Intent.ACTION_VIEW, Uri.parse(primary)).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK); setPackage(pkg) }
                if (i.resolveActivity(context.packageManager) != null) { context.startActivity(i); return ActionResult.Success }
            } catch (_: Exception) {}
            // Thu fallback cung dung package
            if (fallback != null) {
                try {
                    val i2 = Intent(Intent.ACTION_VIEW, Uri.parse(fallback)).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK); setPackage(pkg) }
                    if (i2.resolveActivity(context.packageManager) != null) { context.startActivity(i2); return ActionResult.Success }
                } catch (_: Exception) {}
            }
        }
        return launchUri(primary, fallback)
    }

    private fun launchUri(primary: String, fallback: String?): ActionResult {
        return try {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(primary)).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
            if (intent.resolveActivity(context.packageManager) != null) { context.startActivity(intent); ActionResult.Success }
            else if (fallback != null) {
                val fb = Intent(Intent.ACTION_VIEW, Uri.parse(fallback)).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
                if (fb.resolveActivity(context.packageManager) != null) { context.startActivity(fb); ActionResult.Success }
                else ActionResult.Failure("NO_APP_FOR_URI")
            } else ActionResult.Failure("NO_APP_FOR_URI")
        } catch (e: Exception) { ActionResult.Failure(e.message ?: "NAV_FAILED") }
    }
}
