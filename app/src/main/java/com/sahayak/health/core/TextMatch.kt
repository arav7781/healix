package com.sahayak.health.core

/**
 * Fuzzy matching of what the user said ("whatsapp", "यूट्यूब", "ramesh beta")
 * against real names on the phone (app labels, contact names).
 */
object TextMatch {

    /** Common Hindi spellings of app and relation words, mapped to what phones usually show. */
    private val aliases = mapOf(
        "व्हाट्सएप" to "whatsapp", "वॉट्सऐप" to "whatsapp", "व्हाट्सअप" to "whatsapp", "whatsap" to "whatsapp",
        "यूट्यूब" to "youtube", "यू ट्यूब" to "youtube", "you tube" to "youtube",
        "कैमरा" to "camera", "केमरा" to "camera",
        "कैलकुलेटर" to "calculator", "फ़ोन" to "phone", "फोन" to "phone",
        "घड़ी" to "clock", "मैसेज" to "messages", "गैलरी" to "gallery", "फोटो" to "photos",
    )

    fun normalize(s: String): String {
        var t = s.lowercase().trim()
        for ((from, to) in aliases) t = t.replace(from, to)
        t = t.replace(Regex("[\\p{Punct}]"), " ")
        return t.replace(Regex("\\s+"), " ").trim()
    }

    /** 0.0 (nothing alike) to 1.0 (same). */
    fun similarity(a: String, b: String): Double {
        val x = normalize(a)
        val y = normalize(b)
        if (x.isEmpty() || y.isEmpty()) return 0.0
        if (x == y) return 1.0
        if (y.contains(x) || x.contains(y)) return 0.9
        // Any whole word in common, e.g. "dr sharma" and "Sharma Clinic"
        val wx = x.split(' ').filter { it.length > 2 }.toSet()
        val wy = y.split(' ').filter { it.length > 2 }.toSet()
        if (wx.intersect(wy).isNotEmpty()) return 0.8
        val d = levenshtein(x, y)
        return 1.0 - d.toDouble() / maxOf(x.length, y.length)
    }

    /** Best candidate scoring at least [threshold], or null. */
    fun <T> best(query: String, candidates: List<T>, label: (T) -> String, threshold: Double = 0.7): T? =
        candidates.map { it to similarity(query, label(it)) }
            .filter { it.second >= threshold }
            .maxByOrNull { it.second }
            ?.first

    fun levenshtein(a: String, b: String): Int {
        val prev = IntArray(b.length + 1) { it }
        val cur = IntArray(b.length + 1)
        for (i in 1..a.length) {
            cur[0] = i
            for (j in 1..b.length) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                cur[j] = minOf(cur[j - 1] + 1, prev[j] + 1, prev[j - 1] + cost)
            }
            cur.copyInto(prev)
        }
        return prev[b.length]
    }
}
