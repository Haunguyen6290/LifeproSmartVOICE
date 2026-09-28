package com.lifepro.smartvoice.assistant

import java.text.SimpleDateFormat
import java.util.Locale

/**
 * Sổ ghi tín hiệu "gọi Voice" mà box gửi ra — phục vụ màn Chẩn đoán.
 *
 * Mỗi hãng màn hình ô tô lại có cách gửi lệnh gọi trợ lý khác nhau (broadcast riêng,
 * keycode riêng, hoặc chuẩn Android). Thay vì đoán, app ghi lại MỌI tín hiệu nhận được
 * để ông chủ bấm phím vô-lăng thử rồi đọc thấy ngay tín hiệu là gì.
 */
object TriggerSignals {

    data class Entry(val timeMs: Long, val source: String, val detail: String)

    private const val MAX_ENTRIES = 40
    private val entries = ArrayDeque<Entry>()
    private val fmt = SimpleDateFormat("HH:mm:ss", Locale.getDefault())

    @Synchronized
    fun record(source: String, detail: String) {
        entries.addFirst(Entry(System.currentTimeMillis(), source, detail))
        while (entries.size > MAX_ENTRIES) entries.removeLast()
        try { appendToFile(source, detail) } catch (_: Exception) {}
    }

    @Synchronized
    fun recent(): List<Entry> = entries.toList()

    @Synchronized
    fun format(e: Entry): String = "${fmt.format(e.timeMs)} — ${e.source}: ${e.detail}"

    @Synchronized
    fun clear() {
        entries.clear()
        try {
            val f = fileRef ?: return
            if (f.exists()) f.writeText("")
        } catch (_: Exception) {}
    }

    // Ghi ra file de Service/Session (process khac) van hien sang Diagnostics cua MainActivity
    private var fileRef: java.io.File? = null
    private var appContext: android.content.Context? = null

    fun init(context: android.content.Context) {
        try {
            appContext = context.applicationContext
            fileRef = java.io.File(appContext!!.filesDir, "trigger.log")
        } catch (_: Exception) {}
    }

    private fun appendToFile(source: String, detail: String) {
        val ctx = appContext ?: return
        val f = fileRef ?: java.io.File(ctx.filesDir, "trigger.log").also { fileRef = it }
        val line = "${fmt.format(System.currentTimeMillis())} — $source: $detail\n"
        try {
            if (f.exists() && f.length() > 16384) {
                val lines = f.readLines().takeLast(40)
                f.writeText(lines.joinToString("\n") + if (lines.isNotEmpty()) "\n" else "")
            }
            f.appendText(line)
        } catch (_: Exception) {}
    }

    fun readFileLines(): List<String> {
        return try {
            val f = fileRef ?: appContext?.let { java.io.File(it.filesDir, "trigger.log") } ?: return emptyList()
            if (!f.exists()) emptyList() else f.readLines().filter { it.isNotBlank() }.takeLast(40)
        } catch (_: Exception) { emptyList() }
    }
}
