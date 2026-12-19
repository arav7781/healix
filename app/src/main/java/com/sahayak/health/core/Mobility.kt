package com.sahayak.health.core

import kotlin.math.abs
import kotlin.math.sqrt

/**
 * v0.6 phone-sensor checks for movement and the nervous system. Each is a well-studied
 * clinical test done with the phone's accelerometer or touch screen:
 *
 *  - Timed Up and Go (TUG): stand up, walk 3 m, turn, walk back, sit. CDC STEADI uses
 *    12 seconds or more as a sign of higher fall risk in older adults. Phone versions of the
 *    test were reviewed in Electronics 2020 (9:528).
 *  - Standing balance: how much the body sways in 20 s, feet together, phone held to the
 *    chest (the approach of smartphone fall-risk studies such as Sensors 2023). Compared
 *    only with your own earlier results: there is no agreed number for a phone.
 *  - Hand steadiness: the phone held flat at arm's length for 15 s; shaking at 3 to 12 Hz
 *    is measured. Phone tremor studies (JMIR 2020, Parkinson's monitoring) used the same idea.
 *  - Finger tapping speed: tap two targets in turn for 10 s per hand (the smartphone tapper
 *    of Lee et al., Parkinsonism Relat Disord 2016).
 *  - Reaction time: tap when the circle turns green, 5 tries.
 *
 * These are wellness measures for tracking change over time. None of them diagnoses.
 */
object Mobility {

    /** Gravity in m/s². */
    const val G = 9.81

    // --- Timed Up and Go --------------------------------------------------------------

    /**
     * Times one Timed Up and Go from "Go" (t = 0) to sitting still again. Movement means the
     * acceleration's size differs from gravity by more than [moveThreshold]; the test ends
     * once the phone has been still for [stillSeconds] after at least [minMoveSeconds] of movement.
     */
    class TugTimer(private val moveThreshold: Double = 1.2, private val stillSeconds: Double = 1.5,
                   private val minMoveSeconds: Double = 3.0) {
        var started = -1.0; private set
        var lastMove = -1.0; private set
        var finishedAt = -1.0; private set
        val done: Boolean get() = finishedAt >= 0
        /** Seconds from Go to the end of the last movement (when it's done). */
        val seconds: Double get() = if (done) lastMove else -1.0
        private var smooth = G

        /** [t] seconds since Go. Returns true once the test is done. */
        fun feed(t: Double, x: Double, y: Double, z: Double): Boolean {
            if (done) return true
            val mag = sqrt(x * x + y * y + z * z)
            smooth += 0.3 * (mag - smooth)
            if (abs(smooth - G) > moveThreshold) {
                if (started < 0) started = t
                lastMove = t
            }
            if (started >= 0 && lastMove - started >= minMoveSeconds && t - lastMove >= stillSeconds) finishedAt = t
            return done
        }

        companion object {
            /** CDC STEADI: 12 seconds or more means a higher risk of falling. */
            const val FALL_RISK_SECONDS = 12.0

            fun note(seconds: Double, hindi: Boolean): String = if (seconds >= FALL_RISK_SECONDS) Lang.t(hindi,
                "This took 12 seconds or more. The US CDC's STEADI falls programme uses that as a sign of a higher chance of falling. " +
                    "It's worth asking a doctor or physiotherapist for a falls and balance check; exercises for strength and balance help.",
                "इसमें 12 सेकंड या ज़्यादा लगे। अमेरिका के CDC का STEADI कार्यक्रम इसे गिरने के ज़्यादा ख़तरे का संकेत मानता है। " +
                    "डॉक्टर या फ़िज़ियोथेरेपिस्ट से गिरने और संतुलन की जाँच करवाना ठीक रहेगा; ताक़त और संतुलन के व्यायाम मदद करते हैं।")
            else Lang.t(hindi,
                "Under 12 seconds: the CDC's STEADI programme doesn't count that as a sign of higher fall risk. Repeat it every few weeks to see any change.",
                "12 सेकंड से कम: CDC का STEADI कार्यक्रम इसे गिरने के ज़्यादा ख़तरे का संकेत नहीं मानता। बदलाव देखने के लिए हर कुछ हफ़्ते में दोहराएँ।")
        }
    }

    // --- standing balance ----------------------------------------------------------------

    data class SwayResult(
        /** Sway in thousandths of g (lower is steadier); null when the phone moved too much. */
        val swayMilliG: Double?,
        /** True when a step or big movement was seen. */
        val stepped: Boolean,
        val wave: DoubleArray,
    )

    /**
     * Sway from accelerometer readings while standing still with the phone held flat to the
     * chest. Gravity is removed with a slow average; what's left in all three axes, smoothed
     * below 3 Hz (body sway is slow; hand shake and noise are faster), is the sway.
     */
    fun sway(t: DoubleArray, x: DoubleArray, y: DoubleArray, z: DoubleArray): SwayResult {
        val fs = 50.0
        if (t.size < 100 || t.last() - t.first() < 5) return SwayResult(null, false, DoubleArray(0))
        val xs = Signal.resample(t, x, fs); val ys = Signal.resample(t, y, fs); val zs = Signal.resample(t, z, fs)
        val lp = Signal.lowpass(3.0, fs)
        fun detrend(v: DoubleArray): DoubleArray {
            val f = Signal.filtfilt(v, lp, 50)
            val m = Signal.mean(f)
            return DoubleArray(f.size) { f[it] - m }
        }
        val dx = detrend(xs); val dy = detrend(ys); val dz = detrend(zs)
        val mag = DoubleArray(dx.size) { sqrt(dx[it] * dx[it] + dy[it] * dy[it] + dz[it] * dz[it]) }
        // A step or a large movement shows as a burst far above the sway.
        val stepped = mag.any { it > 2.0 }
        val rms = sqrt(mag.sumOf { it * it } / mag.size)
        val milliG = rms / G * 1000
        return SwayResult(if (stepped) null else Math.round(milliG * 10) / 10.0, stepped, mag)
    }

    // --- hand steadiness -----------------------------------------------------------------

    data class TremorResult(
        /** Shake at 3 to 12 Hz in thousandths of g; null if the phone was put down or moved a lot. */
        val shakeMilliG: Double?,
        /** The strongest shake frequency in Hz, when there is a clear one. */
        val peakHz: Double?,
        val wave: DoubleArray,
    )

    fun tremor(t: DoubleArray, x: DoubleArray, y: DoubleArray, z: DoubleArray): TremorResult {
        val fs = 50.0
        if (t.size < 150 || t.last() - t.first() < 5) return TremorResult(null, null, DoubleArray(0))
        val xs = Signal.resample(t, x, fs); val ys = Signal.resample(t, y, fs); val zs = Signal.resample(t, z, fs)
        val mag = DoubleArray(xs.size) { sqrt(xs[it] * xs[it] + ys[it] * ys[it] + zs[it] * zs[it]) }
        val band = Signal.bandpass(mag, fs, 3.0, 12.0)
        val rms = sqrt(band.sumOf { it * it } / band.size)
        // Put down on a table: almost no movement at all. Swinging the arm: big slow movement.
        val slow = Signal.std(Signal.bandpass(mag, fs, 0.2, 2.5))
        if (rms < 0.002 && slow < 0.002) return TremorResult(null, null, band)
        if (slow > 1.5) return TremorResult(null, null, band)
        val p = Signal.spectrumPeak(band, fs, 3.0, 12.0, 0.25, 1.0)
        val hz = if (p.ratio >= 0.25) Math.round(p.hz * 10) / 10.0 else null
        return TremorResult(Math.round(rms / G * 1000 * 10) / 10.0, hz, band)
    }

    // --- finger tapping --------------------------------------------------------------------

    data class TapResult(
        val taps: Int,
        /** Taps per second over the test. */
        val perSecond: Double,
        /** How even the rhythm was: spread of the gaps between taps as a share of the average gap (lower is steadier). */
        val rhythmSpread: Double?,
        /** Taps that missed both targets. */
        val misses: Int,
    )

    /** [times] are the seconds of the correct taps (alternating targets), over [seconds]. */
    fun taps(times: List<Double>, misses: Int, seconds: Double): TapResult {
        val gaps = (1 until times.size).map { times[it] - times[it - 1] }.filter { it > 0 }
        val spread = if (gaps.size >= 5) {
            val m = gaps.average()
            val sd = sqrt(gaps.sumOf { (it - m) * (it - m) } / gaps.size)
            Math.round(sd / m * 100) / 100.0
        } else null
        return TapResult(times.size, Math.round(times.size / seconds * 10) / 10.0, spread, misses)
    }

    // --- reaction time ---------------------------------------------------------------------

    /** The middle of the valid tries in ms (taps before the light changed don't count); null if fewer than 3. */
    fun reaction(ms: List<Long>): Long? {
        val ok = ms.filter { it in 100..2000 }.sorted()
        if (ok.size < 3) return null
        return ok[ok.size / 2]
    }

    /** Words for a change against the person's own earlier results. Lower is better when [lowerIsBetter]. */
    fun compare(now: Double, before: Double?, lowerIsBetter: Boolean, hindi: Boolean): String? {
        if (before == null || before <= 0) return null
        val change = (now - before) / before
        if (abs(change) < 0.1) return Lang.t(hindi, "About the same as last time.", "पिछली बार जैसा ही।")
        val better = if (lowerIsBetter) change < 0 else change > 0
        val pct = Math.round(abs(change) * 100)
        return if (better) Lang.t(hindi, "$pct% better than last time.", "पिछली बार से $pct% बेहतर।")
        else Lang.t(hindi, "$pct% worse than last time. One reading can vary; check again on another day. If it stays worse, mention it to a doctor.",
            "पिछली बार से $pct% कमज़ोर। एक रीडिंग में फ़र्क़ हो सकता है; किसी और दिन फिर जाँचें। लगातार कमज़ोर रहे तो डॉक्टर को बताएँ।")
    }
}
