package com.lifepro.smartvoice.assistant

import android.content.Context
import android.os.SystemClock

object VoiceGate {

    private const val WINDOW_MS = 700L
    private const val PREF = "voice_gate"
    private const val KEY_AT = "last_claim_elapsed"
    private const val KEY_OWNER = "last_owner"

    @Volatile private var ramAt = 0L
    @Volatile private var ramOwner = ""
    private var appCtx: Context? = null

    fun init(context: Context) {
        try { appCtx = context.applicationContext } catch (_: Exception) {}
    }

    private fun fileGate(): java.io.File? = try { appCtx?.let { java.io.File(it.filesDir, "voice_gate") } } catch (_: Exception) { null }

    private fun readStored(): Pair<Long, String> {
        // File la nguon that cross-process
        val fAt = try {
            val f = fileGate()
            if (f != null && f.exists()) f.readText().trim().toLongOrNull() ?: 0L else 0L
        } catch (_: Exception) { 0L }
        if (fAt != 0L) {
            val now = SystemClock.elapsedRealtime()
            if (now - fAt < WINDOW_MS) return Pair(fAt, ramOwner)
        }
        if (ramAt != 0L) {
            val now = SystemClock.elapsedRealtime()
            if (now - ramAt < WINDOW_MS) return Pair(ramAt, ramOwner)
        }
        val ctx = appCtx ?: return Pair(ramAt, ramOwner)
        return try {
            val sp = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE)
            Pair(sp.getLong(KEY_AT, 0L), sp.getString(KEY_OWNER, "") ?: "")
        } catch (_: Exception) { Pair(ramAt, ramOwner) }
    }

    private fun writeStored(at: Long, owner: String) {
        ramAt = at; ramOwner = owner
        val ctx = appCtx
        if (ctx != null) {
            try { java.io.File(ctx.filesDir, "voice_gate").writeText(at.toString()) } catch (_: Exception) {}
            try {
                ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit()
                    .putLong(KEY_AT, at).putString(KEY_OWNER, owner).commit()
            } catch (_: Exception) {}
        }
    }

    private fun clearStored() {
        ramAt = 0L; ramOwner = ""
        val ctx = appCtx ?: return
        try { val f = java.io.File(ctx.filesDir, "voice_gate"); if (f.exists()) f.delete() } catch (_: Exception) {}
        try { ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit().putLong(KEY_AT, 0L).putString(KEY_OWNER, "").commit() } catch (_: Exception) {}
    }

    fun tryClaim(owner: String): Boolean {
        val now = SystemClock.elapsedRealtime()
        val (storedAt, storedOwner) = synchronized(this) {
            val a = ramAt
            val o = ramOwner
            if (a != 0L && now - a < WINDOW_MS) Pair(a, o) else readStored()
        }
        if (storedAt != 0L && now - storedAt < WINDOW_MS) {
            TriggerSignals.record(owner, "tu lui - \"$storedOwner\" vua mo ${now - storedAt}ms truoc")
            return false
        }
        synchronized(this) { writeStored(now, owner) }
        return true
    }

    @Synchronized fun release() { clearStored() }

    @Synchronized fun isInWindow(): Boolean {
        val at = if (ramAt != 0L) ramAt else readStored().first
        if (at == 0L) return false
        return SystemClock.elapsedRealtime() - at < WINDOW_MS
    }

    val isHeld: Boolean get() {
        val at = if (ramAt != 0L) ramAt else readStored().first
        if (at == 0L) return false
        return SystemClock.elapsedRealtime() - at < WINDOW_MS
    }
}
