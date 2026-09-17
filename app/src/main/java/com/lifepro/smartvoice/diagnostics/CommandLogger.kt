package com.lifepro.smartvoice.diagnostics

import android.content.Context
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class LogEntry(
    val time: String,
    val input: String,
    val match: String,
    val intent: String,
    val target: String,
    val result: String,
    val reason: String,
    val latencyMs: Long
)

class CommandLogger(private val context: Context) {

    private val buffer = ArrayDeque<LogEntry>(200)
    private val dateFmt = SimpleDateFormat("HH:mm:ss", Locale.getDefault())

    @Synchronized
    fun log(input: String, match: String, intent: String, target: String, result: String, reason: String = "", latencyMs: Long = 0) {
        val entry = LogEntry(dateFmt.format(Date()), input, match, intent, target, result, reason, latencyMs)
        if (buffer.size >= 200) buffer.removeFirst()
        buffer.addLast(entry)
        appendToFile(entry)
    }

    @Synchronized
    fun entries(): List<LogEntry> = buffer.toList()

    @Synchronized
    fun exportText(): String = buildString {
        for (e in buffer) {
            appendLine("TIME: ${e.time}")
            appendLine("INPUT: \"${e.input}\"")
            appendLine("MATCH: ${e.match}")
            appendLine("INTENT: ${e.intent}")
            appendLine("TARGET: ${e.target}")
            appendLine("RESULT: ${e.result}")
            if (e.reason.isNotEmpty()) appendLine("REASON: ${e.reason}")
            appendLine("LATENCY: ${e.latencyMs}ms")
            appendLine("---")
        }
    }

    fun logFile(): File = File(context.filesDir, "smartvoice_log.txt")

    private fun appendToFile(entry: LogEntry) {
        try {
            logFile().appendText(
                "TIME: ${entry.time}\nINPUT: \"${entry.input}\"\nMATCH: ${entry.match}\nINTENT: ${entry.intent}\nTARGET: ${entry.target}\nRESULT: ${entry.result}\n" +
                    (if (entry.reason.isNotEmpty()) "REASON: ${entry.reason}\n" else "") +
                    "LATENCY: ${entry.latencyMs}ms\n---\n"
            )
        } catch (_: Exception) {}
    }
}
