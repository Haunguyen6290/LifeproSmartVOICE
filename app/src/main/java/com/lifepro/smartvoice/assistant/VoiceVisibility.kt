package com.lifepro.smartvoice.assistant

object VoiceVisibility {
    private const val PREF = "voice_visibility"
    private const val KEY_SHOWING = "is_showing"
    private const val KEY_ELAPSED = "last_shown_elapsed"
    @Volatile private var ramShowing: Boolean = false
    @Volatile private var ramElapsed: Long = 0L
    private var appCtx: android.content.Context? = null

    fun init(context: android.content.Context) {
        try { appCtx = context.applicationContext } catch (_: Exception) {}
    }

    private fun fileShowing(): java.io.File? = try { appCtx?.let { java.io.File(it.filesDir, "voice_showing") } } catch (_: Exception) { null }
    private fun prefs(ctx: android.content.Context) =
        try { ctx.getSharedPreferences(PREF, android.content.Context.MODE_PRIVATE) } catch (_: Exception) { null }

    private fun readFromFile(): Boolean {
        val f = fileShowing() ?: return false
        return try {
            if (!f.exists()) false
            else {
                val at = f.readText().trim().toLongOrNull() ?: return false
                android.os.SystemClock.elapsedRealtime() - at < 120_000L
            }
        } catch (_: Exception) { false }
    }

    var isShowing: Boolean
        get() {
            if (ramShowing) {
                val now = android.os.SystemClock.elapsedRealtime()
                if (ramElapsed != 0L && now - ramElapsed < 120_000L) return true
            }
            if (readFromFile()) return true
            val ctx = appCtx ?: return ramShowing
            return try {
                val sp = prefs(ctx) ?: return ramShowing
                val stored = sp.getBoolean(KEY_SHOWING, false)
                val elapsed = sp.getLong(KEY_ELAPSED, 0L)
                if (!stored) false
                else if (elapsed == 0L) stored
                else android.os.SystemClock.elapsedRealtime() - elapsed < 120_000L && stored
            } catch (_: Exception) { ramShowing }
        }
        set(value) {
            ramShowing = value
            if (value) ramElapsed = android.os.SystemClock.elapsedRealtime() else ramElapsed = 0L
            val ctx = appCtx ?: return
            try {
                val f = java.io.File(ctx.filesDir, "voice_showing")
                if (value) f.writeText(android.os.SystemClock.elapsedRealtime().toString())
                else try { if (f.exists()) f.delete() } catch (_: Exception) {}
            } catch (_: Exception) {}
            try {
                val sp = prefs(ctx) ?: return
                if (value) sp.edit().putBoolean(KEY_SHOWING, true).putLong(KEY_ELAPSED, android.os.SystemClock.elapsedRealtime()).commit()
                else sp.edit().putBoolean(KEY_SHOWING, false).putLong(KEY_ELAPSED, 0L).commit()
            } catch (_: Exception) {}
        }

    private const val KEY_DISMISS_ELAPSED = "last_dismiss_elapsed"
    const val DISMISS_COOLDOWN_MS = 250L

    private fun readDismissAt(): Long {
        val f = try { appCtx?.let { java.io.File(it.filesDir, "voice_dismiss") } } catch (_: Exception) { null }
        val fileAt = try { if (f != null && f.exists()) f.readText().trim().toLongOrNull() ?: 0L else 0L } catch (_: Exception) { 0L }
        if (fileAt != 0L) return fileAt
        return try { appCtx?.getSharedPreferences(PREF, android.content.Context.MODE_PRIVATE)?.getLong(KEY_DISMISS_ELAPSED, 0L) ?: 0L } catch (_: Exception) { 0L }
    }

    fun markDismissed() {
        val now = android.os.SystemClock.elapsedRealtime()
        val ctx = appCtx
        if (ctx != null) {
            try { java.io.File(ctx.filesDir, "voice_dismiss").writeText(now.toString()) } catch (_: Exception) {}
            try { ctx.getSharedPreferences(PREF, android.content.Context.MODE_PRIVATE).edit().putLong(KEY_DISMISS_ELAPSED, now).commit() } catch (_: Exception) {}
        }
        try { TriggerSignals.record("Visibility", "markDismissed $now") } catch (_: Exception) {}
    }

    fun isDismissCooldown(): Boolean {
        val now = android.os.SystemClock.elapsedRealtime()
        val at = readDismissAt()
        if (at == 0L) return false
        return now - at < DISMISS_COOLDOWN_MS
    }

    fun dismissCooldownRemaining(): Long {
        val now = android.os.SystemClock.elapsedRealtime()
        val at = readDismissAt()
        if (at == 0L) return 0L
        val rem = DISMISS_COOLDOWN_MS - (now - at)
        return if (rem > 0) rem else 0L
    }

    const val ACTION_DISMISS_VOICE = "com.lifepro.smartvoice.DISMISS_VOICE"
}
