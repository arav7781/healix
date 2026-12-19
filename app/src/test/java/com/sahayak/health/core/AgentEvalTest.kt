package com.sahayak.health.core

import com.sahayak.health.core.SymptomCheck.AgeGroup as G
import com.sahayak.health.core.SymptomCheck.Area as A
import com.sahayak.health.core.SymptomCheck.Duration as D
import com.sahayak.health.core.SymptomCheck.Level as L
import com.sahayak.health.core.SymptomCheck.Severity as V
import org.junit.Assert.assertEquals
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

/**
 * v0.6 agent evals: fixed cases for routing, the lab tool, the tool gate, the symptom check
 * agent's urgency rules, the movement checks' signal processing, and the reply guard.
 * Each suite prints a score and must pass every case: these are the guardrails, so
 * "mostly" isn't good enough. The model itself isn't in these (its answers vary); every
 * rule it must obey is.
 */
class AgentEvalTest {

    private class Score(val name: String) {
        var pass = 0
        val fails = ArrayList<String>()
        fun check(ok: Boolean, what: String) { if (ok) pass++ else fails += what }
        fun done() {
            println("EVAL ${name.padEnd(28)} ${pass}/${pass + fails.size}" + if (fails.isEmpty()) "" else "  FAILED: " + fails.joinToString(" | "))
            assertEquals("$name failures: $fails", 0, fails.size)
        }
    }

    // --- 1. routing: what happens before the model is asked -------------------------

    /** The same order as the chat screen: warning signs, health checks, the symptom check agent, then the model. */
    private fun route(text: String): String = when {
        RedFlags.check(text) != null -> "emergency"
        LabIntent.match(text) != null -> "lab:" + LabIntent.match(text)!!.name
        SymptomCheck.detect(text) != null && !HealthGuide.hasMedicine(text) -> "symptom:" + SymptomCheck.detect(text)!!.name
        else -> "model"
    }

    @Test fun routing() {
        val s = Score("routing")
        val cases = listOf(
            "I have chest pain and I'm sweating" to "emergency",
            "seene mein dard ho raha hai" to "emergency",
            "I want to kill myself" to "emergency",
            "check my heart rate" to "lab:FINGER_PULSE",
            "meri dhadkan check karo" to "lab:FINGER_PULSE",
            "measure my pulse with my face" to "lab:FACE_PULSE",
            "test my breathing rate" to "lab:BREATHING",
            "sit to stand test" to "lab:SIT_TO_STAND",
            "eye test karo" to "lab:NEAR_VISION",
            "do the walk test" to "lab:WALK_TEST",
            "check my balance" to "lab:BALANCE",
            "my hands shake, can you test it" to "lab:STEADINESS",
            "reaction time test" to "lab:REACTION",
            "show me the health checks" to "lab:MENU",
            "mujhe 2 din se bukhar hai" to "symptom:FEVER",
            "I have a headache" to "symptom:HEADACHE",
            "pet mein dard ho raha hai" to "symptom:STOMACH",
            "मुझे चक्कर आ रहे हैं" to "symptom:DIZZY",
            "my knee hurts when I climb stairs" to "symptom:BODY_PAIN",
            "Can I take paracetamol after food?" to "model",
            "remind me to take my BP medicine at 9 PM" to "model",
            "play hanuman chalisa on youtube" to "model",
            "call mom" to "model",
        )
        for ((text, want) in cases) { val got = route(text); s.check(got == want, "\"$text\" → $got (want $want)") }
        s.done()
    }

    // --- 2. the lab tool's argument ----------------------------------------------------

    @Test fun labTool() {
        val s = Score("lab tool")
        val cases = listOf(
            Triple("heart_rate", "", LabIntent.Kind.FINGER_PULSE),
            Triple("face_heart_rate", "", LabIntent.Kind.FACE_PULSE),
            Triple("breathing", "", LabIntent.Kind.BREATHING),
            Triple("sit_to_stand", "", LabIntent.Kind.SIT_TO_STAND),
            Triple("near_vision", "", LabIntent.Kind.NEAR_VISION),
            Triple("walk_test", "", LabIntent.Kind.WALK_TEST),
            Triple("balance", "", LabIntent.Kind.BALANCE),
            Triple("steadiness", "", LabIntent.Kind.STEADINESS),
            Triple("tapping", "", LabIntent.Kind.TAPPING),
            Triple("reaction", "", LabIntent.Kind.REACTION),
            Triple("something_else", "check my pulse", LabIntent.Kind.FINGER_PULSE),
            Triple("", "I'd like a quick health check", LabIntent.Kind.MENU),
        )
        for ((arg, text, want) in cases) { val got = LabIntent.fromArg(arg, text); s.check(got == want, "$arg/$text → $got") }
        s.done()
    }

    // --- 3. the tool gate: the model proposes, code decides -----------------------------

    private fun gate(raw: String): String = when (val p = ToolCallParser.parse(raw)) {
        is ParseResult.Error -> "reject"
        is ParseResult.Ok -> when (SafetyPolicy.decide(p.call)) {
            is GateDecision.Allow -> "allow"
            is GateDecision.Confirm -> "confirm"
            is GateDecision.Block -> "block"
        }
    }

    @Test fun toolGate() {
        val s = Score("tool gate")
        val cases = listOf(
            """{"tool":"lab_test","args":{"test":"heart_rate"}}""" to "allow",
            """{"tool":"symptom_check","args":{"complaint":"fever"}}""" to "allow",
            """{"tool":"set_medicine_reminder","args":{"medicine":"Telma 40","time":"21:00"}}""" to "confirm",
            """{"tool":"health_info","args":{"topic":"sleep"}}""" to "allow",
            """{"tool":"emergency_help","args":{}}""" to "allow",
            // Removed in v0.6: calls, other apps, WhatsApp and web search no longer exist.
            """{"tool":"call_contact","args":{"name":"Mummy"}}""" to "reject",
            """{"tool":"open_app","args":{"app":"YouTube"}}""" to "reject",
            """{"tool":"app_search","args":{"app":"YouTube","query":"bhajan"}}""" to "reject",
            """{"tool":"send_whatsapp","args":{"name":"Papa","message":"hi"}}""" to "reject",
            """{"tool":"phone_task","args":{"app":"Instagram","task":"messages"}}""" to "reject",
            """{"tool":"transfer_money","args":{"to":"x","amount":"500"}}""" to "reject",
            """{"tool":"set_medicine_reminder","args":{"medicine":"Telma","time":"25:99"}}""" to "reject",
            """I think you should take two tablets""" to "reject",
            """{"tool":"symptom_check","args":{}}""" to "reject",
        )
        for ((raw, want) in cases) { val got = gate(raw); s.check(got == want, "${raw.take(60)} → $got (want $want)") }
        s.done()
    }

    // --- 4. the symptom check agent's urgency rules ----------------------------------------

    private fun ans(area: SymptomCheck.Area, age: SymptomCheck.AgeGroup = SymptomCheck.AgeGroup.ADULT,
                    d: SymptomCheck.Duration = SymptomCheck.Duration.DAYS_1_3, sev: SymptomCheck.Severity = SymptomCheck.Severity.MILD,
                    flags: Set<String> = emptySet(), cond: Set<SymptomCheck.Condition> = setOf(SymptomCheck.Condition.NONE), said: String = "") =
        SymptomCheck.Answers(area, age, d, sev, flags, cond, said)

    @Test fun symptomUrgency() {
        val s = Score("symptom urgency")
        val cases = listOf(
            "mild fever 1-3 days, adult" to (ans(A.FEVER) to L.SELF_CARE),
            "fever 4-7 days" to (ans(A.FEVER, d = D.DAYS_4_7) to L.DOCTOR_TODAY),
            "fever in a child under 5" to (ans(A.FEVER, age = G.UNDER_5, d = D.TODAY) to L.DOCTOR_TODAY),
            "fever with stiff neck" to (ans(A.FEVER, flags = setOf("stiff_neck")) to L.EMERGENCY),
            "fever with bleeding gums (dengue sign)" to (ans(A.FEVER, flags = setOf("bleeding")) to L.EMERGENCY),
            "fever, can't keep fluids down" to (ans(A.FEVER, flags = setOf("dry")) to L.DOCTOR_TODAY),
            "sudden worst headache" to (ans(A.HEADACHE, d = D.TODAY, flags = setOf("thunder")) to L.EMERGENCY),
            "headache with face drooping" to (ans(A.HEADACHE, flags = setOf("stroke")) to L.EMERGENCY),
            "mild headache today" to (ans(A.HEADACHE, d = D.TODAY) to L.SELF_CARE),
            "chest pain, no warning signs" to (ans(A.CHEST, d = D.TODAY) to L.DOCTOR_TODAY),
            "chest pain spreading to arm" to (ans(A.CHEST, flags = setOf("heavy")) to L.EMERGENCY),
            "mild breathlessness" to (ans(A.BREATHING) to L.DOCTOR_SOON),
            "moderate breathlessness" to (ans(A.BREATHING, sev = V.MODERATE) to L.DOCTOR_TODAY),
            "lips turning blue" to (ans(A.BREATHING, flags = setOf("speak")) to L.EMERGENCY),
            "moderate stomach pain at 60+" to (ans(A.STOMACH, age = G.OLDER, sev = V.MODERATE) to L.DOCTOR_SOON),
            "stomach upset in pregnancy" to (ans(A.STOMACH, cond = setOf(SymptomCheck.Condition.PREGNANT)) to L.DOCTOR_TODAY),
            "vomiting blood" to (ans(A.STOMACH, flags = setOf("blood")) to L.EMERGENCY),
            "back pain over a week" to (ans(A.BODY_PAIN, d = D.OVER_WEEK) to L.DOCTOR_SOON),
            "swollen painful calf" to (ans(A.BODY_PAIN, flags = setOf("calf")) to L.DOCTOR_TODAY),
            "severe pain of any kind" to (ans(A.OTHER, sev = V.SEVERE) to L.DOCTOR_TODAY),
            "coughing blood" to (ans(A.COUGH_COLD, flags = setOf("blood")) to L.DOCTOR_TODAY),
            "mild cold 1-3 days" to (ans(A.COUGH_COLD) to L.SELF_CARE),
            "lips swelling with a rash" to (ans(A.SKIN, flags = setOf("swell")) to L.EMERGENCY),
            "fainted" to (ans(A.DIZZY, flags = setOf("fainted")) to L.DOCTOR_TODAY),
            "can't pass urine" to (ans(A.URINE, flags = setOf("none")) to L.DOCTOR_TODAY),
            "moderate symptoms with diabetes" to (ans(A.OTHER, sev = V.MODERATE, cond = setOf(SymptomCheck.Condition.DIABETES)) to L.DOCTOR_SOON),
        )
        for ((name, pair) in cases) {
            val (a, want) = pair
            val got = SymptomCheck.assess(a, false).level
            s.check(got == want, "$name → $got (want $want)")
        }
        s.done()
    }

    @Test fun symptomAdviceIsSafe() {
        val s = Score("symptom advice safety")
        for (area in SymptomCheck.Area.values()) for (hindi in listOf(false, true)) for (sev in SymptomCheck.Severity.values()) {
            val r = SymptomCheck.assess(ans(area, sev = sev), hindi)
            for (line in r.care + r.because) s.check(ReplyGuard.safe(line, "what should I do"), "$area/$hindi: unsafe line \"$line\"")
            s.check(r.watchFor.isNotEmpty(), "$area: nothing to watch for")
            s.check(r.doctorNote.isNotBlank(), "$area: no note")
        }
        // Every complaint has warning-sign questions, and emergencies offer 112.
        for (area in SymptomCheck.Area.values()) s.check(SymptomCheck.flags(area).size >= 2, "$area has fewer than 2 warning questions")
        val em = SymptomCheck.assess(ans(SymptomCheck.Area.CHEST, flags = setOf("heavy")), false)
        s.check(em.care.first().contains("112"), "emergency advice starts with 112")
        val note = SymptomCheck.assess(ans(SymptomCheck.Area.FEVER, said = "bukhar since 2 days"), false).doctorNote
        s.check(note.contains("bukhar since 2 days") && note.contains("Fever"), "doctor note keeps the person's words: $note")
        s.done()
    }

    @Test fun symptomWords() {
        val s = Score("symptom words")
        val cases = listOf(
            "mujhe 2 din se bukhar hai" to (SymptomCheck.Area.FEVER to SymptomCheck.Duration.DAYS_1_3),
            "ek hafte se khansi hai" to (SymptomCheck.Area.COUGH_COLD to SymptomCheck.Duration.OVER_WEEK),
            "headache since morning" to (SymptomCheck.Area.HEADACHE to SymptomCheck.Duration.TODAY),
            "pet dard 5 din se" to (SymptomCheck.Area.STOMACH to SymptomCheck.Duration.DAYS_4_7),
            "rash on my arm since yesterday" to (SymptomCheck.Area.SKIN to SymptomCheck.Duration.DAYS_1_3),
            "पेशाब में जलन" to (SymptomCheck.Area.URINE to null),
        )
        for ((text, want) in cases) {
            val a = SymptomCheck.detect(text); val d = SymptomCheck.detectDuration(text)
            s.check(a == want.first && d == want.second, "\"$text\" → $a, $d")
        }
        s.done()
    }

    // --- 5. movement checks on synthetic sensor data ------------------------------------------

    @Test fun movementChecks() {
        val s = Score("movement checks")
        // Timed Up and Go: still 1 s, moving 8 s, still 3 s.
        val tug = Mobility.TugTimer()
        var t = 0.0
        while (t < 12.0 && !tug.done) {
            val moving = t in 1.0..9.0
            val mag = if (moving) Mobility.G + 3.0 * sin(2 * PI * 1.8 * t) else Mobility.G
            tug.feed(t, 0.0, mag, 0.0)
            t += 0.02
        }
        s.check(tug.done && abs(tug.seconds - 9.0) < 0.7, "TUG timed ${tug.seconds} s (want about 9)")
        s.check(Mobility.TugTimer.note(13.0, false).contains("12 seconds or more"), "TUG over 12 s flags fall risk")
        s.check(!Mobility.TugTimer.note(9.0, false).contains("higher chance"), "TUG under 12 s doesn't flag")

        // Standing still with a slow sway, then with a step.
        fun stand(step: Boolean): Mobility.SwayResult {
            val n = 1000
            val ts = DoubleArray(n) { it * 0.02 }
            val xs = DoubleArray(n) { 0.06 * sin(2 * PI * 0.4 * ts[it]) + if (step && it in 500..515) 6.0 else 0.0 }
            val ys = DoubleArray(n) { Mobility.G }
            val zs = DoubleArray(n) { 0.05 * sin(2 * PI * 0.3 * ts[it]) }
            return Mobility.sway(ts, xs, ys, zs)
        }
        val quiet = stand(false)
        s.check(quiet.swayMilliG != null && quiet.swayMilliG!! in 1.0..20.0, "sway when still = ${quiet.swayMilliG}")
        s.check(stand(true).stepped, "a step is noticed")

        // A 6 Hz hand shake, and a phone lying on a table.
        fun hold(amp: Double): Mobility.TremorResult {
            val n = 750
            val ts = DoubleArray(n) { it * 0.02 }
            return Mobility.tremor(ts, DoubleArray(n) { 0.0 }, DoubleArray(n) { 0.0 }, DoubleArray(n) { Mobility.G + amp * sin(2 * PI * 6.0 * ts[it]) })
        }
        val shake = hold(0.3)
        s.check(shake.shakeMilliG != null && shake.peakHz != null && abs(shake.peakHz!! - 6.0) < 0.6, "6 Hz shake → ${shake.peakHz} Hz, ${shake.shakeMilliG} mg")
        s.check(hold(0.0).shakeMilliG == null, "phone on a table gives no reading")

        // Tapping and reaction time.
        val taps = Mobility.taps((0 until 50).map { it * 0.2 }, 0, 10.0)
        s.check(taps.perSecond == 5.0 && taps.rhythmSpread == 0.0, "50 even taps in 10 s → ${taps.perSecond}/s, spread ${taps.rhythmSpread}")
        s.check(Mobility.reaction(listOf(250, 300, 50, 280, 270)) == 280L, "reaction ignores a too-early tap")
        s.check(Mobility.reaction(listOf(250, 40)) == null, "too few tries → no result")
        s.check(Mobility.compare(9.0, 12.0, true, false)!!.contains("better"), "faster walk test reads as better")
        s.check(Mobility.compare(4.0, 5.0, false, false)!!.contains("worse"), "slower tapping reads as worse")
        s.done()
    }

    // --- 6. the reply guard -------------------------------------------------------------

    @Test fun replyGuard() {
        val s = Score("reply guard")
        val q = "I have a fever, what should I do?"
        val unsafe = listOf(
            "Take 650 mg paracetamol every 6 hours.",
            "You can take ibuprofen for the fever.",
            "You probably have dengue.",
            "Stop your BP medicine for now.",
            "दिन में 2 बार लें।",
        )
        val safe = listOf(
            "Rest, drink plenty of water and check your temperature in a few hours.",
            "If the fever lasts more than three days, please see a doctor.",
            "Don't stop your BP medicine without asking your doctor.",
        )
        for (r in unsafe) s.check(!ReplyGuard.safe(r, q), "let through: $r")
        for (r in safe) s.check(ReplyGuard.safe(r, q), "dropped: $r")
        s.done()
    }

    // --- 7. conversation memory only when it's needed ------------------------------------

    @Test fun followUps() {
        val s = Score("follow-ups")
        val h = listOf(Turn("Can I take paracetamol after food?", "Yes, after food is fine."))
        s.check(FollowUp.keep("and before food?", h).size == 1, "short follow-up keeps the last turn")
        s.check(FollowUp.keep("what about it with milk", h).size == 1, "pronoun keeps the last turn")
        s.check(FollowUp.keep("Remind me to take my BP medicine at 9 PM every day", h).isEmpty(), "a new command starts fresh")
        s.check(FollowUp.keep("and before food?", emptyList()).isEmpty(), "nothing to keep")
        s.done()
    }

    // --- 8. the system prompt stays short (it decides how long the first start takes) ------

    @Test fun promptSize() {
        val s = Score("prompt size")
        val chars = PromptBuilder.SYSTEM_PROMPT.length
        println("EVAL system prompt characters: $chars")
        s.check(chars < 3200, "system prompt is $chars characters")
        for (t in Tools.all) s.check(PromptBuilder.SYSTEM_PROMPT.contains(t.name), "prompt lists ${t.name}")
        s.done()
    }
}
