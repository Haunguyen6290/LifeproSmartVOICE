package com.lifepro.smartvoice.intent

object IntentParser {
    fun normalize(text: String): String =
        text.lowercase().trim().replace(Regex("\\s+"), " ")
}
