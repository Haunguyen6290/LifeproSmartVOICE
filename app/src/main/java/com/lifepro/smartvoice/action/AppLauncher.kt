package com.lifepro.smartvoice.action

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import com.lifepro.smartvoice.apps.AppRegistry

class AppLauncher(private val context: Context) {
    fun launch(appId: String): ActionResult {
        val def = AppRegistry.findById(appId) ?: return ActionResult.Failure("APP_NOT_FOUND")
        val pm = context.packageManager
        // Vietmap/Gofa/Google Maps có nhiều alias trên từng box — phải quét alias, không chỉ package gốc
        val resolvedPkg = AppRegistry.getInstalledPackage(pm, appId) ?: def.packageName
        val launch = pm.getLaunchIntentForPackage(resolvedPkg)
            ?: pm.getLaunchIntentForPackage(def.packageName)
        return if (launch != null) {
            launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            try { context.startActivity(launch); ActionResult.Success }
            catch (e: Exception) { ActionResult.Failure(e.message ?: "LAUNCH_FAILED") }
        } else {
            ActionResult.Failure("NOT_INSTALLED:${def.displayName}")
        }
    }

    fun launchPackage(packageName: String): ActionResult {
        val pm = context.packageManager
        val launch = pm.getLaunchIntentForPackage(packageName) ?: return ActionResult.Failure("NOT_INSTALLED:$packageName")
        launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return try { context.startActivity(launch); ActionResult.Success } catch (e: Exception) { ActionResult.Failure(e.message ?: "LAUNCH_FAILED") }
    }
}
