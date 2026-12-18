package com.sahayak.health.core

/** How often a reminder rings. UNKNOWN means the user didn't say, so the app asks. */
enum class Repeat { DAILY, ONCE, UNKNOWN }

/** A reminder time worked out in code. [minutesFromNow] is until the next time it rings. */
data class ReminderTime(val hour: Int, val minute: Int, val repeat: Repeat, val minutesFromNow: Int) {
    val hhmm: String get() = "%02d:%02d".format(hour, minute)
}

/**
 * Works out a reminder's time from the user's own words, in code, instead of
 * trusting the model with AM and PM. The model's HH:MM is only a fallback for
 * when the words hold no number at all.
 *
 * - "8:58" said at 8:57 PM means 8:58 PM tonight (the next time it comes round).
 * - "8 am", "subah 8 baje", "सुबह 8 बजे" mean 08:00; "raat 9", "9 pm" mean 21:00.
 * - "in 10 minutes", "10 minute baad" count from now and ring once.
 * - "every day", "roz", "रोज़" ring daily; "today", "aaj", "ek baar" ring once.
 */
object TimeResolver {

    private val devanagariDigits = mapOf('०' to '0', '१' to '1', '२' to '2', '३' to '3', '४' to '4',
        '५' to '5', '६' to '6', '७' to '7', '८' to '8', '९' to '9')

    private val morning = listOf("morning", "subah", "subha", "suba", "सुबह", "सवेरे", "savere", "a.m", "am")
    private val afternoon = listOf("afternoon", "dopahar", "dopehar", "dupahar", "दोपहर", "noon")
    private val evening = listOf("evening", "shaam", "sham", "शाम")
    private val night = listOf("night", "raat", "rat ko", "रात", "tonight")
    private val pmWords = listOf("p.m", "pm")

    private val daily = listOf("every day", "everyday", "each day", "daily", "every morning", "every night",
        "every evening", "roz", "rozana", "roj", "har din", "har roz", "har subah", "har raat", "हर दिन", "रोज़",
        "रोज", "रोजाना", "रोज़ाना", "प्रतिदिन", "हर रोज")
    private val once = listOf("once", "only today", "today", "tonight", "tomorrow", "aaj", "kal", "abhi",
        "ek baar", "ek bar", "sirf aaj", "आज", "कल", "एक बार", "अभी")

    private val relative = Regex("(\\d{1,3})\\s*(minutes|minute|mins|min|मिनट|ghante|ghanta|घंटे|घंटा|hours|hour|hrs|hr)")
    private val clock = Regex("(?<![\\d.])(\\d{1,2})(?:\\s*[:.]\\s*(\\d{2}))?(?![\\d])\\s*(a\\.?m\\.?|p\\.?m\\.?|baje|बजे|o'?clock|bje)?")

    fun normalizeDigits(s: String): String = buildString { s.forEach { append(devanagariDigits[it] ?: it) } }

    fun repeatOf(text: String): Repeat {
        val t = " " + normalizeDigits(text.lowercase()) + " "
        if (daily.any { containsWord(t, it) }) return Repeat.DAILY
        if (relative.containsMatchIn(t)) return Repeat.ONCE
        if (once.any { containsWord(t, it) }) return Repeat.ONCE
        return Repeat.UNKNOWN
    }

    /**
     * [nowMinutes] is minutes since midnight in the phone's time zone.
     * Returns null when neither the words nor the model give a usable time.
     */
    fun resolve(userText: String, modelTime: String?, nowMinutes: Int): ReminderTime? {
        val t = " " + normalizeDigits(userText.lowercase()) + " "
        val repeat = repeatOf(userText)

        relative.find(t)?.let { m ->
            val n = m.groupValues[1].toInt()
            val unit = m.groupValues[2]
            val add = if (unit.startsWith("m") || unit == "मिनट") n else n * 60
            if (add in 1..(24 * 60)) {
                val at = (nowMinutes + add) % (24 * 60)
                return ReminderTime(at / 60, at % 60, if (repeat == Repeat.DAILY) Repeat.DAILY else Repeat.ONCE, add)
            }
        }

        val found = bestClock(t)
        if (found != null) {
            val (hour, minute, suffix) = found
            val h24 = pickHour(hour, suffix, partOfDay(t), nowMinutes, minute) ?: return fromModel(modelTime, repeat, nowMinutes)
            return make(h24, minute, repeat, nowMinutes)
        }
        return fromModel(modelTime, repeat, nowMinutes)
    }

    private fun fromModel(modelTime: String?, repeat: Repeat, nowMinutes: Int): ReminderTime? {
        val norm = modelTime?.let { ToolCallParser.normalizeTime(it) } ?: return null
        val (h, m) = norm.split(":").map { it.toInt() }
        return make(h, m, repeat, nowMinutes)
    }

    private fun make(h: Int, m: Int, repeat: Repeat, nowMinutes: Int): ReminderTime {
        val at = h * 60 + m
        var diff = at - nowMinutes
        if (diff <= 0) diff += 24 * 60
        return ReminderTime(h, m, repeat, diff)
    }

    private enum class Part { MORNING, AFTERNOON, EVENING, NIGHT, NONE }

    private fun partOfDay(t: String): Part = when {
        afternoon.any { containsWord(t, it) } -> Part.AFTERNOON
        evening.any { containsWord(t, it) } -> Part.EVENING
        night.any { containsWord(t, it) } -> Part.NIGHT
        morning.filter { it != "am" && it != "a.m" }.any { containsWord(t, it) } -> Part.MORNING
        else -> Part.NONE
    }

    /** Finds the number that is most clearly a time: with a colon, am/pm, "baje", or after "at". */
    private fun bestClock(t: String): Triple<Int, Int, String>? {
        var best: Triple<Int, Int, String>? = null
        var bestScore = 0
        for (m in clock.findAll(t)) {
            val h = m.groupValues[1].toInt()
            val minStr = m.groupValues[2]
            val suffix = m.groupValues[3].replace(".", "")
            val min = if (minStr.isEmpty()) 0 else minStr.toInt()
            if (h > 23 || min > 59) continue
            val before = t.substring(0, m.range.first).trimEnd()
            val after = t.substring(m.range.last + 1).trimStart()
            // Skip doses like "500 mg" or "2 tablets".
            if (Regex("^(mg|ml|g|tablet|tablets|goli|गोली|capsule|drops|units|unit|times|baar|बार)\\b").containsMatchIn(after)) continue
            var score = 1
            if (minStr.isNotEmpty()) score += 3
            if (suffix.isNotEmpty()) score += 3
            if (Regex("(at|@|by|पर|को|baje|बजे|subah|shaam|raat|सुबह|शाम|रात|दोपहर|dopahar|morning|evening|night)$").containsMatchIn(before)) score += 2
            if (score > bestScore) { bestScore = score; best = Triple(h, min, suffix) }
        }
        return if (bestScore >= 2 || best != null && partOfDay(t) != Part.NONE) best else null
    }

    private fun pickHour(hour: Int, suffix: String, part: Part, nowMinutes: Int, minute: Int): Int? {
        if (hour > 12) return hour                         // already 24-hour
        if (hour == 0) return 0
        val pm = suffix == "pm" || (part == Part.NONE && pmWords.any { suffix == it })
        val am = suffix == "am"
        if (am) return if (hour == 12) 0 else hour
        if (pm) return if (hour == 12) 12 else hour + 12
        when (part) {
            Part.MORNING -> return if (hour == 12) 0 else hour
            Part.AFTERNOON -> return if (hour == 12 || hour >= 11) hour else hour + 12
            Part.EVENING -> return if (hour == 12) 12 else hour + 12
            Part.NIGHT -> return when {
                hour == 12 -> 0
                hour <= 4 -> hour                          // "raat 2 baje" is 2 at night
                else -> hour + 12
            }
            Part.NONE -> {
                // No AM/PM given: the next time this clock time comes round.
                val amAt = (if (hour == 12) 0 else hour) * 60 + minute
                val pmAt = (if (hour == 12) 12 else hour + 12) * 60 + minute
                val amDiff = (amAt - nowMinutes + 24 * 60 - 1) % (24 * 60) + 1
                val pmDiff = (pmAt - nowMinutes + 24 * 60 - 1) % (24 * 60) + 1
                return if (pmDiff < amDiff) pmAt / 60 else amAt / 60
            }
        }
    }

    private fun containsWord(text: String, word: String): Boolean {
        var i = text.indexOf(word)
        while (i >= 0) {
            val okBefore = i == 0 || !text[i - 1].isLetterOrDigit()
            val end = i + word.length
            val okAfter = end >= text.length || !text[end].isLetterOrDigit() || isDevanagariMark(text[end])
            if (okBefore && okAfter) return true
            i = text.indexOf(word, i + 1)
        }
        return false
    }

    private fun isDevanagariMark(c: Char) = c in '\u0900'..'\u097F' && !c.isLetter()

    /** "8:58 PM" for English, "रात 8:58 बजे" for Hindi. */
    fun spoken(time: ReminderTime, hindi: Boolean): String {
        val h12 = if (time.hour % 12 == 0) 12 else time.hour % 12
        val clock = if (time.minute == 0) "$h12" else "$h12:%02d".format(time.minute)
        if (!hindi) return "$clock " + if (time.hour < 12) "AM" else "PM"
        val part = when (time.hour) {
            in 4..11 -> "सुबह"
            in 12..15 -> "दोपहर"
            in 16..19 -> "शाम"
            else -> "रात"
        }
        return "$part $clock बजे"
    }
}
