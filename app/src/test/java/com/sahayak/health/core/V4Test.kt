package com.sahayak.health.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** v0.4: streamed speech, the knowledge agent and safety check, fitness, app tasks, the orchestrator. */
class V4Test {

    // --- sentences for streamed speech ---------------------------------------------

    @Test fun sentencesComeOutAsTheyFinish() {
        val s = SentenceStream()
        assertTrue(s.feed("Rest in a quiet room").isEmpty())
        assertEquals(listOf("Rest in a quiet room."), s.feed("Rest in a quiet room. Drink"))
        assertTrue(s.feed("Rest in a quiet room. Drink some water").isEmpty())
        assertEquals("Drink some water", s.rest("Rest in a quiet room. Drink some water"))
        assertEquals("Drink some water.", s.finish("Rest in a quiet room. Drink some water."))
    }

    @Test fun hindiDandaEndsASentenceAndDoctorDoesNot() {
        val s = SentenceStream()
        assertEquals(listOf("आराम करें और पानी पिएँ।"), s.feed("आराम करें और पानी पिएँ। डॉक्टर"))
        val e = SentenceStream()
        assertTrue(e.feed("Ask Dr. Mehta about it").isEmpty())
    }

    // --- knowledge agent and safety check ------------------------------------------

    @Test fun medicineQuestionsGoToTheGuide() {
        assertTrue(HealthGuide.isHealthQuestion("I forgot to take my BP medicine this morning, what should I do?"))
        assertTrue(HealthGuide.isHealthQuestion("kya main sugar ki goli khane ke baad le sakta hoon"))
        assertTrue(HealthGuide.isHealthQuestion("I have a headache"))
        val f = HealthGuide.find("I forgot to take my BP medicine this morning, what should I do?")
        assertTrue(f.topics.contains(HealthGuide.Topic.MISSED_DOSE))
        assertTrue(f.medicine)
        assertTrue(f.notesText(false).contains("two doses"))
    }

    @Test fun commandsWithMedicineStayCommands() {
        assertFalse(HealthGuide.isHealthQuestion("Remind me to take my BP medicine at 9 PM"))
        assertFalse(HealthGuide.isHealthQuestion("मम्मी को फ़ोन करो"))
        assertFalse(HealthGuide.isHealthQuestion("open YouTube"))
    }

    @Test fun guardDropsDosesChangesAndNewDrugs() {
        val q = "I have a headache, what can I do?"
        assertTrue(ReplyGuard.safe("Rest in a quiet, dim room and drink water.", q))
        assertFalse(ReplyGuard.safe("Take 500 mg paracetamol.", q))
        assertFalse(ReplyGuard.safe("You can take paracetamol for it.", q))
        assertFalse(ReplyGuard.safe("Take it every 6 hours.", q))
        assertFalse(ReplyGuard.safe("You can stop taking your BP medicine.", "should I stop my bp medicine"))
        assertFalse(ReplyGuard.safe("You probably have a migraine.", q))
        assertFalse(ReplyGuard.safe("दिन में 3 बार लें।", q))
        // The person's own medicine may be named back to them.
        assertTrue(ReplyGuard.safe("Ask the pharmacist before taking paracetamol with it.", "can I take paracetamol with my sugar tablet"))
    }

    @Test fun fitnessQuestionsGetExerciseNotes() {
        val f = HealthGuide.find("my legs are sore after gym, what should I do?")
        assertTrue(f.topics.contains(HealthGuide.Topic.SORE_MUSCLES))
        assertFalse(f.medicine)
    }

    // --- fitness --------------------------------------------------------------------

    @Test fun workoutsAreParsed() {
        val a = WorkoutParser.parse("I did 3 sets of 12 squats")!!
        assertEquals("squats", a.exercise); assertEquals(3, a.sets); assertEquals(12, a.reps); assertEquals(36, a.totalReps)
        val b = WorkoutParser.parse("ran 5 km in 32 minutes")!!
        assertEquals("run", b.exercise); assertEquals(5.0, b.km, 0.01); assertEquals(32.0, b.minutes, 0.01); assertEquals(0, b.reps)
        val c = WorkoutParser.parse("maine aaj 50 dand kiye")!!
        assertEquals("pushups", c.exercise); assertEquals(50, c.reps)
        val d = WorkoutParser.parse("bench press 4x8 at 60 kg")!!
        assertEquals("bench_press", d.exercise); assertEquals(4, d.sets); assertEquals(8, d.reps); assertEquals(60.0, d.kg, 0.01)
        val e = WorkoutParser.parse("30 min yoga")!!
        assertEquals("yoga", e.exercise); assertEquals(30.0, e.minutes, 0.01)
        assertEquals("pushups", WorkoutParser.parse("twenty push ups done")!!.exercise)
        assertNull(WorkoutParser.parse("I like squats"))
    }

    @Test fun questionsAboutExerciseAreNotLogs() {
        assertTrue(WorkoutParser.isLog("I did 20 pushups"))
        assertTrue(WorkoutParser.isLog("walked 3 km today"))
        assertFalse(WorkoutParser.isLog("how many pushups should I do?"))
        assertFalse(WorkoutParser.isLog("kitne squats karne chahiye"))
    }

    @Test fun activityQuestionsAndSummary() {
        assertEquals(ActivityQuestion.Period.WEEK, ActivityQuestion.match("how much did I work out this week?"))
        assertEquals(ActivityQuestion.Period.TODAY, ActivityQuestion.match("aaj kitni exercise ki"))
        assertNull(ActivityQuestion.match("I did 20 pushups"))
        val day = 86_400_000L
        val now = 100 * day + 10 * 3_600_000L
        val entries = listOf(
            WorkoutEntry("pushups", 20, 1, timeMillis = now - 3_600_000L),
            WorkoutEntry("pushups", 15, 2, timeMillis = now - 2 * 3_600_000L),
            WorkoutEntry("run", 0, 1, 30.0, 5.0, timeMillis = now - 2 * day),
        )
        val today = FitnessSummary.summarize(entries, ActivityQuestion.Period.TODAY, now, 0, 4200, false)
        assertTrue(today, today.contains("push-ups: 50"))
        assertTrue(today.contains("4200"))
        assertFalse(today.contains("run"))
        val week = FitnessSummary.summarize(entries, ActivityQuestion.Period.WEEK, now, 0, null, false)
        assertTrue(week, week.contains("2 of the last 7 days"))
        assertTrue(week.contains("5 km"))
    }

    @Test fun entriesRoundTripThroughJson() {
        val e = WorkoutEntry("squats", 12, 3, 0.0, 0.0, 20.0, 12345L, "camera")
        assertEquals(e, WorkoutEntry.fromJson(e.toJson()))
    }

    /** A person-shaped block that crouches and stands 8 times in front of a still, noisy background. */
    @Test fun cameraCounterCountsSquats() {
        val w = 48; val h = 64
        val rnd = java.util.Random(7)
        val bg = IntArray(w * h) { 90 + rnd.nextInt(30) }
        val rc = RepCounter()
        var t = 0L
        // 1 s standing still out of frame, then 8 squats of 1.6 s each at 15 frames a second.
        val frames = 15 + 8 * 24 + 10
        for (f in 0 until frames) {
            val img = bg.copyOf()
            for (i in img.indices) img[i] += rnd.nextInt(9) - 4
            if (f >= 15) {
                val phase = ((f - 15) % 24) / 24.0
                val top = (14 + 16 * (0.5 - 0.5 * Math.cos(2 * Math.PI * phase))).toInt()   // head goes down and back up
                for (y in top until 60) for (x in 16 until 32) img[y * w + x] = 220
            }
            rc.feed(img, w, h, t, verticalIsX = false)
            t += 66
        }
        assertTrue("counted ${rc.reps}", rc.reps in 7..8)
    }

    @Test fun cameraCounterWorksWithTheSensorTurned() {
        val w = 64; val h = 48
        val rc = RepCounter()
        var t = 0L
        for (f in 0 until 15 + 5 * 24 + 6) {
            val img = IntArray(w * h) { 100 }
            if (f >= 15) {
                val phase = ((f - 15) % 24) / 24.0
                val top = (14 + 16 * (0.5 - 0.5 * Math.cos(2 * Math.PI * phase))).toInt()
                for (x in top until 60) for (y in 16 until 32) img[y * w + x] = 220
            }
            rc.feed(img, w, h, t, verticalIsX = true)
            t += 66
        }
        assertTrue("counted ${rc.reps}", rc.reps in 4..5)
    }

    // --- app tasks ------------------------------------------------------------------

    @Test fun appTasksAreRead() {
        val a = AppTasks.match("play lofi music on YouTube")!!
        assertEquals(AppTask.App.YOUTUBE, a.app); assertEquals("lofi music", a.query); assertTrue(a.play)
        val b = AppTasks.match("youtube par Hanuman Chalisa lagao")!!
        assertEquals(AppTask.App.YOUTUBE, b.app); assertEquals("hanuman chalisa", b.query); assertTrue(b.play)
        val c = AppTasks.match("search youtube for knee exercises for seniors")!!
        assertEquals("knee exercises seniors", c.query); assertFalse(c.play)
        val d = AppTasks.match("directions to AIIMS Delhi")!!
        assertEquals(AppTask.App.MAPS, d.app); assertEquals("aiims delhi", d.query)
        val e = AppTasks.match("search the web for monsoon dengue tips")!!
        assertEquals(AppTask.App.WEB, e.app); assertEquals("monsoon dengue tips", e.query)
        assertNull(AppTasks.match("YouTube kholo"))
        assertNull(AppTasks.match("I watched youtube"))
    }

    // --- orchestrator with a scripted model --------------------------------------------

    private class Scripted(vararg replies: String) : LlmEngine {
        val prompts = mutableListOf<Prompt>()
        private val queue = ArrayDeque(replies.toList())
        override val description = "scripted"
        override fun close() {}
        override fun generate(prompt: Prompt, maxTokens: Int, grammar: String?, usePrefixCache: Boolean,
                              onText: (String) -> Boolean): GenerationResult {
            prompts += prompt
            val text = queue.removeFirst()
            text.chunked(3).forEach { onText(it) }
            return GenerationResult(text, GenerationStats(0, 10, 1.0, 0, 20, 1.0, 1.0))
        }
    }

    private class Log : Orchestrator.Events {
        val agents = mutableListOf<Orchestrator.Agent>()
        val spoken = mutableListOf<String>()
        var shown = ""
        override fun agent(a: Orchestrator.Agent, detail: String) { agents += a }
        override fun reply(textSoFar: String) { shown = textSoFar }
        override fun sentence(s: String) { spoken += s }
    }

    @Test fun medicineQuestionIsWrittenFromTheGuideAndChecked() {
        val e = Scripted("{\"tool\": \"reply\", \"args\": {\"text\": \"Please don't take two doses together. Take 500 mg now. A pharmacist can tell you what to do for this medicine.\"}}")
        val log = Log()
        val out = Orchestrator(e).run("I missed my BP medicine dose, what now?", false, emptyList(), log) as Orchestrator.Outcome.Answer
        assertEquals(1, e.prompts.size)
        assertTrue(e.prompts[0].suffix.contains("Health guide notes"))
        assertTrue(log.agents.containsAll(listOf(Orchestrator.Agent.TRIAGE, Orchestrator.Agent.KNOWLEDGE, Orchestrator.Agent.WRITER, Orchestrator.Agent.SAFETY)))
        assertFalse(out.text.contains("500"))
        assertEquals(1, out.removed)
        assertTrue(out.text.contains("never tells anyone"))
        assertEquals(listOf("Please don't take two doses together.", "A pharmacist can tell you what to do for this medicine."), log.spoken)
        assertNotNull(out.warnings)
    }

    @Test fun plannerHealthInfoHandsOverToTheWriter() {
        val e = Scripted(
            "{\"tool\": \"health_info\", \"args\": {\"topic\": \"sleep\"}}",
            "{\"tool\": \"reply\", \"args\": {\"text\": \"Try to sleep at the same time every night. Keep the room dark and quiet.\"}}",
        )
        val out = Orchestrator(e).run("neend achhi nahi aati", true, emptyList(), Log())
        assertTrue(out is Orchestrator.Outcome.Answer)
        assertEquals(2, e.prompts.size)
        assertTrue(e.prompts[1].suffix.contains("Hindi"))
    }

    @Test fun plannerToolsGoThroughTheGate() {
        val e = Scripted("{\"tool\": \"app_search\", \"args\": {\"app\": \"YouTube\", \"query\": \"yoga for beginners\"}}")
        val out = Orchestrator(e).run("find me a beginner yoga video", false, emptyList(), Log()) as Orchestrator.Outcome.Proposed
        assertTrue(out.decision is GateDecision.Allow)
        val pay = Scripted("{\"tool\": \"app_search\", \"args\": {\"app\": \"PhonePe\", \"query\": \"send 500\"}}")
        val out2 = Orchestrator(pay).run("send money on phonepe", false, emptyList(), Log()) as Orchestrator.Outcome.Proposed
        assertTrue(out2.decision is GateDecision.Block)
    }

    @Test fun chatRepliesStreamAndCarryHistory() {
        val e = Scripted("{\"tool\": \"reply\", \"args\": {\"text\": \"I'm Healix, your health companion. I can set reminders and count your reps.\"}}")
        val log = Log()
        val out = Orchestrator(e).run("and what else can you do", false, listOf(Turn("who are you", "I'm Healix.")), log) as Orchestrator.Outcome.Answer
        assertEquals(2, log.spoken.size)
        assertTrue(e.prompts[0].suffix.contains("who are you"))
        assertTrue(out.text.startsWith("I'm Healix"))
    }

    @Test fun redFlagsSkipTheModel() {
        val e = Scripted()
        assertTrue(Orchestrator(e).run("I have chest pain", false, emptyList(), Log()) is Orchestrator.Outcome.Emergency)
        assertTrue(e.prompts.isEmpty())
    }

    @Test fun grammarCoversTheNewTools() {
        val g = GrammarBuilder.forTools()
        for (t in listOf(Tools.HEALTH_INFO, Tools.LOG_WORKOUT, Tools.LIVE_WORKOUT, Tools.APP_SEARCH, Tools.WEB_SEARCH, Tools.ACTIVITY_SUMMARY))
            assertTrue(t, g.contains(t))
        val p = ToolCallParser.parse("{\"tool\": \"log_workout\", \"args\": {\"exercise\": \"squats\", \"amount\": \"3 sets of 15\"}}")
        assertTrue(p is ParseResult.Ok)
    }
}
