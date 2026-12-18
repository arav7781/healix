package com.sahayak.health.core

/** Understands a short spoken answer to a question card: yes, no, or one of the buttons. */
object SpokenAnswer {
    sealed class Result {
        object Yes : Result()
        object No : Result()
        data class Pick(val index: Int) : Result()
        object Unknown : Result()
    }

    private val yes = listOf("yes", "yeah", "yep", "haan", "han", "haa", "ha", "ji", "ji haan", "ok", "okay", "theek",
        "thik", "sure", "call", "karo", "kar do", "kardo", "lagao", "laga do", "set", "go ahead", "please do",
        "हाँ", "हां", "जी", "जी हाँ", "ठीक", "करो", "कर दो", "लगाओ", "लगा दो", "ओके")
    private val no = listOf("no", "nope", "nahi", "nahin", "na", "mat", "cancel", "stop", "rehne do", "rahne do",
        "don't", "dont", "नहीं", "ना", "मत", "रहने दो", "रहने दें", "रुको", "कैंसल")

    fun match(text: String, keywords: List<List<String>>): Result {
        val t = " " + text.lowercase().replace(Regex("[\\p{Punct}।]"), " ").replace(Regex("\\s+"), " ").trim() + " "
        val cleaned = " " + ContactMatcher.clean(text) + " "
        keywords.forEachIndexed { i, words ->
            if (words.any { w -> has(t, w.lowercase()) || has(cleaned, ContactMatcher.clean(w)) }) {
                if (no.none { has(t, it) }) return Result.Pick(i)
            }
        }
        if (no.any { has(t, it) }) return Result.No
        if (yes.any { has(t, it) }) return Result.Yes
        return Result.Unknown
    }

    private fun has(t: String, w: String): Boolean = w.isNotBlank() && t.contains(" $w ")
}
