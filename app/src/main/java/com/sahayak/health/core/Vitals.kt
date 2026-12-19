package com.sahayak.health.core

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

/*
 * Health checks from the phone's own sensors. Everything here is plain math with no
 * Android code, so it is tested on a computer (app/src/test).
 *
 * These are WELLNESS ESTIMATES, not medical tests. They don't diagnose anything and
 * don't replace a lab test or a doctor. The app says so wherever it shows a result.
 */

enum class Quality { GOOD, FAIR, POOR }

/** Small signal-processing toolkit: resampling, zero-phase filters, spectrum peak, beats. */
object Signal {
    /** Linear resampling of (t, x) onto an even grid at [fs] Hz, from t[0] to t[last]. */
    fun resample(t: DoubleArray, x: DoubleArray, fs: Double): DoubleArray {
        if (t.size < 2) return DoubleArray(0)
        val n = ((t[t.size - 1] - t[0]) * fs).toInt() + 1
        val out = DoubleArray(n)
        var j = 0
        for (i in 0 until n) {
            val ti = t[0] + i / fs
            while (j < t.size - 2 && t[j + 1] < ti) j++
            val dt = t[j + 1] - t[j]
            val a = if (dt <= 0) 0.0 else ((ti - t[j]) / dt).coerceIn(0.0, 1.0)
            out[i] = x[j] + a * (x[j + 1] - x[j])
        }
        return out
    }

    fun mean(x: DoubleArray): Double = if (x.isEmpty()) 0.0 else x.sum() / x.size

    fun std(x: DoubleArray): Double {
        if (x.size < 2) return 0.0
        val m = mean(x)
        var s = 0.0
        for (v in x) s += (v - m) * (v - m)
        return sqrt(s / (x.size - 1))
    }

    /** Second-order filter section (RBJ cookbook), run forward and backward for zero phase. */
    class Biquad(val b0: Double, val b1: Double, val b2: Double, val a1: Double, val a2: Double) {
        fun apply(x: DoubleArray): DoubleArray {
            val y = DoubleArray(x.size)
            var x1 = x.firstOrNull() ?: 0.0; var x2 = x1
            // Start in the steady state for the first value, which avoids a jump at the start.
            val dc = (b0 + b1 + b2) / (1 + a1 + a2)
            var y1 = x1 * dc; var y2 = y1
            for (i in x.indices) {
                val v = b0 * x[i] + b1 * x1 + b2 * x2 - a1 * y1 - a2 * y2
                x2 = x1; x1 = x[i]; y2 = y1; y1 = v
                y[i] = v
            }
            return y
        }
    }

    fun lowpass(fc: Double, fs: Double): Biquad {
        val w = 2 * PI * fc / fs; val alpha = sin(w) / (2 * 0.7071); val c = cos(w); val a0 = 1 + alpha
        return Biquad((1 - c) / 2 / a0, (1 - c) / a0, (1 - c) / 2 / a0, -2 * c / a0, (1 - alpha) / a0)
    }

    fun highpass(fc: Double, fs: Double): Biquad {
        val w = 2 * PI * fc / fs; val alpha = sin(w) / (2 * 0.7071); val c = cos(w); val a0 = 1 + alpha
        return Biquad((1 + c) / 2 / a0, -(1 + c) / a0, (1 + c) / 2 / a0, -2 * c / a0, (1 - alpha) / a0)
    }

    /** Zero-phase filtering with mirrored padding at both ends. */
    fun filtfilt(x: DoubleArray, f: Biquad, pad: Int): DoubleArray {
        if (x.isEmpty()) return x
        val p = min(pad, x.size - 1)
        val ext = DoubleArray(x.size + 2 * p)
        for (i in 0 until p) ext[i] = 2 * x[0] - x[p - i]
        for (i in x.indices) ext[p + i] = x[i]
        for (i in 0 until p) ext[p + x.size + i] = 2 * x[x.size - 1] - x[x.size - 2 - i]
        val fwd = f.apply(ext)
        val back = f.apply(fwd.reversedArray()).reversedArray()
        return back.copyOfRange(p, p + x.size)
    }

    fun bandpass(x: DoubleArray, fs: Double, lo: Double, hi: Double): DoubleArray {
        val pad = (fs / lo).toInt().coerceAtLeast(3)
        val m = mean(x)
        val centred = DoubleArray(x.size) { x[it] - m }
        return filtfilt(filtfilt(centred, highpass(lo, fs), pad), lowpass(hi, fs), pad)
    }

    /** Power of [x] at [hz] (Hann window applied by the caller). */
    private fun power(x: DoubleArray, fs: Double, hz: Double): Double {
        val w = 2 * PI * hz / fs
        var re = 0.0; var im = 0.0
        for (i in x.indices) { re += x[i] * cos(w * i); im -= x[i] * sin(w * i) }
        return re * re + im * im
    }

    data class Peak(val hz: Double, val ratio: Double)

    /**
     * The strongest frequency between [lo] and [hi] Hz, and how much of the band's
     * power sits near it (0 to 1). A clean rhythm gives a high ratio.
     */
    fun spectrumPeak(x: DoubleArray, fs: Double, lo: Double, hi: Double, step: Double, near: Double): Peak {
        if (x.size < 8) return Peak(0.0, 0.0)
        val n = x.size
        val win = DoubleArray(n) { x[it] * (0.5 - 0.5 * cos(2 * PI * it / (n - 1))) }
        val freqs = ArrayList<Double>()
        var f = lo
        while (f <= hi + 1e-9) { freqs += f; f += step }
        val p = DoubleArray(freqs.size) { power(win, fs, freqs[it]) }
        var best = 0
        for (i in p.indices) if (p[i] > p[best]) best = i
        // Refine the top with a parabola through its neighbours.
        var hz = freqs[best]
        if (best > 0 && best < p.size - 1) {
            val a = p[best - 1]; val b = p[best]; val c = p[best + 1]
            val d = a - 2 * b + c
            if (d != 0.0) hz += (0.5 * (a - c) / d).coerceIn(-0.5, 0.5) * step
        }
        var total = 0.0; var around = 0.0
        for (i in p.indices) { total += p[i]; if (abs(freqs[i] - freqs[best]) <= near) around += p[i] }
        return Peak(hz, if (total > 0) around / total else 0.0)
    }

    /** Peaks (with sub-sample position) at least [minDist] samples apart. */
    fun peaks(y: DoubleArray, minDist: Int): List<Double> {
        val idx = ArrayList<Int>()
        for (i in 1 until y.size - 1) {
            if (y[i] > 0 && y[i] > y[i - 1] && y[i] >= y[i + 1]) {
                if (idx.isNotEmpty() && i - idx.last() < minDist) {
                    if (y[i] > y[idx.last()]) idx[idx.size - 1] = i
                } else idx += i
            }
        }
        return idx.map { i ->
            val a = y[i - 1]; val b = y[i]; val c = y[i + 1]
            val d = a - 2 * b + c
            if (d == 0.0) i.toDouble() else i + (0.5 * (a - c) / d).coerceIn(-0.5, 0.5)
        }
    }

    fun median(v: List<Double>): Double {
        if (v.isEmpty()) return 0.0
        val s = v.sorted()
        return if (s.size % 2 == 1) s[s.size / 2] else (s[s.size / 2 - 1] + s[s.size / 2]) / 2
    }
}

data class PulseResult(
    /** Beats per minute; null when the signal wasn't clean enough to give a number. */
    val bpm: Double?,
    /** Beat-to-beat variation (RMSSD) in milliseconds; only when the signal is good. */
    val rmssdMs: Double?,
    val quality: Quality,
    val spectralBpm: Double,
    val beatBpm: Double,
    val beats: Int,
    /** The cleaned pulse wave, for drawing. */
    val wave: DoubleArray,
)

/**
 * Pulse from the colour of the skin (photoplethysmography). With a fingertip on the
 * camera and the flash on, each heartbeat pushes blood into the fingertip and the red
 * light reaching the camera dips. From the face, the colour changes are tiny, so the
 * red, green and blue channels are combined (the CHROM method, de Haan & Jeanne 2013).
 */
object PulseAnalyzer {
    const val FS = 30.0
    private const val LO = 0.7   // 42 beats a minute
    private const val HI = 3.5   // 210 beats a minute

    /** Fingertip: [t] seconds, [red] average red value per frame. */
    fun fingertip(t: DoubleArray, red: DoubleArray): PulseResult {
        val x = Signal.resample(t, red, FS)
        // More blood means less light: flip so each beat is a peak.
        return analyze(DoubleArray(x.size) { -x[it] })
    }

    /** Face: average red, green and blue per frame from a patch of skin. */
    fun face(t: DoubleArray, r: DoubleArray, g: DoubleArray, b: DoubleArray): PulseResult {
        val rr = Signal.resample(t, r, FS); val gg = Signal.resample(t, g, FS); val bb = Signal.resample(t, b, FS)
        if (rr.size < 8) return analyze(rr)
        val mr = Signal.mean(rr).coerceAtLeast(1e-6); val mg = Signal.mean(gg).coerceAtLeast(1e-6); val mb = Signal.mean(bb).coerceAtLeast(1e-6)
        val xs = DoubleArray(rr.size) { 3 * rr[it] / mr - 2 * gg[it] / mg }
        val ys = DoubleArray(rr.size) { 1.5 * rr[it] / mr + gg[it] / mg - 1.5 * bb[it] / mb }
        val xf = Signal.bandpass(xs, FS, LO, HI); val yf = Signal.bandpass(ys, FS, LO, HI)
        val sy = Signal.std(yf)
        val alpha = if (sy > 0) Signal.std(xf) / sy else 0.0
        return analyze(DoubleArray(xf.size) { xf[it] - alpha * yf[it] }, filtered = true)
    }

    fun analyze(x: DoubleArray, filtered: Boolean = false): PulseResult {
        if (x.size < FS * 6) return PulseResult(null, null, Quality.POOR, 0.0, 0.0, 0, DoubleArray(0))
        val y = if (filtered) x else Signal.bandpass(x, FS, LO, HI)
        val peak = Signal.spectrumPeak(y, FS, LO, HI, 1.0 / 120.0, 0.1)
        val specBpm = peak.hz * 60
        val minDist = (FS / peak.hz * 0.6).toInt().coerceAtLeast(5)
        val beats = Signal.peaks(y, minDist)
        val intervals = (1 until beats.size).map { (beats[it] - beats[it - 1]) / FS }
        val med = Signal.median(intervals)
        val clean = intervals.filter { med > 0 && abs(it - med) / med < 0.25 }
        val beatBpm = if (med > 0) 60 / med else 0.0
        val agree = if (specBpm > 0) abs(beatBpm - specBpm) / specBpm else 1.0
        val okShare = if (intervals.isEmpty()) 0.0 else clean.size.toDouble() / intervals.size
        val quality = when {
            peak.ratio >= 0.30 && agree < 0.08 && okShare >= 0.8 && clean.size >= 10 -> Quality.GOOD
            peak.ratio >= 0.18 && agree < 0.12 && okShare >= 0.6 && clean.size >= 6 -> Quality.FAIR
            else -> Quality.POOR
        }
        var rmssd: Double? = null
        if (quality == Quality.GOOD) {
            var s = 0.0; var n = 0
            for (i in 1 until intervals.size) {
                val a = intervals[i - 1]; val b = intervals[i]
                if (abs(a - med) / med < 0.25 && abs(b - med) / med < 0.25) { s += (b - a) * (b - a); n++ }
            }
            if (n >= 8) rmssd = sqrt(s / n) * 1000
        }
        val bpm = if (quality == Quality.POOR) null else (specBpm + beatBpm) / 2
        return PulseResult(bpm, rmssd, quality, specBpm, beatBpm, beats.size, y)
    }

    /** Is the fingertip covering the camera and flash? (red strong, green and blue weak) */
    fun fingerCovers(r: Double, g: Double, b: Double): Boolean = r > 90 && r > 1.8 * g && r > 1.8 * b

    fun restingNote(bpm: Double, hindi: Boolean): String? = when {
        bpm < 50 -> Lang.t(hindi, "This is below the usual resting range (50 to 100). It can be normal for very fit people. If you feel dizzy or faint, talk to a doctor.",
            "यह आराम की आम सीमा (50 से 100) से कम है। बहुत फ़िट लोगों में यह सामान्य हो सकता है। चक्कर या बेहोशी लगे तो डॉक्टर से बात करें।")
        bpm > 100 -> Lang.t(hindi, "This is above the usual resting range (50 to 100). Sit quietly for 5 minutes and check again. If it stays high or you feel unwell, talk to a doctor.",
            "यह आराम की आम सीमा (50 से 100) से ज़्यादा है। 5 मिनट चुपचाप बैठकर फिर जाँचें। ज़्यादा रहे या तबीयत ठीक न लगे तो डॉक्टर से बात करें।")
        else -> null
    }
}

data class BreathResult(val perMinute: Double?, val quality: Quality, val tooMuchMovement: Boolean, val wave: DoubleArray)

/**
 * Breathing rate with the phone resting on the chest or belly while lying down: the
 * accelerometer feels the chest rise and fall (Valentine et al., Digital Health 2022).
 */
object BreathAnalyzer {
    const val FS = 10.0

    fun analyze(t: DoubleArray, ax: DoubleArray, ay: DoubleArray, az: DoubleArray): BreathResult {
        val axes = listOf(ax, ay, az).map { Signal.resample(t, it, FS) }
        if (axes[0].size < FS * 20) return BreathResult(null, Quality.POOR, false, DoubleArray(0))
        // Fast shaking means the phone was moved or held, not resting on the chest.
        val shake = axes.maxOf { Signal.std(Signal.filtfilt(it, Signal.highpass(2.0, FS), 10)) }
        val filtered = axes.map { Signal.bandpass(it, FS, 0.08, 0.9) }
        val best = filtered.maxByOrNull { Signal.std(it) }!!
        val peak = Signal.spectrumPeak(best, FS, 0.1, 0.7, 0.0025, 0.04)
        val specRate = peak.hz * 60
        val minDist = (FS / peak.hz * 0.6).toInt().coerceAtLeast(5)
        val breaths = Signal.peaks(best, minDist)
        val intervals = (1 until breaths.size).map { (breaths[it] - breaths[it - 1]) / FS }
        val med = Signal.median(intervals)
        val countRate = if (med > 0) 60 / med else 0.0
        val agree = if (specRate > 0) abs(countRate - specRate) else 99.0
        val moving = shake > 0.35
        val quality = when {
            moving -> Quality.POOR
            peak.ratio >= 0.30 && agree <= 2.5 && breaths.size >= 5 -> Quality.GOOD
            peak.ratio >= 0.18 && agree <= 4.0 && breaths.size >= 4 -> Quality.FAIR
            else -> Quality.POOR
        }
        val rate = if (quality == Quality.POOR) null else (specRate + countRate) / 2
        return BreathResult(rate, quality, moving, best)
    }

    fun note(rate: Double, hindi: Boolean): String? = when {
        rate < 10 -> Lang.t(hindi, "This is slower than the usual resting range (12 to 20 a minute).", "यह आराम की आम सीमा (12 से 20 प्रति मिनट) से धीमा है।")
        rate > 22 -> Lang.t(hindi, "This is faster than the usual resting range (12 to 20 a minute). If you feel short of breath, get medical help.",
            "यह आराम की आम सीमा (12 से 20 प्रति मिनट) से तेज़ है। साँस फूल रही हो तो डॉक्टर की मदद लें।")
        else -> null
    }
}

/**
 * Five-times sit-to-stand: with the phone held flat against the chest, every stand
 * and every sit tips the body forward and back. Each lean is one move; five stands
 * from sitting are nine moves (stand, sit, stand, sit, ... stand).
 */
class StandCounter(val stands: Int = 5) {
    private var g = DoubleArray(3)
    private var base: DoubleArray? = null
    private val baseSum = DoubleArray(3)
    private var baseN = 0
    private var startT = -1.0
    private var lastT = 0.0
    private var leaning = false
    private var leanStart = 0.0
    var moves = 0
        private set
    var angle = 0.0
        private set

    val standsDone: Int get() = (moves + 1) / 2
    val done: Boolean get() = moves >= stands * 2 - 1

    /** Feed one accelerometer reading; returns true when a new move was counted. */
    fun feed(t: Double, ax: Double, ay: Double, az: Double): Boolean {
        if (startT < 0) { startT = t; lastT = t; g = doubleArrayOf(ax, ay, az) }
        val dt = (t - lastT).coerceIn(0.0, 0.2)
        lastT = t
        val a = 1 - kotlin.math.exp(-dt * 2 * PI * 1.5)   // about 1.5 Hz low-pass: the slow tilt
        for (i in 0..2) g[i] += a * (doubleArrayOf(ax, ay, az)[i] - g[i])
        if (base == null) {
            if (t - startT >= 0.3) { for (i in 0..2) baseSum[i] += g[i]; baseN++ }
            if (t - startT >= 1.0 && baseN > 0) base = DoubleArray(3) { baseSum[it] / baseN }
            return false
        }
        val b = base!!
        val dot = g[0] * b[0] + g[1] * b[1] + g[2] * b[2]
        val n = sqrt(g[0] * g[0] + g[1] * g[1] + g[2] * g[2]) * sqrt(b[0] * b[0] + b[1] * b[1] + b[2] * b[2])
        angle = if (n > 0) Math.toDegrees(acos((dot / n).coerceIn(-1.0, 1.0))) else 0.0
        if (!leaning && angle > 22) { leaning = true; leanStart = t }
        else if (leaning && angle < 12) {
            leaning = false
            if (t - leanStart >= 0.25) { moves++; return true }
        }
        return false
    }

    companion object {
        /** Mean times for five stands by age (Bohannon et al., Isokinetics and Exercise Science 2010). */
        val reference = listOf("60 to 69" to 7.8, "70 to 79" to 9.3, "80 to 85" to 10.8)
    }
}

/**
 * Near vision with a "tumbling E", the same kind of test as the Peek Acuity app
 * (JAMA Ophthalmology 2015), shown at 40 cm. Five letters a line; three right passes it.
 */
class VisionTest(private val random: java.util.Random = java.util.Random(), startLogMar: Double = 0.6) {
    enum class Dir { RIGHT, DOWN, LEFT, UP }

    var level = startLogMar
        private set
    var shown = 0
        private set
    private var right = 0
    private var passedAny = false
    var best: Double? = null
        private set
    var finished = false
        private set
    var current: Dir = Dir.values()[random.nextInt(4)]
        private set

    /** Answer for the E on screen; null means "I can't see it". */
    fun answer(d: Dir?) {
        if (finished) return
        shown++
        if (d == current) right++
        val wrong = shown - right
        when {
            right >= 3 -> pass()
            wrong >= 3 -> fail()
            else -> next()
        }
    }

    private fun pass() {
        best = level; passedAny = true
        if (level <= 0.0 + 1e-9) { finished = true; return }
        level = round1(level - 0.1); reset()
    }

    private fun fail() {
        if (passedAny) { finished = true; return }
        if (level >= 1.0 - 1e-9) { finished = true; return }
        level = round1(level + 0.1); reset()
    }

    private fun reset() { shown = 0; right = 0; next() }
    private fun next() {
        var d = Dir.values()[random.nextInt(4)]
        if (d == current) d = Dir.values()[(d.ordinal + 1 + random.nextInt(3)) % 4]
        current = d
    }

    companion object {
        private fun round1(v: Double) = Math.round(v * 10) / 10.0

        /** Height of the E in millimetres for a logMAR level at a distance (5 arc-minutes at logMAR 0). */
        fun letterMm(logMar: Double, distanceMm: Double): Double =
            2 * distanceMm * tan(Math.toRadians(5 * 10.0.pow(logMar) / 60.0 / 2))

        /** "6/9.5" style Snellen fraction for a logMAR level. */
        fun snellen(logMar: Double): String {
            val table = mapOf(0 to "6/6", 1 to "6/7.5", 2 to "6/9.5", 3 to "6/12", 4 to "6/15", 5 to "6/19",
                6 to "6/24", 7 to "6/30", 8 to "6/38", 9 to "6/48", 10 to "6/60")
            return table[Math.round(logMar * 10).toInt().coerceIn(0, 10)] ?: "6/60"
        }
    }
}

/** Which health check a spoken or typed request asks for. */
object LabIntent {
    enum class Kind { MENU, FINGER_PULSE, FACE_PULSE, BREATHING, SIT_TO_STAND, NEAR_VISION, WALK_TEST, BALANCE, STEADINESS, TAPPING, REACTION }

    private fun has(t: String, words: List<String>) = words.any { t.contains(it) }

    /** The lab_test tool's argument, with the person's own words as a fallback. */
    fun fromArg(arg: String, userText: String): Kind {
        val a = arg.lowercase()
        return when {
            "walk" in a || "tug" in a || "up_and_go" in a -> Kind.WALK_TEST
            "balance" in a -> Kind.BALANCE
            "steadi" in a || "tremor" in a || "shak" in a -> Kind.STEADINESS
            "tap" in a -> Kind.TAPPING
            "reaction" in a || "reflex" in a -> Kind.REACTION
            "face" in a -> Kind.FACE_PULSE
            "heart" in a || "pulse" in a -> Kind.FINGER_PULSE
            "breath" in a -> Kind.BREATHING
            "stand" in a || "leg" in a -> Kind.SIT_TO_STAND
            "vision" in a || "eye" in a -> Kind.NEAR_VISION
            else -> match(userText) ?: Kind.MENU
        }
    }

    fun match(text: String): Kind? {
        val t = text.lowercase()
        val pulse = listOf("heart rate", "heartrate", "pulse", "heart beat", "heartbeat", "dhadkan", "धड़कन", "धडकन", "नब्ज़", "नब्ज", "nabz", "nabj", "पल्स", "bpm")
        val face = listOf("face", "chehra", "chehre", "चेहर")
        val breath = listOf("breathing rate", "breath rate", "breathing", "saans", "sans gin", "साँस", "सांस", "respiratory")
        val stand = listOf("sit to stand", "sit-to-stand", "leg strength", "chair stand", "pair ki taakat", "pairon ki", "पैरों की ताक़त", "पैरों की ताकत", "uth baith", "उठ-बैठ", "उठक")
        val vision = listOf("vision", "eye test", "eyesight", "eye check", "aankh", "ankh", "आँख", "आंख", "nazar", "नज़र", "नजर")
        val test = listOf("check", "test", "measure", "jaanch", "janch", "जाँच", "जांच", "naap", "नाप", "dekho", "batao", "kitni", "kitna", "कितनी", "कितना", "how")
        val walk = listOf("walk test", "up and go", "timed up", "fall risk", "falls check", "girne ka", "गिरने", "chalne ki jaanch", "चलने की जाँच")
        val balance = listOf("balance", "santulan", "संतुलन")
        val steady = listOf("tremor", "shaking hand", "hand shake", "hands shake", "steadiness", "kaanpte", "kaanpna", "haath kaanp", "हाथ काँप", "काँपना", "कंपन")
        val tapping = listOf("tapping", "tap test", "finger speed", "उँगली की रफ़्तार")
        val reaction = listOf("reaction time", "reflex", "reaction test", "प्रतिक्रिया")
        return when {
            has(t, walk) -> Kind.WALK_TEST
            has(t, balance) && (has(t, test) || t.contains("my balance")) -> Kind.BALANCE
            has(t, steady) -> Kind.STEADINESS
            has(t, tapping) -> Kind.TAPPING
            has(t, reaction) -> Kind.REACTION
            has(t, pulse) && has(t, face) -> Kind.FACE_PULSE
            has(t, pulse) && has(t, test) -> Kind.FINGER_PULSE
            has(t, breath) && has(t, test) -> Kind.BREATHING
            has(t, stand) -> Kind.SIT_TO_STAND
            has(t, vision) && has(t, test) -> Kind.NEAR_VISION
            has(t, listOf("health check", "lab test", "health test", "sensor test", "वेलनेस", "स्वास्थ्य जाँच", "health checks")) -> Kind.MENU
            else -> null
        }
    }
    /** A test someone asked for that a phone can't do, and what can. */
    data class Unsupported(val en: String, val hi: String, val useEn: String, val useHi: String)

    private val measure = listOf("check", "test", "measure", "scan", "jaanch", "janch", "jaanchna", "naap", "naapo", "napo", "nikalo",
        "जाँच", "जांच", "नाप", "चेक", "टेस्ट", "kitna hai", "kitni hai", "कितना है", "कितनी है")

    private val notOffered: List<Pair<List<String>, Unsupported>> = listOf(
        listOf("blood pressure", "bp ", " bp", "bp?", "बीपी", "रक्तचाप", "raktchap") to Unsupported("blood pressure", "बीपी",
            "A digital BP machine with an arm cuff does it at home; many pharmacies check it for free.", "बाँह पर पट्टे वाली डिजिटल बीपी मशीन से घर पर नाप सकते हैं; कई दवा की दुकानें मुफ़्त में नापती हैं।"),
        listOf("sugar", "glucose", "diabetes test", "hba1c", "शुगर", "ग्लूकोज़", "ग्लूकोज") to Unsupported("blood sugar", "शुगर",
            "A glucometer (finger-prick) at home, or a fasting sugar or HbA1c blood test at a lab.", "घर पर ग्लूकोमीटर (उँगली से ख़ून), या लैब में फ़ास्टिंग शुगर या HbA1c जाँच।"),
        listOf("oxygen", "spo2", "sp02", "saturation", "oximeter", "ऑक्सीजन") to Unsupported("oxygen level (SpO2)", "ऑक्सीजन (SpO2)",
            "A fingertip pulse oximeter. Phone cameras aren't accurate enough for oxygen yet.", "उँगली पर लगने वाला पल्स ऑक्सीमीटर। फ़ोन का कैमरा अभी ऑक्सीजन के लिए सटीक नहीं।"),
        listOf("temperature", "fever check", "bukhar naap", "bukhar check", "बुखार नाप", "तापमान") to Unsupported("body temperature", "शरीर का तापमान",
            "A thermometer. A phone can't measure body temperature.", "थर्मामीटर। फ़ोन शरीर का तापमान नहीं नाप सकता।"),
        listOf("hemoglobin", "haemoglobin", "anaemia", "anemia", "khoon ki kami", "ख़ून की कमी", "खून की कमी", "हीमोग्लोबिन") to Unsupported("haemoglobin (anaemia)", "हीमोग्लोबिन (ख़ून की कमी)",
            "A blood test (CBC) at a lab or health centre.", "लैब या स्वास्थ्य केंद्र में ख़ून की जाँच (CBC)।"),
        listOf("cholesterol", "lipid", "कोलेस्ट्रॉल") to Unsupported("cholesterol", "कोलेस्ट्रॉल",
            "A lipid profile blood test at a lab.", "लैब में लिपिड प्रोफ़ाइल ख़ून की जाँच।"),
        listOf("ecg", "ekg", "heart rhythm", "afib", "irregular heart", "ईसीजी") to Unsupported("ECG or heart rhythm", "ईसीजी या दिल की लय",
            "An ECG at a clinic. Healix can check your heart rate with the camera.", "क्लिनिक में ईसीजी। हीलिक्स कैमरा से धड़कन जाँच सकती है।"),
        listOf("hearing", "sunne", "kaan ki jaanch", "सुनने", "कान की जाँच") to Unsupported("hearing", "सुनने की क्षमता",
            "A hearing test (audiometry) at an ENT clinic. A phone hearing check is on Healix's list for later.", "ईएनटी क्लिनिक में सुनने की जाँच (ऑडियोमेट्री)। फ़ोन से सुनने की जाँच हीलिक्स में बाद में आएगी।"),
        listOf("thyroid", "tsh", "थायरॉइड", "थायराइड") to Unsupported("thyroid", "थायरॉइड",
            "A TSH blood test at a lab.", "लैब में TSH ख़ून की जाँच।"),
        listOf("urine", "kidney", "liver", "creatinine", "पेशाब", "किडनी", "लिवर") to Unsupported("urine, kidney or liver tests", "पेशाब, किडनी या लिवर की जाँच",
            "Blood and urine tests at a lab, as a doctor advises.", "डॉक्टर की सलाह पर लैब में ख़ून और पेशाब की जाँच।"),
        listOf("dengue", "malaria", "covid", "typhoid", "tb test", "डेंगू", "मलेरिया", "टाइफ़ाइड", "कोविड") to Unsupported("tests for infections like dengue or malaria", "डेंगू या मलेरिया जैसी जाँच",
            "A blood test at a lab or health centre; see a doctor if you have fever.", "लैब या स्वास्थ्य केंद्र में ख़ून की जाँच; बुखार हो तो डॉक्टर को दिखाएँ।"),
        listOf("weight", "bmi", "वज़न", "वजन") to Unsupported("weight or BMI", "वज़न या BMI",
            "A weighing scale. Healix can't weigh you.", "वज़न की मशीन। हीलिक्स वज़न नहीं नाप सकती।"),
    )

    /** A test that Healix can't do with a phone, when the person asks to take one. */
    fun unsupported(text: String): Unsupported? {
        val t = " " + text.lowercase() + " "
        if (!has(t, measure)) return null
        // "My BP was 150/95" reports a reading: that's a question for the guide, not a test request.
        if (t.replace("spo2", "").replace("sp02", "").replace("hba1c", "").any { it.isDigit() }) return null
        return notOffered.firstOrNull { (words, _) -> has(t, words) }?.second
    }
}

/** Keeps the max/min helpers in one place for the UI's live graphs. */
object Range01 {
    fun scale(v: DoubleArray): DoubleArray {
        if (v.isEmpty()) return v
        var lo = v[0]; var hi = v[0]
        for (x in v) { lo = min(lo, x); hi = max(hi, x) }
        val span = (hi - lo).takeIf { it > 1e-12 } ?: 1.0
        return DoubleArray(v.size) { (v[it] - lo) / span }
    }
}
