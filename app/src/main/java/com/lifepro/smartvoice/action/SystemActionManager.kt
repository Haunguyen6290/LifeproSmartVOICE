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
        return ActionResult.Failure("BACK_REQUIRES_SESSION")
    }

    fun openSettings(): ActionResult = open(Settings.ACTION_SETTINGS)
    fun openWifiSettings(): ActionResult = open(Settings.ACTION_WIFI_SETTINGS)
    fun openBluetoothSettings(): ActionResult = open(Settings.ACTION_BLUETOOTH_SETTINGS)
    fun openSoundSettings(): ActionResult = open(Settings.ACTION_SOUND_SETTINGS)
    fun openDisplaySettings(): ActionResult = open(Settings.ACTION_DISPLAY_SETTINGS)
    fun openAppSettings(): ActionResult = open(Settings.ACTION_APPLICATION_SETTINGS)

    private fun open(action: String): ActionResult {
        return try {
            val intent = Intent(action).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
            context.startActivity(intent); ActionResult.Success
        } catch (e: Exception) { ActionResult.Failure(e.message ?: "SETTINGS_FAILED") }
    }
}
