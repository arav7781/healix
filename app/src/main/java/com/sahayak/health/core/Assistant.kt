package com.sahayak.health.core

/** The result of handling one thing the user said, before anything runs on the phone. */
sealed class AssistantStep {
    /** A red-flag symptom: show the emergency screen; the model was not used. */
    data class Emergency(val match: RedFlags.Match) : AssistantStep()

    /** The model's answer could not be turned into a valid tool call. */
    data class NotUnderstood(val reason: String, val raw: String, val stats: GenerationStats) : AssistantStep()

    /** A checked tool call and the safety gate's decision about it. */
    data class Proposed(val decision: GateDecision, val raw: String, val stats: GenerationStats) : AssistantStep()
}

/**
 * The Phase 1 agent loop, minus the Android parts:
 * red-flag check -> model -> parse -> safety gate.
 * Running the skill (and asking the user to confirm) happens in the app.
 */
class Assistant(private val engine: LlmEngine, var useGrammar: Boolean = true) {

    private val grammar by lazy { GrammarBuilder.forTools() }

    fun handle(userText: String, onText: (String) -> Boolean = { true }): AssistantStep {
        RedFlags.check(userText)?.let { return AssistantStep.Emergency(it) }

        val result = engine.generate(
            PromptBuilder.forCommand(userText),
            maxTokens = 128,
            grammar = if (useGrammar) grammar else null,
            onText = onText,
        )
        if (!result.stats.ok) {
            return AssistantStep.NotUnderstood(result.stats.statusText(), result.text, result.stats)
        }
        return when (val parsed = ToolCallParser.parse(result.text)) {
            is ParseResult.Error -> AssistantStep.NotUnderstood(parsed.reason, result.text, result.stats)
            is ParseResult.Ok -> AssistantStep.Proposed(SafetyPolicy.decide(parsed.call), result.text, result.stats)
        }
    }
}
