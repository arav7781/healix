package com.sahayak.health.core

import org.junit.Assert.*
import org.junit.Test
import java.util.Random
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.sin

/** Synthetic sensor recordings with known answers, at the phone's real frame rates. */
class VitalsTest {
    private val rnd = Random(7)

    /** Camera frames at about 30 fps with jitter, like a real phone. */
    private fun times(seconds: Double, fps: Double): DoubleArray {
        val out = ArrayList<Double>()
        var t = 0.0
        while (t < seconds) { out += t; t += 1 / fps * (0.9 + 0.2 * rnd.nextDouble()) }
        return out.toDoubleArray()
    }

    /** A pulse wave: sharp rise, slower fall, with beat-to-beat variation and slow drift. */
    private fun fingertip(bpm: Double, seconds: Double, noise: Double, hrvMs: Double = 40.0): Pair<DoubleArray, DoubleArray> {
        val t = times(seconds, 30.0)
        val beatsAt = ArrayList<Double>()
        var b = 0.0
        while (b < seconds + 2) { beatsAt += b; b += 60 / bpm + rnd.nextGaussian() * hrvMs / 1000 }
        val red = DoubleArray(t.size) { i ->
            var s = 0.0
            for (bt in beatsAt) {
                val d = t[i] - bt
                if (d >= 0 && d < 1.2) s += (d / 0.12) * exp(1 - d / 0.12)   // blood arriving
            }
            200 - 3 * s + 2 * sin(2 * PI * 0.05 * t[i]) + noise * rnd.nextGaussian()
        }
        return t to red
    }

    @Test fun fingertipPulseIsFoundAcrossTheRange() {
        for (bpm in listOf(48.0, 62.0, 75.0, 96.0, 130.0)) {
            val (t, red) = fingertip(bpm, 30.0, 0.3)
            val r = PulseAnalyzer.fingertip(t, red)
            println("finger $bpm -> ${r.bpm} q=${r.quality} spec=${r.spectralBpm} beats=${r.beatBpm} rmssd=${r.rmssdMs}")
            assertNotNull(r.bpm)
            assertEquals(bpm, r.bpm!!, 3.0)
            assertNotEquals(Quality.POOR, r.quality)
        }
    }

    @Test fun heartRateVariationIsRoughlyRight() {
        val (t, red) = fingertip(70.0, 60.0, 0.2, hrvMs = 35.0)
        val r = PulseAnalyzer.fingertip(t, red)
        assertEquals(Quality.GOOD, r.quality)
        // Random beat timing with SD 35 ms gives successive differences of about 35 * sqrt(2) = 50 ms.
        assertNotNull(r.rmssdMs)
        assertTrue("rmssd ${r.rmssdMs}", r.rmssdMs!! in 30.0..75.0)
    }

    @Test fun noiseAloneGivesNoNumber() {
        val t = times(30.0, 30.0)
        val red = DoubleArray(t.size) { 200 + 3 * rnd.nextGaussian() }
        val r = PulseAnalyzer.fingertip(t, red)
        assertNull("noise gave ${r.bpm}", r.bpm)
        assertEquals(Quality.POOR, r.quality)
    }

    @Test fun tooShortGivesNoNumber() {
        val (t, red) = fingertip(70.0, 4.0, 0.1)
        assertNull(PulseAnalyzer.fingertip(t, red).bpm)
    }

    @Test fun facePulseFromTinyColourChanges() {
        val t = times(30.0, 30.0)
        val bpm = 68.0
        // Skin colour changes are tiny (well under 1%) and strongest in green; lighting flicker hits all channels.
        val r = DoubleArray(t.size); val g = DoubleArray(t.size); val b = DoubleArray(t.size)
        for (i in t.indices) {
            val pulse = sin(2 * PI * bpm / 60 * t[i])
            val light = 1 + 0.01 * sin(2 * PI * 0.3 * t[i]) + 0.002 * rnd.nextGaussian()
            r[i] = 150 * light * (1 + 0.0015 * pulse) + 0.2 * rnd.nextGaussian()
            g[i] = 110 * light * (1 + 0.004 * pulse) + 0.2 * rnd.nextGaussian()
            b[i] = 90 * light * (1 + 0.001 * pulse) + 0.2 * rnd.nextGaussian()
        }
        val res = PulseAnalyzer.face(t, r, g, b)
        println("face -> ${res.bpm} q=${res.quality}")
        assertNotNull(res.bpm)
        assertEquals(bpm, res.bpm!!, 3.0)
    }

    @Test fun fingerCoverCheck() {
        assertTrue(PulseAnalyzer.fingerCovers(210.0, 40.0, 30.0))
        assertFalse(PulseAnalyzer.fingerCovers(120.0, 110.0, 100.0))   // room, no finger
        assertFalse(PulseAnalyzer.fingerCovers(30.0, 10.0, 10.0))      // dark
    }

    private fun chestRecording(perMin: Double, seconds: Double, shake: Double): List<DoubleArray> {
        val t = times(seconds, 50.0)
        val f = perMin / 60
        val ax = DoubleArray(t.size) { 0.3 + 0.02 * rnd.nextGaussian() + shake * rnd.nextGaussian() }
        val ay = DoubleArray(t.size) { 0.6 + 0.04 * sin(2 * PI * f * t[it]) + 0.02 * rnd.nextGaussian() + shake * rnd.nextGaussian() }
        val az = DoubleArray(t.size) { 9.7 + 0.06 * sin(2 * PI * f * t[it] + 0.3) + 0.02 * rnd.nextGaussian() + shake * rnd.nextGaussian() }
        return listOf(t, ax, ay, az)
    }

    @Test fun breathingRateFromChest() {
        for (rate in listOf(8.0, 14.0, 18.0, 26.0)) {
            val (t, ax, ay, az) = chestRecording(rate, 60.0, 0.0)
            val r = BreathAnalyzer.analyze(t, ax, ay, az)
            println("breath $rate -> ${r.perMinute} q=${r.quality}")
            assertNotNull(r.perMinute)
            assertEquals(rate, r.perMinute!!, 1.5)
        }
    }

    @Test fun shakingPhoneGivesNoBreathingNumber() {
        val (t, ax, ay, az) = chestRecording(15.0, 60.0, 0.8)
        val r = BreathAnalyzer.analyze(t, ax, ay, az)
        assertTrue(r.tooMuchMovement)
        assertNull(r.perMinute)
    }

    @Test fun sitToStandCountsFiveStands() {
        val c = StandCounter(5)
        var t = 0.0
        val dt = 0.02
        fun hold(sec: Double, tiltDeg: Double) {
            val end = t + sec
            while (t < end) {
                val a = Math.toRadians(tiltDeg)
                c.feed(t, 0.0, 9.81 * kotlin.math.cos(a) + 0.3 * rnd.nextGaussian(), 9.81 * sin(a) + 0.3 * rnd.nextGaussian())
                t += dt
            }
        }
        hold(1.5, 0.0)          // sitting upright, phone on chest
        var standsSeen = 0
        repeat(9) {             // stand, sit, stand, ... stand: nine forward leans
            hold(0.6, 38.0)
            hold(0.7, 2.0)
            standsSeen = c.standsDone
        }
        assertEquals(9, c.moves)
        assertEquals(5, standsSeen)
        assertTrue(c.done)
    }

    @Test fun smallWobblesAreNotStands() {
        val c = StandCounter(5)
        var t = 0.0
        while (t < 10) {
            val a = Math.toRadians(8 * sin(2 * PI * 0.5 * t))
            c.feed(t, 0.0, 9.81 * kotlin.math.cos(a), 9.81 * sin(a)); t += 0.02
        }
        assertEquals(0, c.moves)
    }

    @Test fun visionTestFindsTheSmallestLine() {
        // Someone who sees down to logMAR 0.3 (6/12) and guesses below it.
        val v = VisionTest(Random(3), startLogMar = 0.6)
        var guard = 0
        while (!v.finished && guard++ < 200) {
            val canSee = v.level >= 0.3 - 1e-9
            v.answer(if (canSee) v.current else VisionTest.Dir.values()[rnd.nextInt(4)])
        }
        assertTrue(v.finished)
        val best = v.best!!
        assertTrue("best $best", best in 0.2..0.31)   // a lucky guess can pass one extra line
        assertEquals("6/12", VisionTest.snellen(0.3))
        assertEquals("6/6", VisionTest.snellen(0.0))
    }

    @Test fun visionTestGoesUpWhenTheFirstLineIsTooSmall() {
        val v = VisionTest(Random(5), startLogMar = 0.6)
        var guard = 0
        while (!v.finished && guard++ < 200) v.answer(if (v.level >= 0.8 - 1e-9) v.current else null)
        assertEquals(0.8, v.best!!, 1e-9)
    }

    @Test fun letterSizeAt40cm() {
        // 5 arc-minutes at 400 mm is about 0.58 mm; logMAR 1.0 is ten times that.
        assertEquals(0.582, VisionTest.letterMm(0.0, 400.0), 0.01)
        assertEquals(5.82, VisionTest.letterMm(1.0, 400.0), 0.05)
    }

    @Test fun healthCheckRequestsAreRecognised() {
        assertEquals(LabIntent.Kind.FINGER_PULSE, LabIntent.match("check my heart rate"))
        assertEquals(LabIntent.Kind.FINGER_PULSE, LabIntent.match("meri dhadkan kitni hai"))
        assertEquals(LabIntent.Kind.FINGER_PULSE, LabIntent.match("मेरी नब्ज़ जाँचो"))
        assertEquals(LabIntent.Kind.FACE_PULSE, LabIntent.match("measure pulse from my face"))
        assertEquals(LabIntent.Kind.BREATHING, LabIntent.match("saans gin ke batao"))
        assertEquals(LabIntent.Kind.SIT_TO_STAND, LabIntent.match("leg strength test"))
        assertEquals(LabIntent.Kind.NEAR_VISION, LabIntent.match("aankh ka test karo"))
        assertEquals(LabIntent.Kind.MENU, LabIntent.match("open health checks"))
        assertNull(LabIntent.match("Remind me to take aspirin at 10 pm"))
        assertNull(LabIntent.match("call mummy"))
    }

    @Test fun restingNotes() {
        assertNull(PulseAnalyzer.restingNote(72.0, false))
        assertNotNull(PulseAnalyzer.restingNote(112.0, false))
        assertTrue(abs(StandCounter.reference[1].second - 9.3) < 1e-9)
    }
}
