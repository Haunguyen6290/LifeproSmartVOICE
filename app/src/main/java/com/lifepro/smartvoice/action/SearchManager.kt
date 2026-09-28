package com.lifepro.smartvoice.action

import android.content.Context
import android.content.Intent
import android.net.Uri

class SearchManager(private val context: Context) {

    fun searchYoutube(query: String, autoPlay: Boolean = false): ActionResult {
        if (query.isBlank()) return ActionResult.Failure("EMPTY_QUERY")
        val encoded = Uri.encode(query)
        try { com.lifepro.smartvoice.assistant.VoiceOverlayManager.dismiss() } catch (_: Exception) {}
        try { com.lifepro.smartvoice.assistant.VoiceVisibility.isShowing = false } catch (_: Exception) {}
        try { com.lifepro.smartvoice.assistant.VoiceGate.release() } catch (_: Exception) {}
        return try {
            // Thu mo thang youtube app truoc
            try {
                val i = Intent(Intent.ACTION_VIEW, Uri.parse("vnd.youtube://results?search_query=$encoded")).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                    setPackage("com.google.android.youtube")
                }
                context.startActivity(i); return ActionResult.Success
            } catch (_: Exception) {}
            // Thu youtube watch voi autoPlay flag: youtube se tu play video dau khi co autoplay hint
            if (autoPlay) {
                try {
                    val webPlay = Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/results?search_query=$encoded&autoplay=1")).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP) }
                    context.startActivity(webPlay); return ActionResult.Success
                } catch (_: Exception) {}
            }
            val web = Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/results?search_query=$encoded")).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP) }
            context.startActivity(web); ActionResult.Success
        } catch (e: Exception) { ActionResult.Failure(e.message ?: "SEARCH_FAILED") }
    }

    fun searchGoogle(query: String): ActionResult {
        if (query.isBlank()) return ActionResult.Failure("EMPTY_QUERY")
        val encoded = Uri.encode(query)
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/search?q=$encoded")).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
        return try { context.startActivity(intent); ActionResult.Success } catch (e: Exception) { ActionResult.Failure(e.message ?: "SEARCH_FAILED") }
    }
}
