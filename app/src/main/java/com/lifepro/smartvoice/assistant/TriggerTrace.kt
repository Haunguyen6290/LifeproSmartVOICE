package com.lifepro.smartvoice.assistant

import android.content.Context
import java.io.File
import java.text.SimpleDateFormat
import java.util.Locale

/**
 * Hộp đen tín hiệu — lưu vết 200 dòng gần nhất để gửi về hãng nâng cấp.
 * Chỉ lưu tín hiệu phím (action/category/broadcast/keyCode), không lưu tiếng nói.
 */
object TriggerTrace {

    private const val FILE_NAME = "trigger_trace.jsonl"
    private const val MAX_LINES = 200
    private var fileRef: File? = null
    private var appCtx: Context? = null
    private val fmt = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault())

    fun init(ctx: Context) {
        try { appCtx = ctx.applicationContext; fileRef = File(appCtx!!.filesDir, FILE_NAME) } catch (_: Exception) {}
    }

    private fun file(): File? = fileRef ?: appCtx?.let { File(it.filesDir, FILE_NAME).also { fileRef = it } }

    @Synchronized
    fun log(ctx: Context, map: Map<String, String>) {
        try {
            if (appCtx == null) init(ctx)
            val f = file() ?: return
            val ts = fmt.format(System.currentTimeMillis())
            val json = buildString {
                append("{\"ts\":\"").append(ts).append("\"")
                for ((k, v) in map) append(",\"").append(k).append("\":\"").append(v.replace("\"", "'")).append("\"")
                append("}")
            }
            // xoay vòng 200 dòng
            if (f.exists() && f.readLines().size >= MAX_LINES) {
                val keep = f.readLines().takeLast(MAX_LINES - 1)
                f.writeText(keep.joinToString("\n") + if (keep.isNotEmpty()) "\n" else "")
            }
            f.appendText(json + "\n")
        } catch (_: Exception) {}
    }

    fun readLines(ctx: Context): List<String> {
        return try {
            if (appCtx == null) init(ctx)
            file()?.takeIf { it.exists() }?.readLines()?.filter { it.isNotBlank() } ?: emptyList()
        } catch (_: Exception) { emptyList() }
    }

    fun exportFile(ctx: Context): File? {
        return try {
            if (appCtx == null) init(ctx)
            val src = file() ?: return null
            if (!src.exists()) return null
            val out = File(ctx.cacheDir, "Lifepro_Trace_${SimpleDateFormat("yyyyMMdd_HHmmss", Locale.getDefault()).format(System.currentTimeMillis())}.txt")
            val header = "Lifepro SmartVOICE - Hop den tin hieu (${fmt.format(System.currentTimeMillis())})\n" +
                "Goi ve Zalo/Email de hang nang cap ban sau. Chi chua tin hieu phim, khong co tieng noi.\n" +
                "BUILD=${try { com.lifepro.smartvoice.BuildConfig.VERSION_NAME } catch (_: Exception) { "?" }}\n" +
                "----\n"
            out.writeText(header + src.readText())
            out
        } catch (_: Exception) { null }
    }

    fun clear(ctx: Context) { try { file()?.writeText("") } catch (_: Exception) {} }
}
