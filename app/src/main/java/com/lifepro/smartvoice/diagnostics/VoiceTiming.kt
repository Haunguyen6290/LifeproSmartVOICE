package com.lifepro.smartvoice.diagnostics

import android.os.SystemClock

/**
 * Số đo nhịp BẤM → NÓI → LÀM của lần nói gần nhất — để ông chủ nhìn là biết khâu nào còn chậm.
 *
 * Ghi ở 3 nơi: Session đo NGHE, Pipeline đo HIỂU + LÀM.
 * DiagnosticsFragment đọc để hiện thẻ "Nhịp gần nhất".
 */
object VoiceTiming {

    @Volatile var lastListenMs: Long = 0L
    @Volatile var lastUnderstandMs: Long = 0L
    @Volatile var lastActionMs: Long = 0L
    @Volatile var lastTotalMs: Long = 0L
    @Volatile var lastInput: String = ""
    @Volatile var lastEngine: String = "" // RULE / AI / ERROR
    @Volatile var lastAtMs: Long = 0L

    fun beginListen(): Long = SystemClock.elapsedRealtime()

    fun endListen(startMs: Long): Long {
        val d = SystemClock.elapsedRealtime() - startMs
        lastListenMs = d
        return d
    }

    fun record(input: String, engine: String, understandMs: Long, actionMs: Long) {
        lastInput = input
        lastEngine = engine
        lastUnderstandMs = understandMs
        lastActionMs = actionMs
        lastTotalMs = lastListenMs + understandMs + actionMs
        lastAtMs = SystemClock.elapsedRealtime()
    }

    fun summaryLine(): String {
        if (lastTotalMs == 0L) return "Chưa có lần nói nào"
        val ageSec = (SystemClock.elapsedRealtime() - lastAtMs) / 1000
        val ageStr = if (ageSec < 60) "${ageSec}s trước" else "${ageSec / 60}m trước"
        val shortInput = if (lastInput.length > 40) lastInput.take(40) + "…" else lastInput
        return "Nghe ${lastListenMs}ms  •  Hiểu ${lastUnderstandMs}ms ($lastEngine)  •  Làm ${lastActionMs}ms  •  Tổng ${lastTotalMs}ms  — \"$shortInput\" ($ageStr)"
    }

    fun detailLines(): List<Pair<String, String>> = listOf(
        "Nghe (STT)" to "${lastListenMs}ms",
        "Hiểu ($lastEngine)" to "${lastUnderstandMs}ms",
        "Làm (mở app)" to "${lastActionMs}ms",
        "Tổng dứt lời→mở" to "${lastTotalMs}ms",
    )
}
