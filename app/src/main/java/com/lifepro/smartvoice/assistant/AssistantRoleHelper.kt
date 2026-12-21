package com.lifepro.smartvoice.assistant

import android.app.Activity
import android.app.role.RoleManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.activity.result.ActivityResultLauncher

object AssistantRoleHelper {

    fun isAvailable(context: Context): Boolean =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q

    fun isAssistantDefault(context: Context): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            try {
                val rm = context.getSystemService(RoleManager::class.java)
                if (rm != null && rm.isRoleHeld(RoleManager.ROLE_ASSISTANT)) return true
            } catch (_: Exception) {}
        }
        // V3.1.12: chỉ kiểm tra key "assistant" trỏ tới Activity còn tồn tại thật (bỏ "voice_interaction_service"
        // để tránh báo xanh giả khi nâng cấp đè từ v3.1.7 vốn còn lưu chuỗi VoiceInteractionService cũ đã gỡ).
        try {
            val v = Settings.Secure.getString(context.contentResolver, "assistant")
            if (!v.isNullOrBlank()) {
                val cn = android.content.ComponentName.unflattenFromString(v.trim())
                if (cn != null && cn.packageName.equals(context.packageName, ignoreCase = true)) {
                    @Suppress("DEPRECATION")
                    context.packageManager.getActivityInfo(cn, 0)
                    return true
                }
            }
        } catch (_: Exception) {}
        return false
    }

    fun debugRaw(context: Context): String {
        val pkg = context.packageName
        val cr = context.contentResolver
        val assistant = try { Settings.Secure.getString(cr, "assistant") } catch (_: Exception) { null }
        val vis = try { Settings.Secure.getString(cr, "voice_interaction_service") } catch (_: Exception) { null }
        val role = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            try {
                val rm = context.getSystemService(RoleManager::class.java)
                when {
                    rm == null -> "RoleManager=null"
                    rm.isRoleHeld(RoleManager.ROLE_ASSISTANT) -> "held=true"
                    else -> "held=false"
                }
            } catch (e: Exception) { "err:${e.message}" }
        } else "SDK<29"
        fun short(s: String?): String = when {
            s == null -> "null"
            s.isEmpty() -> "(rong)"
            s.length <= 80 -> s
            else -> s.take(80) + "..."
        }
        // Hien thi de nguoi dung chup 1 anh la biet he thong luu gi, khong can adb
        return "Role: $role | assistant=${short(assistant)} | vis=${short(vis)} | pkg=$pkg"
    }

    fun requestRole(activity: Activity, launcher: ActivityResultLauncher<Intent>? = null): Boolean {
        try { TriggerSignals.record("AssistantRole", "requestRole bam nut") } catch (_: Exception) {}
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            try {
                val rm = activity.getSystemService(RoleManager::class.java)
                if (rm != null) {
                    try {
                        val intent = rm.createRequestRoleIntent(RoleManager.ROLE_ASSISTANT)
                        try { TriggerSignals.record("AssistantRole", "mo Role Intent chuan") } catch (_: Exception) {}
                        if (launcher != null) launcher.launch(intent) else activity.startActivity(intent)
                        return true
                    } catch (e: Exception) {
                        try { TriggerSignals.record("AssistantRole", "Role chuan loi: " + e.message) } catch (_: Exception) {}
                    }
                    try {
                        val fallback = Intent("android.app.role.action.REQUEST_ROLE").apply {
                            putExtra("android.app.role.extra.ROLE_NAME", RoleManager.ROLE_ASSISTANT)
                        }
                        try { TriggerSignals.record("AssistantRole", "mo Role literal fallback") } catch (_: Exception) {}
                        if (launcher != null) launcher.launch(fallback) else activity.startActivity(fallback)
                        return true
                    } catch (e: Exception) {
                        try { TriggerSignals.record("AssistantRole", "Role literal loi: " + e.message) } catch (_: Exception) {}
                    }
                } else {
                    try { TriggerSignals.record("AssistantRole", "RoleManager null -> thu literal") } catch (_: Exception) {}
                    try {
                        val fallback = Intent("android.app.role.action.REQUEST_ROLE").apply {
                            putExtra("android.app.role.extra.ROLE_NAME", RoleManager.ROLE_ASSISTANT)
                        }
                        if (launcher != null) launcher.launch(fallback) else activity.startActivity(fallback)
                        return true
                    } catch (e: Exception) {
                        try { TriggerSignals.record("AssistantRole", "Role literal (rm null) loi: " + e.message) } catch (_: Exception) {}
                    }
                }
            } catch (e: Exception) {
                try { TriggerSignals.record("AssistantRole", "requestRole ngoai loi: " + e.message) } catch (_: Exception) {}
            }
        }
        openVoiceInputSettings(activity)
        return false
    }

    fun openVoiceInputSettings(context: Context): Boolean {
        val intents = listOf(
            Intent(Settings.ACTION_VOICE_INPUT_SETTINGS),
            Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS),
            Intent(Settings.ACTION_SETTINGS)
        )
        for (i in intents) {
            try {
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(i)
                try { TriggerSignals.record("AssistantRole", "mo Cai dat: " + i.action) } catch (_: Exception) {}
                return true
            } catch (e: Exception) {
                try { TriggerSignals.record("AssistantRole", "mo Cai dat loi " + i.action + ": " + e.message) } catch (_: Exception) {}
            }
        }
        return false
    }
}
