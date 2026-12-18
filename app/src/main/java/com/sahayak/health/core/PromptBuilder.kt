package com.sahayak.health.core

/**
 * The prompt is split in two: a fixed [prefix] (system message with the skill
 * list) and a short [suffix] (the user's words). The native side evaluates the
 * prefix once, keeps a snapshot of the model's state, and only evaluates the
 * suffix for each new command. On a slow phone this turns a 20-second wait
 * into a few seconds.
 */
data class Prompt(val prefix: String, val suffix: String)

/**
 * How a model family wants its conversation written. Swapping in another model
 * (for example your own fine-tuned Qwen or a Gemma) only needs the right format;
 * no other code changes.
 */
data class ChatFormat(
    val name: String,
    val systemStart: String,
    val systemEnd: String,
    val userStart: String,
    val userEnd: String,
    val assistantStart: String,
) {
    companion object {
        /** Qwen3 / Qwen3.5 (ChatML), with thinking switched off so it answers straight away. */
        val QWEN = ChatFormat(
            name = "qwen-chatml",
            systemStart = "<|im_start|>system\n",
            systemEnd = "<|im_end|>\n",
            userStart = "<|im_start|>user\n",
            userEnd = "<|im_end|>\n",
            assistantStart = "<|im_start|>assistant\n<think>\n\n</think>\n\n",
        )

        /** Plain ChatML without the thinking switch (many fine-tunes and other models). */
        val CHATML = QWEN.copy(name = "chatml", assistantStart = "<|im_start|>assistant\n")

        /** Gemma 2/3 style turns (Gemma has no system role, so it goes in the first user turn). */
        val GEMMA = ChatFormat(
            name = "gemma",
            systemStart = "<start_of_turn>user\n",
            systemEnd = "\n\n",
            userStart = "",
            userEnd = "<end_of_turn>\n",
            assistantStart = "<start_of_turn>model\n",
        )

        val all = listOf(QWEN, CHATML, GEMMA)

        /** Picks a format from the model's file name; Qwen unless the name says otherwise. */
        fun forModelFile(fileName: String): ChatFormat {
            val n = fileName.lowercase()
            return when {
                "gemma" in n -> GEMMA
                "chatml" in n -> CHATML
                else -> QWEN
            }
        }
    }
}

object PromptBuilder {

    /** Kept for tests and older code: the Qwen "no thinking" marker. */
    const val NO_THINK = "<think>\n\n</think>\n\n"

    /** The format used for new prompts. Changed when a model is loaded. */
    @Volatile var format: ChatFormat = ChatFormat.QWEN

    val SYSTEM_PROMPT: String = """
You are Healix, a kind health companion on the phone of an older person in India. They speak English, Hindi or Hinglish.
Answer with exactly one JSON object: {"tool": "<name>", "args": {...}}.

Skills:
${Tools.describeForModel()}

Rules:
- Time is 24-hour HH:MM: subah/morning = AM; dopahar, shaam, raat, evening, night = PM.
- Keep names exactly as said, in the same script. A relation like mom or मम्मी is the name.
- Write reply text in the user's language: Hindi in Devanagari if they used Hindi or Hinglish.
- Never diagnose and never say to start, stop or change a medicine.

Examples:
User: remind me to take aspirin at 10 at night
{"tool": "set_medicine_reminder", "args": {"medicine": "aspirin", "time": "22:00"}}
User: मम्मी को फ़ोन करो
{"tool": "call_contact", "args": {"name": "मम्मी"}}
User: open the calculator
{"tool": "open_app", "args": {"app": "Calculator"}}
User: main gir gaya hoon, madad karo
{"tool": "emergency_help", "args": {}}
User: tum kaun ho
{"tool": "reply", "args": {"text": "मैं हीलिक्स हूँ। मैं दवाई की याद दिला सकती हूँ, परिवार को फ़ोन कर सकती हूँ और ऐप खोल सकती हूँ।"}}
""".trim()

    fun forCommand(userText: String, f: ChatFormat = format): Prompt = Prompt(
        prefix = f.systemStart + SYSTEM_PROMPT + f.systemEnd,
        suffix = f.userStart + userText.trim() + f.userEnd + f.assistantStart,
    )

    /** Fixed prompt for the speed test: plain text, no skills, no cache. */
    const val BENCHMARK_USER_TEXT =
        "Explain in five short sentences why drinking enough water matters for older people."

    fun forBenchmark(f: ChatFormat = format): Prompt = Prompt(
        prefix = "",
        suffix = (if (f == ChatFormat.GEMMA) "<start_of_turn>user\n" else f.userStart) +
            BENCHMARK_USER_TEXT + f.userEnd + f.assistantStart,
    )
}
