package com.sahayak.health.core

/**
 * Cuts a reply into sentences while the model is still writing it, so speech can
 * start on the first sentence instead of waiting for the whole answer.
 * Feed it the whole text written so far; it returns the sentences that are now
 * complete and haven't been handed out yet.
 */
class SentenceStream(private val minChars: Int = 12) {
    private var used = 0

    /** Sentences finished since the last call. A sentence ends at . ! ? । or a new line followed by more text. */
    fun feed(textSoFar: String): List<String> {
        val out = mutableListOf<String>()
        var start = used
        var i = used
        while (i < textSoFar.length) {
            val c = textSoFar[i]
            val end = c == '\n' || ((c == '.' || c == '!' || c == '?' || c == '।' || c == '|') &&
                i + 1 < textSoFar.length && textSoFar[i + 1].isWhitespace() && !abbreviation(textSoFar, i))
            if (end) {
                val s = textSoFar.substring(start, i + 1).trim()
                if (s.length >= minChars || (c == '\n' && s.isNotEmpty())) {
                    out += s
                    start = i + 1
                    used = start
                }
            }
            i++
        }
        return out
    }

    /** The sentence still being written (after the last complete one). */
    fun rest(textSoFar: String): String = if (used >= textSoFar.length) "" else textSoFar.substring(used).trim()

    /** Whatever is left when the reply is complete. */
    fun finish(fullText: String): String? {
        if (used >= fullText.length) return null
        val rest = fullText.substring(used).trim()
        used = fullText.length
        return rest.ifEmpty { null }
    }

    /** "Dr." "e.g." "9.30" don't end a sentence. */
    private fun abbreviation(t: String, i: Int): Boolean {
        if (t[i] != '.') return false
        val word = t.substring(0, i).takeLastWhile { it.isLetter() }.lowercase()
        return word in setOf("dr", "mr", "mrs", "ms", "st", "e.g", "eg", "i.e", "vs", "approx", "no")
    }
}
