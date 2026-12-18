package com.sahayak.health.core

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** One logged activity. Unknown amounts are 0. */
data class WorkoutEntry(
    val exercise: String,
    val reps: Int = 0,
    val sets: Int = 1,
    val minutes: Double = 0.0,
    val km: Double = 0.0,
    val kg: Double = 0.0,
    val timeMillis: Long = 0L,
    /** "chat", "camera" or "model". */
    val source: String = "chat",
) {
    val totalReps: Int get() = reps * max(sets, 1)

    fun toJson(): String = Json.write(mapOf(
        "exercise" to exercise, "reps" to reps, "sets" to sets, "minutes" to minutes, "km" to km, "kg" to kg,
        "t" to timeMillis, "source" to source,
    ))

    /** "3 × 12 squats", "5 km run", "30 min yoga". */
    fun describe(hindi: Boolean = false): String {
        val name = Exercises.label(exercise, hindi)
        val parts = mutableListOf<String>()
        if (reps > 0) parts += if (sets > 1) "$sets × $reps $name" else "$reps $name"
        if (km > 0) parts += "${fmt(km)} km $name"
        if (minutes > 0) parts += if (parts.isEmpty()) "${fmt(minutes)} min $name" else "${fmt(minutes)} min"
        if (kg > 0) parts += "@ ${fmt(kg)} kg"
        return if (parts.isEmpty()) name else parts.joinToString(", ")
    }

    companion object {
        fun fromJson(line: String): WorkoutEntry? = try {
            val m = Json.parse(line) as Map<*, *>
            fun d(k: String) = (m[k] as? Number)?.toDouble() ?: 0.0
            WorkoutEntry(m["exercise"] as String, d("reps").toInt(), max(d("sets").toInt(), 1), d("minutes"), d("km"), d("kg"),
                d("t").toLong(), (m["source"] as? String) ?: "chat")
        } catch (t: Throwable) { null }
    }
}

internal fun fmt(v: Double): String = if (abs(v - Math.round(v)) < 0.05) Math.round(v).toString()
    else String.format(java.util.Locale.US, "%.1f", v)

/** The exercises Healix knows, with the words people use for them. */
object Exercises {
    /** canonical name -> (English label, Hindi label, words) */
    private val all: List<Triple<String, Pair<String, String>, List<String>>> = listOf(
        Triple("pushups", "push-ups" to "पुश-अप", listOf("push-ups", "push ups", "pushups", "push-up", "pushup", "push up", "dand", "dhand", "पुश-अप", "पुशअप", "डंड")),
        Triple("squats", "squats" to "स्क्वाट", listOf("squats", "squat", "uthak baithak", "uthak-baithak", "baithak", "उठक बैठक", "उठक-बैठक", "बैठक", "स्क्वाट")),
        Triple("situps", "sit-ups" to "सिट-अप", listOf("sit-ups", "sit ups", "situps", "sit-up", "situp", "crunches", "crunch", "सिट-अप", "सिटअप")),
        Triple("pullups", "pull-ups" to "पुल-अप", listOf("pull-ups", "pull ups", "pullups", "pull-up", "pullup", "chin-ups", "chinups", "पुल-अप")),
        Triple("lunges", "lunges" to "लंज", listOf("lunges", "lunge", "लंज")),
        Triple("burpees", "burpees" to "बर्पी", listOf("burpees", "burpee", "बर्पी")),
        Triple("jumping_jacks", "jumping jacks" to "जंपिंग जैक", listOf("jumping jacks", "jumping jack", "star jumps", "जंपिंग जैक")),
        Triple("curls", "curls" to "कर्ल", listOf("bicep curls", "biceps curls", "curls", "curl", "कर्ल")),
        Triple("bench_press", "bench press" to "बेंच प्रेस", listOf("bench press", "bench", "बेंच प्रेस")),
        Triple("deadlift", "deadlifts" to "डेडलिफ्ट", listOf("deadlifts", "deadlift", "डेडलिफ्ट")),
        Triple("plank", "plank" to "प्लैंक", listOf("plank", "planks", "प्लैंक")),
        Triple("run", "run" to "दौड़", listOf("ran", "run", "running", "jog", "jogged", "jogging", "daud", "doda", "दौड़", "दौड़ा", "दौड़ी")),
        Triple("walk", "walk" to "सैर", listOf("walked", "walk", "walking", "chala", "chali", "chalna", "sair", "टहल", "चला", "चली", "सैर")),
        Triple("cycle", "cycling" to "साइकिलिंग", listOf("cycled", "cycling", "cycle", "bike ride", "biked", "साइकिल")),
        Triple("swim", "swimming" to "तैराकी", listOf("swam", "swim", "swimming", "tairaki", "तैराकी", "तैरा")),
        Triple("yoga", "yoga" to "योग", listOf("yoga", "pranayam", "surya namaskar", "योग", "प्राणायाम", "सूर्य नमस्कार")),
        Triple("skipping", "skipping" to "रस्सी कूद", listOf("skipping", "skipped rope", "jump rope", "rassi", "रस्सी")),
        Triple("gym", "gym workout" to "जिम", listOf("gym", "workout", "weights", "जिम", "वर्कआउट")),
    )

    fun label(canonical: String, hindi: Boolean): String =
        all.firstOrNull { it.first == canonical }?.second?.let { if (hindi) it.second else it.first } ?: canonical.replace('_', ' ')

    /** The exercise named in [text], preferring the longest matching word. */
    fun find(text: String): String? {
        val t = " " + text.lowercase() + " "
        var best: String? = null
        var bestLen = 0
        for ((canon, _, words) in all) for (w in words) {
            val hit = if (w.all { it in 'a'..'z' }) Regex("(?<![a-z])" + Regex.escape(w) + "(?![a-z])").containsMatchIn(t) else t.contains(w)
            if (hit && w.length > bestLen) { best = canon; bestLen = w.length }
        }
        return best
    }

    val cameraFriendly = listOf("squats", "pushups", "jumping_jacks", "situps", "lunges", "burpees")
}

/** Turns "I did 3 sets of 12 squats" or "aaj 5 km daud" into a [WorkoutEntry]. */
object WorkoutParser {
    private val numberWords = mapOf(
        "one" to 1, "two" to 2, "three" to 3, "four" to 4, "five" to 5, "six" to 6, "seven" to 7, "eight" to 8, "nine" to 9,
        "ten" to 10, "twelve" to 12, "fifteen" to 15, "twenty" to 20, "thirty" to 30, "forty" to 40, "fifty" to 50, "hundred" to 100,
        "ek" to 1, "do" to 2, "teen" to 3, "char" to 4, "paanch" to 5, "panch" to 5, "das" to 10, "bees" to 20, "tees" to 30, "pachas" to 50, "sau" to 100,
    )
    private val asking = listOf("how ", "how many", "should i", "can i", "kaise", "kitne ", "kitna", "what is", "what's", "?",
        "kya ", "क्या", "कैसे", "कितने", "summary", "this week", "today did", "progress")
    private val did = listOf("did", "done", "finished", "completed", "ran", "walked", "cycled", "swam", "log", "add", "track", "record",
        "kiye", "kiya", "ki ", "kar li", "kar liya", "kar liye", "kiye hai", "maine", "aaj", "chala", "chali", "daud", "मैंने",
        "किए", "किया", "की", "कर ली", "कर लिए", "आज")

    private val setsRe = Regex("(\\d+)\\s*(sets?|set of|×|x)\\s*(of\\s*)?(\\d+)", RegexOption.IGNORE_CASE)
    private val xRe = Regex("(\\d+)\\s*[x×]\\s*(\\d+)", RegexOption.IGNORE_CASE)
    private val kmRe = Regex("(\\d+(\\.\\d+)?)\\s*(km|kilomet(er|re)s?|k\\b|किलोमीटर|किमी)", RegexOption.IGNORE_CASE)
    private val minRe = Regex("(\\d+(\\.\\d+)?)\\s*(min|mins|minutes?|minute|minat|मिनट)", RegexOption.IGNORE_CASE)
    private val hourRe = Regex("(\\d+(\\.\\d+)?)\\s*(h|hr|hrs|hours?|ghanta|ghante|घंटा|घंटे)\\b", RegexOption.IGNORE_CASE)
    private val secRe = Regex("(\\d+)\\s*(s|sec|secs|seconds?|सेकंड)\\b", RegexOption.IGNORE_CASE)
    private val kgRe = Regex("(\\d+(\\.\\d+)?)\\s*(kg|kgs|kilo|kilos|किलो)\\b", RegexOption.IGNORE_CASE)
    private val numRe = Regex("\\d+")

    private fun words2digits(text: String): String {
        var t = " " + text.lowercase() + " "
        for ((w, n) in numberWords) t = t.replace(Regex("(?<![a-z])$w(?![a-z])"), n.toString())
        return t.trim()
    }

    /** True when the words report exercise that was done (not a question about it). */
    fun isLog(text: String): Boolean {
        val t = " " + text.lowercase() + " "
        if (asking.any { t.contains(it) } && !t.contains(" log ") && !t.contains("add ")) return false
        return parse(text) != null && (did.any { t.contains(it) } || numRe.containsMatchIn(t))
    }

    fun parse(text: String, nowMillis: Long = 0L): WorkoutEntry? {
        val exercise = Exercises.find(text) ?: return null
        val t = words2digits(text)
        var reps = 0; var sets = 1; var minutes = 0.0; var km = 0.0
        val kg = kgRe.find(t)?.groupValues?.get(1)?.toDouble() ?: 0.0
        var rest = kgRe.replace(t, " ")
        kmRe.find(rest)?.let { km = it.groupValues[1].toDouble(); rest = rest.replace(it.value, " ") }
        hourRe.find(rest)?.let { minutes += it.groupValues[1].toDouble() * 60; rest = rest.replace(it.value, " ") }
        minRe.find(rest)?.let { minutes += it.groupValues[1].toDouble(); rest = rest.replace(it.value, " ") }
        secRe.find(rest)?.let { minutes += it.groupValues[1].toDouble() / 60.0; rest = rest.replace(it.value, " ") }
        val s = setsRe.find(rest)
        if (s != null) { sets = s.groupValues[1].toInt(); reps = s.groupValues[4].toInt(); rest = rest.replace(s.value, " ") }
        else xRe.find(rest)?.let { sets = it.groupValues[1].toInt(); reps = it.groupValues[2].toInt(); rest = rest.replace(it.value, " ") }
        if (reps == 0) numRe.find(rest)?.let { reps = it.value.toInt() }
        if (exercise in setOf("run", "walk", "cycle", "swim", "yoga", "plank", "skipping", "gym") && (km > 0 || minutes > 0)) reps = 0
        if (reps > 2000 || sets > 50 || km > 300 || minutes > 600) return null
        if (reps == 0 && km == 0.0 && minutes == 0.0) return null
        return WorkoutEntry(exercise, reps, sets, minutes, km, kg, nowMillis, "chat")
    }
}

/** "How much did I work out this week?" */
object ActivityQuestion {
    enum class Period { TODAY, WEEK }
    private val asks = listOf("how much did i", "how many did i", "my workout", "my workouts", "workout summary", "fitness summary",
        "activity summary", "my activity", "my progress", "what did i do", "how active", "my steps", "how many steps", "steps today",
        "kitni exercise", "kitna exercise", "kitni kasrat", "kitne kadam", "kitne steps", "mera workout", "meri exercise",
        "कितनी कसरत", "कितने कदम", "मेरा वर्कआउट", "मेरी कसरत", "कितने स्टेप")

    fun match(text: String): Period? {
        val t = text.lowercase()
        if (asks.none { t.contains(it) }) return null
        return if (t.contains("week") || t.contains("hafte") || t.contains("हफ़्ते") || t.contains("हफ्ते") || t.contains("7 days")) Period.WEEK else Period.TODAY
    }
}

object FitnessSummary {
    /** Start of the day (local) for [nowMillis], given the zone offset. */
    fun dayStart(nowMillis: Long, offsetMillis: Long): Long {
        val local = nowMillis + offsetMillis
        val day = 86_400_000L
        val mod = ((local % day) + day) % day
        return local - mod - offsetMillis
    }

    fun summarize(entries: List<WorkoutEntry>, period: ActivityQuestion.Period, nowMillis: Long, offsetMillis: Long,
                  steps: Int?, hindi: Boolean): String {
        val start = if (period == ActivityQuestion.Period.TODAY) dayStart(nowMillis, offsetMillis)
            else dayStart(nowMillis, offsetMillis) - 6 * 86_400_000L
        val inPeriod = entries.filter { it.timeMillis >= start }
        val whenText = if (period == ActivityQuestion.Period.TODAY) Lang.t(hindi, "today", "आज") else Lang.t(hindi, "in the last 7 days", "पिछले 7 दिनों में")
        val stepsLine = if (steps != null && period == ActivityQuestion.Period.TODAY)
            Lang.t(hindi, "Steps: about $steps.", "क़दम: लगभग $steps।") else null
        if (inPeriod.isEmpty()) {
            return listOfNotNull(Lang.t(hindi, "No workouts logged $whenText yet. Tell me what you did, like \"I did 20 push-ups\", or tap + for the camera counter.",
                "$whenText अभी कोई कसरत दर्ज नहीं है। बताइए क्या किया, जैसे \"मैंने 20 पुश-अप किए\", या कैमरा काउंटर के लिए + दबाइए।"), stepsLine).joinToString("\n")
        }
        val byExercise = LinkedHashMap<String, MutableList<WorkoutEntry>>()
        for (e in inPeriod) byExercise.getOrPut(e.exercise) { mutableListOf() }.add(e)
        val lines = byExercise.map { (ex, list) ->
            val reps = list.sumOf { it.totalReps }
            val km = list.sumOf { it.km }
            val mins = list.sumOf { it.minutes }
            val parts = mutableListOf<String>()
            if (reps > 0) parts += "$reps"
            if (km > 0) parts += "${fmt(km)} km"
            if (mins > 0) parts += "${fmt(mins)} min"
            "• ${Exercises.label(ex, hindi)}: ${parts.joinToString(", ")}"
        }
        val days = inPeriod.map { dayStart(it.timeMillis, offsetMillis) }.distinct().size
        val head = if (period == ActivityQuestion.Period.WEEK)
            Lang.t(hindi, "You were active on $days of the last 7 days. Nice work!", "पिछले 7 में से $days दिन आपने कसरत की। बहुत बढ़िया!")
        else Lang.t(hindi, "Here's what you did today:", "आज आपने यह किया:")
        return (listOf(head) + lines + listOfNotNull(stepsLine)).joinToString("\n")
    }
}

/**
 * Counts exercise reps from the camera, without a pose model. Each frame is
 * summed row by row along the screen's up-down axis, and compared with a slowly
 * moving average of earlier frames: whatever moves shows up as a difference, the
 * still room cancels out. The "centre of mass" of that difference goes up and down
 * once per rep (squats, push-ups, sit-ups, jumping jacks); each full swing, past a
 * threshold that adapts to how big the movement is, counts as one rep.
 *
 * Frames are small grey grids (about 48 × 64). [verticalIsX] says whether the
 * screen's up-down direction runs along the grid's x axis (camera sensors are
 * usually turned 90 degrees from the screen).
 */
class RepCounter(private val minRepMs: Long = 700, private val minRange: Double = 0.04) {
    private var mean: DoubleArray? = null
    private var frames = 0
    private var smooth = -1.0
    private var seen = false
    private var lo = 0.0
    private var hi = 0.0
    private var state = 0
    private var lastFlip = 0L
    private var halves = 0
    var reps = 0
        private set
    /** 0 to 1: how much of the picture differs from the empty room (someone is in view). */
    var coverage = 0.0
        private set
    /** Where the moving body sits between its lowest and highest point, 0 to 1, for drawing. */
    var level = 0.5
        private set

    /** Feeds one frame of grey levels (0..255), [w] × [h]. Returns the rep count so far. */
    fun feed(grey: IntArray, w: Int, h: Int, tMillis: Long, verticalIsX: Boolean): Int {
        val along = if (verticalIsX) w else h
        val across = if (verticalIsX) h else w
        val p = DoubleArray(along)
        for (y in 0 until h) for (x in 0 until w) p[if (verticalIsX) x else y] += grey[y * w + x].toDouble()
        val m = mean ?: p.copyOf().also { mean = it }
        frames++
        // A row counts as "body" when it differs clearly from the empty room.
        val floor = across * 255.0 * 0.03
        var changed = 0
        val d = DoubleArray(along)
        for (i in 0 until along) { d[i] = abs(p[i] - m[i]); if (d[i] > floor) changed++ }
        val lightChange = changed > along * 0.9
        var sum = 0.0
        var at = 0.0
        for (i in 0 until along) {
            val v = d[i] - floor
            if (v > 0) { sum += v; at += v * i }
            // Learn the room fast at the start or after a light change; elsewhere only
            // where nothing is moving, so a person standing in view isn't learned away.
            val rate = when {
                frames < 8 || lightChange -> 0.3
                d[i] > floor -> 0.001
                else -> 0.05
            }
            m[i] += (p[i] - m[i]) * rate
        }
        coverage = (changed.toDouble() / along).coerceIn(0.0, 1.0)
        if (frames < 8 || lightChange || sum <= 0) return reps
        val c = at / sum / along
        smooth = if (smooth < 0) c else smooth * 0.4 + c * 0.6
        if (!seen) { hi = smooth; lo = smooth; seen = true }
        hi = max(hi - 0.0015, smooth)
        lo = min(lo + 0.0015, smooth)
        val range = hi - lo
        if (range < minRange) return reps
        level = ((smooth - lo) / range).coerceIn(0.0, 1.0)
        if (level > 0.7 && state != 1) {
            if (state == -1 && tMillis - lastFlip >= minRepMs / 2) { halves++; if (halves % 2 == 0) reps++ }
            state = 1; lastFlip = tMillis
        } else if (level < 0.3 && state != -1) {
            if (state == 1 && tMillis - lastFlip >= minRepMs / 2) { halves++; if (halves % 2 == 0) reps++ }
            state = -1; lastFlip = tMillis
        }
        return reps
    }

    fun reset() { mean = null; frames = 0; smooth = -1.0; seen = false; lo = 0.0; hi = 0.0; state = 0; halves = 0; reps = 0; level = 0.5 }
}
