package com.sahayak.health.core

/**
 * Which language to answer in. Someone who speaks Hindi or Hinglish gets
 * answers in Hindi (Devanagari, so the phone's Hindi voice reads it well);
 * everyone else gets English.
 */
object Lang {
    private val hinglish = setOf(
        "kholo", "kholna", "karo", "karna", "karde", "kardo", "baje", "bje", "yaad", "dilana", "dilao", "dila",
        "mujhe", "mera", "meri", "mere", "ko", "hai", "hain", "kya", "kaise", "kaisa", "aaj", "kal", "subah",
        "shaam", "raat", "dawai", "dawa", "davai", "goli", "lagao", "lagana", "chalao", "chalu", "batao", "bataiye",
        "kitne", "kitna", "haan", "nahi", "nahin", "acha", "accha", "theek", "thik", "namaste", "bhai", "beta",
        "beti", "mummy", "papa", "roz", "rozana", "sunao", "bolo", "chahiye", "dard", "bukhar", "khana",
    )

    fun isHindi(text: String): Boolean {
        if (text.any { it in '\u0900'..'\u097F' }) return true
        val words = text.lowercase().split(Regex("[^a-z]+")).filter { it.isNotEmpty() }
        if (words.isEmpty()) return false
        val hits = words.count { it in hinglish }
        return hits >= 2 || (hits == 1 && words.size <= 3)
    }

    /** Picks the English or Hindi wording. */
    fun t(hindi: Boolean, en: String, hi: String): String = if (hindi) hi else en
}

/** Questions the app answers itself, instantly, without the model. */
object InstantAnswers {
    private val timeAsks = listOf("what time", "what's the time", "whats the time", "time kya", "kitne baje",
        "time batao", "samay kya", "कितने बजे", "समय क्या", "टाइम क्या", "टाइम बताओ", "समय बताओ")
    private val dateAsks = listOf("what date", "what's the date", "today's date", "what day is it", "aaj kya tarikh",
        "aaj ki tarikh", "date kya", "आज क्या तारीख", "आज की तारीख", "कौन सा दिन", "तारीख क्या", "kaun sa din")

    enum class Kind { TIME, DATE }

    fun match(text: String): Kind? {
        val t = text.lowercase()
        if (timeAsks.any { t.contains(it) }) return Kind.TIME
        if (dateAsks.any { t.contains(it) }) return Kind.DATE
        return null
    }
}
