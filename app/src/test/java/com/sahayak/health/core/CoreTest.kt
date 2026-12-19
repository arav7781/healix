package com.sahayak.health.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Plain JVM tests: run with ./gradlew test (no phone needed). */
class CoreTest {

    @Test fun jsonRoundTrip() {
        val text = Json.write(mapOf("tool" to "reply", "args" to mapOf("text" to "नमस्ते \"दोस्त\"\n")))
        val back = Json.parse(text) as Map<*, *>
        assertEquals("reply", back["tool"])
        assertEquals("नमस्ते \"दोस्त\"\n", (back["args"] as Map<*, *>)["text"])
    }

    @Test fun findsJsonInsideChatter() {
        val raw = "Sure! {\"tool\": \"open_app\", \"args\": {\"app\": \"a}b\"}} done"
        assertEquals("{\"tool\": \"open_app\", \"args\": {\"app\": \"a}b\"}}", Json.findFirstObject(raw))
    }

    @Test fun parsesValidReminder() {
        val r = ToolCallParser.parse("{\"tool\": \"set_medicine_reminder\", \"args\": {\"medicine\": \"Metformin\", \"time\": \"8:00\"}}")
        val call = (r as ParseResult.Ok).call
        assertEquals("08:00", call.arg("time"))
        assertEquals("Metformin", call.arg("medicine"))
    }

    @Test fun stripsThinkingBlock() {
        val r = ToolCallParser.parse("<think>\nuser wants app\n</think>\n{\"tool\":\"lab_test\",\"args\":{\"test\":\"heart_rate\"}}")
        assertTrue(r is ParseResult.Ok)
    }

    @Test fun rejectsBadCalls() {
        assertTrue(ToolCallParser.parse("I will call him") is ParseResult.Error)
        assertTrue(ToolCallParser.parse("{\"tool\":\"send_money\",\"args\":{}}") is ParseResult.Error)
        assertTrue(ToolCallParser.parse("{\"tool\":\"call_contact\",\"args\":{\"name\":\"Ramesh\"}}") is ParseResult.Error)
        assertTrue(ToolCallParser.parse("{\"tool\":\"open_app\",\"args\":{\"app\":\"YouTube\"}}") is ParseResult.Error)
        assertTrue(ToolCallParser.parse("{\"tool\":\"set_medicine_reminder\",\"args\":{\"medicine\":\"x\",\"time\":\"25:00\"}}") is ParseResult.Error)
    }

    @Test fun grammarMentionsEveryTool() {
        val g = GrammarBuilder.forTools()
        Tools.all.forEach { assertTrue(g.contains(it.name)) }
        assertTrue(g.startsWith("root ::= "))
    }

    @Test fun gateConfirmsRemindersAndBlocksTheRest() {
        assertTrue(SafetyPolicy.decide(ToolCall(Tools.SET_MEDICINE_REMINDER, mapOf("medicine" to "x", "time" to "08:00"))) is GateDecision.Confirm)
        assertTrue(SafetyPolicy.decide(ToolCall(Tools.SYMPTOM_CHECK, mapOf("complaint" to "fever"))) is GateDecision.Allow)
        assertTrue(SafetyPolicy.decide(ToolCall("call_contact", mapOf("name" to "Ramesh"))) is GateDecision.Block)
        assertTrue(SafetyPolicy.decide(ToolCall("open_app", mapOf("app" to "PhonePe"))) is GateDecision.Block)
        assertTrue(SafetyPolicy.decide(ToolCall("delete_contact", mapOf())) is GateDecision.Block)
    }

    @Test fun redFlagsSkipTheModel() {
        assertNotNull(RedFlags.check("I have chest pain since morning"))
        assertNotNull(RedFlags.check("मुझे सीने में दर्द हो रहा है"))
        assertTrue(RedFlags.check("I want to die")!!.mentalHealth)
        assertNull(RedFlags.check("Remind me about my benefits form"))
        assertNull(RedFlags.check("open whatsapp"))
    }

    @Test fun fuzzyMatching() {
        val apps = listOf("WhatsApp", "YouTube", "Camera", "Calculator", "Clock")
        assertEquals("YouTube", TextMatch.best("यूट्यूब", apps, { it }))
        assertEquals("WhatsApp", TextMatch.best("whats app", apps, { it }))
        assertEquals("Camera", TextMatch.best("camra", apps, { it }))
        assertNull(TextMatch.best("PhonePe", apps, { it }))
        val contacts = listOf("Ramesh Kumar", "Sharma Clinic", "Beti Priya")
        assertEquals("Sharma Clinic", TextMatch.best("Doctor Sharma", contacts, { it }))
        assertEquals("Beti Priya", TextMatch.best("beti", contacts, { it }))
    }

    @Test fun evaluationScoresAnswers() {
        val case = ToolTests.cases[0]
        assertTrue(ToolTests.evaluate(case, "{\"tool\":\"set_medicine_reminder\",\"args\":{\"medicine\":\"metformin\",\"time\":\"08:00\"}}").passed)
        assertFalse(ToolTests.evaluate(case, "{\"tool\":\"set_medicine_reminder\",\"args\":{\"medicine\":\"metformin\",\"time\":\"20:00\"}}").passed)
        assertFalse(ToolTests.evaluate(case, "{\"tool\":\"health_info\",\"args\":{\"topic\":\"metformin\"}}").passed)
        assertEquals(14, ToolTests.cases.size)
    }

    @Test fun promptSplitsAtATurnBoundary() {
        val p = PromptBuilder.forCommand("Open WhatsApp")
        assertTrue(p.prefix.endsWith("<|im_end|>\n"))
        assertTrue(p.suffix.startsWith("<|im_start|>user\n"))
        assertTrue(p.suffix.endsWith(PromptBuilder.NO_THINK))
    }

    @Test fun chatFormatFollowsTheModelFileName() {
        assertEquals(ChatFormat.QWEN, ChatFormat.forModelFile("Qwen3.5-2B-Q4_K_M.gguf"))
        assertEquals(ChatFormat.GEMMA, ChatFormat.forModelFile("sahayak-gemma-3-1b-hindi.gguf"))
        assertEquals(ChatFormat.CHATML, ChatFormat.forModelFile("my-finetune-chatml.Q4_K_M.gguf"))
    }

    @Test fun swappedFormatKeepsTheSameInstructions() {
        val g = PromptBuilder.forCommand("Open WhatsApp", ChatFormat.GEMMA)
        assertTrue(g.prefix.startsWith("<start_of_turn>user\n"))
        assertTrue(g.prefix.contains("set_medicine_reminder"))
        assertTrue(g.suffix.endsWith("<start_of_turn>model\n"))
        val c = PromptBuilder.forCommand("Open WhatsApp", ChatFormat.CHATML)
        assertTrue(c.suffix.endsWith("<|im_start|>assistant\n"))
        assertFalse(c.suffix.contains("<think>"))
    }

    // --- v0.2: times worked out in code -------------------------------------

    private fun at(h: Int, m: Int) = h * 60 + m

    @Test fun clockTimeWithoutAmPmMeansTheNextOne() {
        // Arav's test: "at 8:58" said at 8:57 PM must be 20:58, not 21:58 or 08:58.
        val r = TimeResolver.resolve("Remind me to take metformin at 8:58", "21:58", at(20, 57))!!
        assertEquals("20:58", r.hhmm)
        assertEquals(1, r.minutesFromNow)
        assertEquals(Repeat.UNKNOWN, r.repeat)
        assertEquals("08:30", TimeResolver.resolve("medicine at 8:30", null, at(23, 0))!!.hhmm)
    }

    @Test fun partOfDayWordsDecideAmPm() {
        assertEquals("08:00", TimeResolver.resolve("Remind me to take my Metformin at 8 in the morning", "20:00", at(21, 0))!!.hhmm)
        assertEquals("21:00", TimeResolver.resolve("मुझे रात 9 बजे बीपी की दवाई याद दिलाना", "09:00", at(8, 0))!!.hhmm)
        assertEquals("07:30", TimeResolver.resolve("Sugar ki goli subah 7:30 baje yaad dilana", null, at(22, 0))!!.hhmm)
        assertEquals("14:00", TimeResolver.resolve("vitamin D tablet at 2 pm", null, at(9, 0))!!.hhmm)
        assertEquals("18:00", TimeResolver.resolve("shaam 6 baje dawai", null, at(9, 0))!!.hhmm)
        assertEquals("21:00", TimeResolver.resolve("रात ९ बजे दवा", null, at(9, 0))!!.hhmm)
        assertEquals("22:15", TimeResolver.resolve("at 22:15", null, at(9, 0))!!.hhmm)
    }

    @Test fun dosesAreNotTimes() {
        assertEquals("21:00", TimeResolver.resolve("take 500 mg metformin at 9 pm", null, at(8, 0))!!.hhmm)
    }

    @Test fun relativeTimesRingOnce() {
        val r = TimeResolver.resolve("remind me in 10 minutes to take my pill", null, at(23, 55))!!
        assertEquals("00:05", r.hhmm)
        assertEquals(Repeat.ONCE, r.repeat)
        assertEquals("10:30", TimeResolver.resolve("आधे घंटे नहीं, 30 मिनट बाद याद दिलाना", null, at(10, 0))!!.hhmm)
    }

    @Test fun repeatWords() {
        assertEquals(Repeat.DAILY, TimeResolver.repeatOf("every day at 8"))
        assertEquals(Repeat.DAILY, TimeResolver.repeatOf("roz subah 8 baje"))
        assertEquals(Repeat.DAILY, TimeResolver.repeatOf("रोज़ रात 9 बजे"))
        assertEquals(Repeat.ONCE, TimeResolver.repeatOf("aaj shaam 6 baje"))
        assertEquals(Repeat.UNKNOWN, TimeResolver.repeatOf("at 8:58"))
    }

    @Test fun modelTimeIsTheFallback() {
        assertEquals("08:00", TimeResolver.resolve("remind me to take aspirin", "08:00", at(9, 0))!!.hhmm)
        assertNull(TimeResolver.resolve("remind me to take aspirin", null, at(9, 0)))
    }

    @Test fun spokenTimes() {
        val r = ReminderTime(20, 58, Repeat.ONCE, 1)
        assertEquals("8:58 PM", TimeResolver.spoken(r, hindi = false))
        assertEquals("रात 8:58 बजे", TimeResolver.spoken(r, hindi = true))
    }

    // --- v0.2: contacts ---------------------------------------------------------

    private val phoneBook = listOf("Mom ❤️", "Aadi", "Mama ji", "Rahul Verma", "Dr. Sharma", "Sharma Electricals",
        "Papa", "Riya Didi", "Aditi")

    private fun names(q: String) = ContactMatcher.find(q, phoneBook) { it }.map { it.item }

    @Test fun relationWordsFindFamily() {
        assertEquals(listOf("Mom ❤️"), names("मम्मी"))
        assertEquals(listOf("Mom ❤️"), names("my mom"))
        assertEquals(listOf("Mom ❤️"), names("mummy"))
        assertEquals(listOf("Mom ❤️"), names("maa"))
        assertEquals(listOf("Papa"), names("पापा"))
        assertEquals(listOf("Riya Didi"), names("didi"))
        assertEquals(listOf("Dr. Sharma"), names("Doctor Sharma"))
    }

    @Test fun namesInAnyScript() {
        assertEquals("Aadi", names("Aadi").first())
        assertEquals("Aadi", names("आदि").first())
        assertEquals("Rahul Verma", names("राहुल").first())
        assertTrue(names("Kavita").isEmpty())
    }

    @Test fun severalMatchesAllComeBack() {
        val both = ContactMatcher.find("Sharma", phoneBook) { it }.map { it.item }
        assertTrue(both.containsAll(listOf("Dr. Sharma", "Sharma Electricals")))
    }

    @Test fun transliteration() {
        assertEquals("aadi", Translit.toLatin("आदि"))
        assertEquals("sharmaa", Translit.toLatin("शर्मा"))
        assertEquals("raahul", Translit.toLatin("राहुल"))
    }

    // --- v0.2: language and streaming ---------------------------------------

    @Test fun languageFollowsTheUser() {
        assertTrue(Lang.isHindi("YouTube kholo"))
        assertTrue(Lang.isHindi("मम्मी को फ़ोन करो"))
        assertTrue(Lang.isHindi("Sugar ki goli subah 7:30 baje yaad dilana"))
        assertFalse(Lang.isHindi("Call my mom"))
        assertFalse(Lang.isHindi("Call aadi"))
    }

    @Test fun replyWordsStreamBeforeTheJsonEnds() {
        assertEquals("Namaste, ma", StreamPeek.replyText("{\"tool\": \"reply\", \"args\": {\"text\": \"Namaste, ma"))
        assertEquals("a\"b", StreamPeek.replyText("{\"tool\":\"reply\",\"args\":{\"text\":\"a\\\"b\"}}"))
        assertNull(StreamPeek.replyText("{\"tool\": \"open_app\", \"args\": {\"app\": \"x"))
        assertEquals("open_app", StreamPeek.tool("{\"tool\": \"open_app\", \"ar"))
    }

    @Test fun emergencyToolTakesNoArguments() {
        val r = ToolCallParser.parse("{\"tool\": \"emergency_help\", \"args\": {}}")
        assertTrue(r is ParseResult.Ok)
        assertTrue(SafetyPolicy.decide((r as ParseResult.Ok).call) is GateDecision.Allow)
        assertTrue(GrammarBuilder.forTools().contains("emergency_help"))
    }

    @Test fun instantAnswers() {
        assertEquals(InstantAnswers.Kind.TIME, InstantAnswers.match("kitne baje hain?"))
        assertEquals(InstantAnswers.Kind.DATE, InstantAnswers.match("आज क्या तारीख है"))
        assertNull(InstantAnswers.match("call mom"))
    }

    @Test fun spokenAnswersToCards() {
        val repeat = listOf(listOf("every day", "roz", "रोज़"), listOf("ek baar", "once", "एक बार"))
        assertEquals(SpokenAnswer.Result.Pick(0), SpokenAnswer.match("haan roz", repeat))
        assertEquals(SpokenAnswer.Result.Pick(1), SpokenAnswer.match("sirf ek baar", repeat))
        assertEquals(SpokenAnswer.Result.Yes, SpokenAnswer.match("हाँ", listOf(emptyList())))
        assertEquals(SpokenAnswer.Result.No, SpokenAnswer.match("nahi rehne do", repeat))
        assertEquals(SpokenAnswer.Result.Pick(1), SpokenAnswer.match("Sharma Electricals", listOf(listOf("Dr. Sharma Clinic"), listOf("Sharma Electricals"))))
        assertEquals(SpokenAnswer.Result.Unknown, SpokenAnswer.match("what is the weather", repeat))
    }
}
