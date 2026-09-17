package com.lifepro.smartvoice.action

import android.content.Context
import android.content.Intent
import android.provider.Settings

class SystemActionManager(private val context: Context) {
    fun home(): ActionResult {
        return try {
            val intent = Intent(Intent.ACTION_MAIN).apply {
                addCategory(Intent.CATEGORY_HOME)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent); ActionResult.Success
        } catch (e: Exception) { ActionResult.Failure(e.message ?: "HOME_FAILED") }
    }

    fun back(): ActionResult {
        // VoiceInteractionSession sẽ gọi finish(); fallback nếu gọi ngoài session thì báo
        return ActionResult.Failure("BACK_REQUIRES_SESSION")
    }

    fun openSettings(): ActionResult {
        return try {
            val intent = Intent(Settings.ACTION_SETTINGS).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
            context.startActivity(intent); ActionResult.Success
        } catch (e: Exception) { ActionResult.Failure(e.message ?: "SETTINGS_FAILED") }
    }
}
