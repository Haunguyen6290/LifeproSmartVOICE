package com.lifepro.smartvoice.action

import android.content.Context
import android.content.Intent
import android.net.Uri

class SearchManager(private val context: Context) {

    fun searchYoutube(query: String): ActionResult {
        if (query.isBlank()) return ActionResult.Failure("EMPTY_QUERY")
        val encoded = Uri.encode(query)
        // Prefer YouTube app
        val appIntent = Intent(Intent.ACTION_VIEW, Uri.parse("vnd.youtube://results?search_query=$encoded")).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            setPackage("com.google.android.youtube")
        }
        return try {
            if (appIntent.resolveActivity(context.packageManager) != null) {
                context.startActivity(appIntent); ActionResult.Success
            } else {
                val web = Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/results?search_query=$encoded")).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
                context.startActivity(web); ActionResult.Success
            }
        } catch (e: Exception) { ActionResult.Failure(e.message ?: "SEARCH_FAILED") }
    }

    fun searchGoogle(query: String): ActionResult {
        if (query.isBlank()) return ActionResult.Failure("EMPTY_QUERY")
        val encoded = Uri.encode(query)
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/search?q=$encoded")).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
        return try { context.startActivity(intent); ActionResult.Success } catch (e: Exception) { ActionResult.Failure(e.message ?: "SEARCH_FAILED") }
    }
}
