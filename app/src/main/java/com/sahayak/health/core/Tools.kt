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
    const val HEALTH_INFO = "health_info"
    const val LOG_WORKOUT = "log_workout"
    const val ACTIVITY_SUMMARY = "activity_summary"
    const val LIVE_WORKOUT = "live_workout"
    const val APP_SEARCH = "app_search"
    const val WEB_SEARCH = "web_search"
    const val SEND_WHATSAPP = "send_whatsapp"
    const val PHONE_TASK = "phone_task"
    const val LAB_TEST = "lab_test"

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
            HEALTH_INFO,
            "Any question about symptoms, medicines, food, sleep, exercise or health; the health guide answers it.",
            listOf(ParamSpec("topic", "What the question is about, in a few words")),
        ),
        ToolSpec(
            LOG_WORKOUT,
            "Save exercise the user did, like 20 push-ups or a 5 km run.",
            listOf(
                ParamSpec("exercise", "The exercise, for example push-ups, squats, run, walk, yoga"),
                ParamSpec("amount", "How much, for example 20, 3 sets of 12, 5 km or 30 minutes"),
            ),
        ),
        ToolSpec(
            ACTIVITY_SUMMARY,
            "Tell the user what exercise and steps they did.",
            listOf(ParamSpec("period", "today or week")),
        ),
        ToolSpec(
            LIVE_WORKOUT,
            "Open the camera to count reps live while the user exercises.",
            listOf(ParamSpec("exercise", "The exercise to count, for example squats or push-ups")),
        ),
        ToolSpec(
            APP_SEARCH,
            "Search or play something inside an app: YouTube, YouTube Music, Spotify, Google Maps or Play Store.",
            listOf(
                ParamSpec("app", "The app, for example YouTube"),
                ParamSpec("query", "What to search for or play"),
            ),
        ),
        ToolSpec(
            SEND_WHATSAPP,
            "Send a WhatsApp message to a contact (Healix asks the user before sending).",
            listOf(
                ParamSpec("name", "The person's name or relation, as the user said it"),
                ParamSpec("message", "The message, in the user's own words", maxLength = 200),
            ),
        ),
        ToolSpec(
            PHONE_TASK,
            "Do a task inside another app, like showing messages in Instagram or opening a chat.",
            listOf(
                ParamSpec("app", "The app, for example Instagram"),
                ParamSpec("task", "What to do inside it, in the user's words", maxLength = 120),
            ),
        ),
        ToolSpec(
            LAB_TEST,
            "Run a free health check with the phone's sensors: heart_rate, face_heart_rate, breathing, sit_to_stand or near_vision.",
            listOf(ParamSpec("test", "heart_rate, face_heart_rate, breathing, sit_to_stand or near_vision")),
        ),
        ToolSpec(
            WEB_SEARCH,
            "Search the web in the phone's browser.",
            listOf(ParamSpec("query", "What to search for")),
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
