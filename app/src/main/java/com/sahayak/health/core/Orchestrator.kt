package com.sahayak.health.core

/**
 * Healix's agents, working on one thing the person said:
 *
 *  - Triage (code): red-flag words go straight to the emergency card.
 *  - Knowledge (code): a health or medicine question gets notes from the checked
 *    health guide.
 *  - Writer (model): turns those notes into a short answer in the person's language,
 *    streamed as it is written.
 *  - Planner (model): anything else; it picks one tool and its arguments (JSON,
 *    held to the tool grammar). When it picks health_info, the knowledge agent and
 *    the writer take over.
 *  - Safety (code): every sentence the model writes is checked before it is shown or
 *    spoken (no doses, no medicine changes, no diagnoses), and every tool call goes
 *    through the safety gate. Phone actions run in the app (Skills), not here.
 *
 * Runs on the model thread. [Events] are called on that thread too.
 */
class Orchestrator(private val engine: LlmEngine, var useGrammar: Boolean = true) {

    enum class Agent { TRIAGE, KNOWLEDGE, PLANNER, WRITER, SAFETY }

    interface Events {
        /** An agent starts on something; [detail] says what. */
        fun agent(a: Agent, detail: String) {}
        /** An agent finished; [detail] says what came of it. */
        fun agentDone(a: Agent, detail: String) {}
        /** The answer as far as it is written and checked; shown as it streams. */
        fun reply(textSoFar: String) {}
        /** A complete, checked sentence, ready to be spoken while the rest is written. */
        fun sentence(s: String) {}
    }

    sealed class Outcome {
        data class Emergency(val match: RedFlags.Match) : Outcome()
        /** A written answer. [warnings] go under it; [removed] sentences were dropped by the safety check. */
        data class Answer(val text: String, val warnings: String?, val removed: Int, val topics: List<HealthGuide.Topic>,
                          val raw: String, val stats: GenerationStats?) : Outcome()
        data class Proposed(val decision: GateDecision, val raw: String, val stats: GenerationStats) : Outcome()
        data class NotUnderstood(val reason: String, val raw: String, val stats: GenerationStats) : Outcome()
    }

    private val plannerGrammar by lazy { GrammarBuilder.forTools() }
    private val writerGrammar by lazy {
        GrammarBuilder.forTools(listOf(ToolSpec(Tools.REPLY, "", listOf(ParamSpec("text", "", maxLength = 700)))))
    }

    fun run(userText: String, hindi: Boolean, history: List<Turn>, events: Events): Outcome {
        events.agent(Agent.TRIAGE, "Checking for warning signs")
        RedFlags.check(userText)?.let {
            events.agentDone(Agent.TRIAGE, "Warning sign: ${it.phrase}")
            return Outcome.Emergency(it)
        }
        events.agentDone(Agent.TRIAGE, "No warning signs")

        if (HealthGuide.isHealthQuestion(userText)) {
            return answerFromGuide(userText, userText, hindi, history, events)
        }

        events.agent(Agent.PLANNER, "Choosing what to do")
        val stream = Checked(userText, events)
        val result = engine.generate(
            PromptBuilder.forCommand(userText, history = history),
            maxTokens = 160,
            grammar = if (useGrammar) plannerGrammar else null,
        ) { piece ->
            stream.add(piece)
            true
        }
        val raw = result.text
        val parsed = ToolCallParser.parse(raw)
        if (parsed is ParseResult.Ok && parsed.call.tool == Tools.HEALTH_INFO) {
            events.agentDone(Agent.PLANNER, "Health question: ${parsed.call.arg("topic")}")
            return answerFromGuide(userText, parsed.call.arg("topic") + " " + userText, hindi, history, events)
        }
        if (parsed is ParseResult.Ok && parsed.call.tool == Tools.REPLY || (parsed is ParseResult.Error && StreamPeek.tool(raw) == Tools.REPLY)) {
            // A chat answer: what was streamed and checked is the answer (also when the model ran out of room).
            events.agentDone(Agent.PLANNER, "Answering")
            val text = stream.finish()
            if (text.isNotBlank()) return Outcome.Answer(text, null, stream.removed, emptyList(), raw, result.stats)
            if (stream.removed > 0) return Outcome.Answer(Lang.t(hindi,
                "I can't advise on that. Your doctor or pharmacist is the right person to ask.",
                "इस पर मैं सलाह नहीं दे सकती। अपने डॉक्टर या फ़ार्मासिस्ट से पूछें।"), null, stream.removed, emptyList(), raw, result.stats)
        }
        if (!result.stats.ok) return Outcome.NotUnderstood(result.stats.statusText(), raw, result.stats)
        return when (parsed) {
            is ParseResult.Error -> Outcome.NotUnderstood(parsed.reason, raw, result.stats)
            is ParseResult.Ok -> {
                events.agentDone(Agent.PLANNER, "Tool: ${parsed.call.tool}")
                events.agent(Agent.SAFETY, "Checking the action")
                val d = SafetyPolicy.decide(parsed.call)
                events.agentDone(Agent.SAFETY, when (d) {
                    is GateDecision.Allow -> "Allowed"
                    is GateDecision.Confirm -> "Needs your yes"
                    is GateDecision.Block -> "Blocked"
                })
                Outcome.Proposed(d, raw, result.stats)
            }
        }
    }

    /** Knowledge agent finds notes, the writer phrases them, the safety agent checks every sentence. */
    private fun answerFromGuide(userText: String, lookFor: String, hindi: Boolean, history: List<Turn>, events: Events): Outcome.Answer {
        events.agent(Agent.KNOWLEDGE, "Looking in the health guide")
        var found = HealthGuide.find(lookFor)
        if (found.isEmpty) found = HealthGuide.find("medicine $lookFor").takeIf { HealthGuide.hasMedicine(lookFor) } ?: generalFound()
        events.agentDone(Agent.KNOWLEDGE, "${found.notes.size} checked notes")
        events.agent(Agent.WRITER, "Writing the answer")
        val notes = found.notesText(hindi, max = 4)
        // Numbers in the answer must come from the notes or the question.
        val stream = Checked(userText, events, groundedIn = notes + " " + found.warningsText(hindi) + " " + userText)
        val result = engine.generate(
            PromptBuilder.forWriter(userText, notes, hindi, history = history),
            maxTokens = 220,
            grammar = if (useGrammar) writerGrammar else null,
        ) { piece -> stream.add(piece); true }
        var text = stream.finish()
        events.agentDone(Agent.WRITER, "Done")
        events.agent(Agent.SAFETY, "Checking the answer")
        if (text.isBlank() || !result.stats.ok && text.length < 20) {
            // The model couldn't write it: give the checked notes as they are.
            text = found.notes.take(3).joinToString(" ") { it.text(hindi) }
        }
        if (stream.removed > 0 && found.medicine) {
            text += " " + Lang.t(hindi,
                "Healix never tells anyone to start, stop or change a medicine or its dose; your doctor or pharmacist can help with that.",
                "हीलिक्स कभी दवा शुरू, बंद या उसकी मात्रा बदलने को नहीं कहती; इसमें आपके डॉक्टर या फ़ार्मासिस्ट मदद करेंगे।")
        }
        events.agentDone(Agent.SAFETY, if (stream.removed > 0) "Removed ${stream.removed} unsafe sentence(s)" else "Answer is safe")
        val warnings = found.warningsText(hindi).ifBlank { null }
        return Outcome.Answer(text.trim(), warnings, stream.removed, found.topics, result.text, result.stats)
    }

    private fun generalFound() = HealthGuide.Found(emptyList(), listOf(HealthGuide.Note(
        "Healix's health guide doesn't cover this yet. A doctor or pharmacist can answer it; Healix can call someone for you or set a reminder.",
        "हीलिक्स की स्वास्थ्य गाइड में अभी यह नहीं है। डॉक्टर या फ़ार्मासिस्ट इसका जवाब दे सकते हैं; हीलिक्स किसी को फ़ोन कर सकती है या रिमाइंडर लगा सकती है।",
    )), emptyList())

    /**
     * The reply as the model writes it: complete sentences are checked one by one,
     * kept or dropped, and handed on for speaking; the sentence still being written
     * is shown only while it looks safe.
     */
    private class Checked(private val userText: String, private val events: Events, private val groundedIn: String? = null) {
        private fun ok(s: String) = ReplyGuard.safe(s, userText) && (groundedIn == null || ReplyGuard.grounded(s, groundedIn))

        private val raw = StringBuilder()
        private val sentences = SentenceStream()
        private val kept = mutableListOf<String>()
        var removed = 0
            private set
        private var lastShown = ""

        fun add(piece: String) {
            raw.append(piece)
            val words = StreamPeek.replyText(raw.toString()) ?: return
            for (s in sentences.feed(words)) {
                if (ok(s)) { kept += s; events.sentence(s) } else removed++
            }
            val rest = sentences.rest(words)
            val shown = (kept + listOfNotNull(rest.takeIf { it.isNotEmpty() && ReplyGuard.partialSafe(it, userText) })).joinToString(" ")
            if (shown != lastShown) { lastShown = shown; events.reply(shown) }
        }

        fun finish(): String {
            val words = StreamPeek.replyText(raw.toString()) ?: return kept.joinToString(" ")
            sentences.finish(words)?.let { s ->
                if (ok(s)) { kept += s; events.sentence(s) } else removed++
            }
            val text = kept.joinToString(" ")
            if (text != lastShown) events.reply(text)
            return text
        }
    }
}
