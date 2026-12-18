package com.sahayak.health.core

/**
 * Finds the contact the user means: "mom", "mummy", "मम्मी" and "maa" all find
 * a contact saved as "Mom ❤️", "Mummy" or "Maa"; "आदि" finds "Aadi".
 * When more than one contact fits, all of them come back so the app can ask which.
 */
object ContactMatcher {

    data class Candidate<T>(val item: T, val score: Double)

    /** Words that mean the same family member, in English, Hinglish and Hindi. */
    private val relations: List<Set<String>> = listOf(
        setOf("mom", "mother", "mummy", "mumma", "mummyji", "mommy", "mum", "maa", "ma", "amma", "ammi",
            "mata", "mataji", "aai", "मम्मी", "माँ", "मां", "मा", "अम्मा", "अम्मी", "माता", "माताजी", "मम्मीजी"),
        setOf("dad", "father", "papa", "pappa", "daddy", "papaji", "pitaji", "abbu", "baba", "bauji", "pappu",
            "पापा", "पिताजी", "पिता", "बाबा", "अब्बू", "डैडी", "बाबूजी", "पापाजी"),
        setOf("wife", "patni", "biwi", "wifey", "पत्नी", "बीवी", "घरवाली"),
        setOf("husband", "pati", "hubby", "पति", "घरवाले"),
        setOf("son", "beta", "बेटा", "बेटे"),
        setOf("daughter", "beti", "बेटी", "बिटिया"),
        setOf("brother", "bhai", "bhaiya", "bhaiyya", "bro", "भाई", "भैया"),
        setOf("sister", "didi", "behen", "bahan", "sis", "दीदी", "बहन"),
        setOf("dada", "dadaji", "दादा", "दादाजी"),
        setOf("dadi", "dadiji", "दादी", "दादीजी"),
        setOf("nana", "nanaji", "नाना", "नानाजी"),
        setOf("nani", "naniji", "नानी", "नानीजी"),
        setOf("grandpa", "grandfather"),
        setOf("grandma", "grandmother"),
        setOf("doctor", "dr", "doc", "डॉक्टर", "डाक्टर", "डॉ"),
    )

    /** Filler words around a name: "my mom", "mere papa", "मम्मी को". */
    private val filler = setOf("my", "the", "please", "call", "phone", "to", "mere", "meri", "mera", "mujhe",
        "ko", "se", "baat", "karo", "karao", "lagao", "मेरे", "मेरी", "मेरा", "को", "से", "फ़ोन", "फोन", "करो", "लगाओ", "जी", "ji")

    fun relationOf(word: String): Set<String>? {
        val w = clean(word, dedupe = false)
        return relations.firstOrNull { group -> group.any { clean(it, dedupe = false) == w } }
    }

    /** Lower case, no emoji or punctuation, Hindi letters spelled in Latin letters, long vowels shortened. */
    fun clean(s: String, dedupe: Boolean = true): String {
        val latin = Translit.toLatin(s.lowercase())
        val letters = latin.map { if (it.isLetterOrDigit()) it else ' ' }.joinToString("")
        return letters.split(' ').filter { it.isNotEmpty() }.joinToString(" ") { squash(it, dedupe) }
    }

    /** "aadi" ~ "adi", "mummy" ~ "mumy", "neeta" ~ "nita": doubled letters and long vowels count as one. */
    private fun squash(w: String, dedupe: Boolean): String {
        val t = w.replace("ee", "i").replace("oo", "u").replace("aa", "a").replace("y", "i")
        if (!dedupe) return t
        val sb = StringBuilder()
        for (c in t) if (sb.isEmpty() || sb.last() != c) sb.append(c)
        return sb.toString()
    }

    private fun words(s: String, dedupe: Boolean = true): List<String> =
        clean(s, dedupe).split(' ').filter { it.isNotEmpty() }

    /** Ranked contacts for [spoken]; empty when nothing fits. */
    fun <T> find(spoken: String, contacts: List<T>, name: (T) -> String): List<Candidate<T>> {
        val raw = spoken.lowercase().split(Regex("\\s+")).filter { it.isNotEmpty() }
        val queryWords = raw.filter { clean(it) !in filler.map { f -> clean(f) } && it !in filler }
            .ifEmpty { raw }

        // 1) A relation word ("mom", "बेटी", "doctor") finds contacts saved with any word for it.
        val relationGroups = queryWords.mapNotNull { relationOf(it) }
        val otherWords = queryWords.filter { relationOf(it) == null }.flatMap { words(it) }
        if (relationGroups.isNotEmpty()) {
            val groupWords = relationGroups.flatten().map { clean(it, dedupe = false) }.toSet()
            val byRelation = contacts.mapNotNull { c ->
                val cw = words(name(c), dedupe = false)
                if (cw.none { it in groupWords }) return@mapNotNull null
                // "Doctor Sharma": a relation plus a name; the name must fit too.
                val cwd = words(name(c))
                val extra = if (otherWords.isEmpty()) 1.0 else otherWords.maxOf { q -> cwd.maxOfOrNull { wordScore(q, it) } ?: 0.0 }
                if (otherWords.isNotEmpty() && extra < 0.7) null else Candidate(c, 0.9 + extra / 10)
            }
            if (byRelation.isNotEmpty()) return top(byRelation)
            if (otherWords.isEmpty()) return emptyList()
        }

        // 2) A name: compare word by word, in Latin letters.
        val q = (if (otherWords.isNotEmpty()) otherWords else queryWords.flatMap { words(it) })
        if (q.isEmpty()) return emptyList()
        val scored = contacts.map { c ->
            val cw = words(name(c))
            val full = clean(name(c))
            val joined = q.joinToString(" ")
            val s = when {
                full == joined -> 1.0
                cw.isEmpty() -> 0.0
                else -> q.map { qw -> cw.maxOf { wordScore(qw, it) } }.average()
            }
            Candidate(c, s)
        }.filter { it.score >= 0.75 }
        return top(scored)
    }

    private fun wordScore(a: String, b: String): Double {
        if (a == b) return 1.0
        if (a.length >= 3 && (b.startsWith(a) || a.startsWith(b) && b.length >= 3)) return 0.85
        val d = TextMatch.levenshtein(a, b)
        return 1.0 - d.toDouble() / maxOf(a.length, b.length)
    }

    /** The best match, plus any others nearly as good (so the app can ask which one). */
    private fun <T> top(list: List<Candidate<T>>): List<Candidate<T>> {
        if (list.isEmpty()) return list
        val sorted = list.sortedWith(Comparator { a, b -> b.score.compareTo(a.score) })
        val best = sorted.first().score
        return sorted.filter { it.score >= best - 0.08 }.take(5)
    }
}

/** Rough Devanagari to Latin spelling, good enough to compare names ("आदि" -> "aadi", "शर्मा" -> "sharmaa"). */
object Translit {
    private val vowels = mapOf('अ' to "a", 'आ' to "aa", 'इ' to "i", 'ई' to "ee", 'उ' to "u", 'ऊ' to "oo",
        'ऋ' to "ri", 'ए' to "e", 'ऐ' to "ai", 'ओ' to "o", 'औ' to "au", 'ऑ' to "o")
    private val signs = mapOf('ा' to "aa", 'ि' to "i", 'ी' to "ee", 'ु' to "u", 'ू' to "oo", 'ृ' to "ri",
        'े' to "e", 'ै' to "ai", 'ो' to "o", 'ौ' to "au", 'ॉ' to "o")
    private val consonants = mapOf('क' to "k", 'ख' to "kh", 'ग' to "g", 'घ' to "gh", 'ङ' to "n", 'च' to "ch",
        'छ' to "chh", 'ज' to "j", 'झ' to "jh", 'ञ' to "n", 'ट' to "t", 'ठ' to "th", 'ड' to "d", 'ढ' to "dh",
        'ण' to "n", 'त' to "t", 'थ' to "th", 'द' to "d", 'ध' to "dh", 'न' to "n", 'प' to "p", 'फ' to "ph",
        'ब' to "b", 'भ' to "bh", 'म' to "m", 'य' to "y", 'र' to "r", 'ल' to "l", 'व' to "v", 'श' to "sh",
        'ष' to "sh", 'स' to "s", 'ह' to "h")
    private val nukta = mapOf('क' to "q", 'ख' to "kh", 'ग' to "g", 'ज' to "z", 'ड' to "r", 'ढ' to "rh", 'फ' to "f")
    private val nuktaLetters = mapOf('\u0958' to "q", '\u0959' to "kh", '\u095A' to "g", '\u095B' to "z",
        '\u095C' to "r", '\u095D' to "rh", '\u095E' to "f", '\u095F' to "y")
    private const val VIRAMA = '्'
    private const val NUKTA = '़'

    fun toLatin(s: String): String {
        if (s.none { it in '\u0900'..'\u097F' }) return s
        val out = StringBuilder()
        var i = 0
        while (i < s.length) {
            val c = s[i]
            // A consonant with a nukta dot (ज़, फ़, ड़) is its own sound.
            var cons = consonants[c]
            if (i + 1 < s.length && s[i + 1] == NUKTA && cons != null) {
                cons = nukta[c] ?: cons
                i++
            } else if (nuktaLetters.containsKey(c)) {
                cons = nuktaLetters[c]
            }
            when {
                cons != null -> {
                    out.append(cons)
                    val next = s.getOrNull(i + 1)
                    when {
                        next == VIRAMA -> i++
                        next != null && signs.containsKey(next) -> { out.append(signs[next]); i++ }
                        next != null && (consonants.containsKey(next) || nuktaLetters.containsKey(next)) -> out.append('a')
                        next == 'ं' || next == 'ँ' -> out.append('a')
                        else -> {} // word end: no inherent "a"
                    }
                }
                vowels.containsKey(c) -> out.append(vowels[c])
                signs.containsKey(c) -> out.append(signs[c])
                c == 'ं' -> out.append('n')
                c == 'ँ' -> {}
                c == 'ः' -> out.append('h')
                else -> out.append(c)
            }
            i++
        }
        return out.toString()
    }
}
