package com.sahayak.health.core

/** One argument of a skill, as the model sees it. */
data class ParamSpec(
    val name: String,
    val description: String,
    /** "text" for free text, "time" for a 24-hour HH:MM time. */
    val kind: String = "text",
    val maxLength: Int = 80,
)

/** A skill the model may call. The JSON description shown to the model is built from this. */
data class ToolSpec(
    val name: String,
    val description: String,
    val params: List<ParamSpec>,
)

/** What the model asked for, after parsing. */
data class ToolCall(val tool: String, val args: Map<String, String>) {
    fun arg(name: String): String = args[name].orEmpty()
    fun toJson(): String = Json.write(mapOf("tool" to tool, "args" to args))
}

object Tools {
    const val SET_MEDICINE_REMINDER = "set_medicine_reminder"
    const val CALL_CONTACT = "call_contact"
    const val OPEN_APP = "open_app"
    const val REPLY = "reply"
    const val EMERGENCY_HELP = "emergency_help"

    val all: List<ToolSpec> = listOf(
        ToolSpec(
            SET_MEDICINE_REMINDER,
            "Set an alarm that reminds the user to take a medicine.",
            listOf(
                ParamSpec("medicine", "Name of the medicine, as the user said it"),
                ParamSpec("time", "Time in 24-hour HH:MM, for example 08:00 or 21:30", kind = "time"),
            ),
        ),
        ToolSpec(
            CALL_CONTACT,
            "Phone a person from the user's contacts.",
            listOf(ParamSpec("name", "The person's name or relation, as the user said it")),
        ),
        ToolSpec(
            OPEN_APP,
            "Open an app that is installed on the phone.",
            listOf(ParamSpec("app", "The app's name, for example WhatsApp, YouTube or Camera")),
        ),
        ToolSpec(
            EMERGENCY_HELP,
            "The user feels very unwell, is hurt, or asks for urgent help.",
            emptyList(),
        ),
        ToolSpec(
            REPLY,
            "Answer in one or two short, warm sentences when no other skill fits.",
            listOf(ParamSpec("text", "The short answer, in the user's language", maxLength = 300)),
        ),
    )

    fun byName(name: String): ToolSpec? = all.firstOrNull { it.name == name }

    /** The tool list in the compact JSON form that goes into the system prompt. */
    fun describeForModel(): String = all.joinToString("\n") { spec ->
        val params = spec.params.associate { it.name to it.description }
        Json.write(mapOf("tool" to spec.name, "does" to spec.description, "args" to params))
    }
}
