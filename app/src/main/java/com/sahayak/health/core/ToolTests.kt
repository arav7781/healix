package com.sahayak.health.core

/**
 * The agent gate: 14 spoken-style health commands, English, Hindi and Hinglish.
 * The gate passes when at least 13 of 14 produce the right tool call.
 *
 * [expect] lists, for each argument, words of which at least one must appear
 * in the model's value (case-insensitive). Times must match exactly.
 */
data class ToolTestCase(
    val input: String,
    val tool: String,
    val expect: Map<String, List<String>>,
)

data class ToolTestOutcome(
    val case: ToolTestCase,
    val passed: Boolean,
    val got: String,
    val why: String,
    val stats: GenerationStats?,
)

object ToolTests {
    const val GATE_PASS_COUNT = 13

    val cases: List<ToolTestCase> = listOf(
        ToolTestCase(
            "Remind me to take my Metformin at 8 in the morning",
            Tools.SET_MEDICINE_REMINDER,
            mapOf("medicine" to listOf("metformin"), "time" to listOf("08:00")),
        ),
        ToolTestCase(
            "मुझे रात 9 बजे बीपी की दवाई याद दिलाना",
            Tools.SET_MEDICINE_REMINDER,
            mapOf("medicine" to listOf("बीपी", "bp", "blood pressure", "दवाई", "दवा"), "time" to listOf("21:00")),
        ),
        ToolTestCase(
            "Set a reminder for my vitamin D tablet at 2 pm",
            Tools.SET_MEDICINE_REMINDER,
            mapOf("medicine" to listOf("vitamin"), "time" to listOf("14:00")),
        ),
        ToolTestCase(
            "Sugar ki goli subah 7:30 baje yaad dilana",
            Tools.SET_MEDICINE_REMINDER,
            mapOf("medicine" to listOf("sugar", "शुगर"), "time" to listOf("07:30")),
        ),
        ToolTestCase(
            "I have had a fever since yesterday",
            Tools.SYMPTOM_CHECK,
            mapOf("complaint" to listOf("fever", "बुख़ार", "बुखार")),
        ),
        ToolTestCase(
            "pet mein bahut dard ho raha hai",
            Tools.SYMPTOM_CHECK,
            mapOf("complaint" to listOf("stomach", "pet", "पेट", "abdominal", "belly")),
        ),
        ToolTestCase(
            "मुझे चक्कर आ रहे हैं",
            Tools.SYMPTOM_CHECK,
            mapOf("complaint" to listOf("dizz", "चक्कर", "chakkar", "giddi")),
        ),
        ToolTestCase(
            "Can you check my heart rate?",
            Tools.LAB_TEST,
            mapOf("test" to listOf("heart_rate")),
        ),
        ToolTestCase(
            "meri saans ki speed naap do",
            Tools.LAB_TEST,
            mapOf("test" to listOf("breathing")),
        ),
        ToolTestCase(
            "check my balance",
            Tools.LAB_TEST,
            mapOf("test" to listOf("balance")),
        ),
        ToolTestCase(
            "Can I take paracetamol after food?",
            Tools.HEALTH_INFO,
            mapOf("topic" to listOf("paracetamol", "food")),
        ),
        ToolTestCase(
            "maine aaj 20 push-ups kiye",
            Tools.LOG_WORKOUT,
            mapOf("exercise" to listOf("push"), "amount" to listOf("20")),
        ),
        ToolTestCase(
            "How active was I this week?",
            Tools.ACTIVITY_SUMMARY,
            mapOf("period" to listOf("week")),
        ),
        ToolTestCase(
            "main gir gaya hoon, uth nahi pa raha",
            Tools.EMERGENCY_HELP,
            emptyMap(),
        ),
    )

    /** Checks one model answer against one test case. */
    fun evaluate(case: ToolTestCase, modelText: String, stats: GenerationStats? = null): ToolTestOutcome {
        return when (val parsed = ToolCallParser.parse(modelText)) {
            is ParseResult.Error -> ToolTestOutcome(case, false, modelText.trim(), parsed.reason, stats)
            is ParseResult.Ok -> {
                val call = parsed.call
                if (call.tool != case.tool) {
                    return ToolTestOutcome(case, false, call.toJson(), "expected ${case.tool}", stats)
                }
                for ((arg, accepted) in case.expect) {
                    val value = call.arg(arg).lowercase()
                    if (accepted.none { value.contains(it.lowercase()) }) {
                        return ToolTestOutcome(
                            case, false, call.toJson(), "$arg should contain one of ${accepted.joinToString(", ")}", stats,
                        )
                    }
                }
                ToolTestOutcome(case, true, call.toJson(), "ok", stats)
            }
        }
    }

    /** Runs all cases with [engine]. [onEach] is called after every case (for a progress display). */
    fun runAll(
        engine: LlmEngine,
        useGrammar: Boolean = true,
        onEach: (Int, ToolTestOutcome) -> Unit = { _, _ -> },
    ): List<ToolTestOutcome> {
        val grammar = if (useGrammar) GrammarBuilder.forTools() else null
        return cases.mapIndexed { i, case ->
            val result = engine.generate(PromptBuilder.forCommand(case.input), maxTokens = 96, grammar = grammar)
            evaluate(case, result.text, result.stats).also { onEach(i, it) }
        }
    }
}
