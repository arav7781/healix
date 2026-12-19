package com.sahayak.health.core

/** What the safety gate decided about one tool call. */
sealed class GateDecision {
    /** Safe to run without asking (open an app, say something). */
    data class Allow(val call: ToolCall) : GateDecision()

    /** Run only after the user says yes to [question]. */
    data class Confirm(val call: ToolCall, val question: String) : GateDecision()

    /** Never run. [reason] is shown to the user. */
    data class Block(val reason: String) : GateDecision()
}

/**
 * The safety gate's rules, in code and not in the model (plan: "The model only
 * proposes; the safety gate decides"). The Android dialog that asks the user
 * lives in the UI; this object only decides.
 */
object SafetyPolicy {
    /** Skills the model is allowed to use in Phase 1. */
    val allowList = setOf(Tools.SET_MEDICINE_REMINDER, Tools.REPLY, Tools.EMERGENCY_HELP, Tools.HEALTH_INFO, Tools.LOG_WORKOUT,
        Tools.ACTIVITY_SUMMARY, Tools.LIVE_WORKOUT, Tools.LAB_TEST, Tools.SYMPTOM_CHECK)

    fun decide(call: ToolCall): GateDecision {
        if (call.tool !in allowList) return GateDecision.Block("The skill \"${call.tool}\" is not allowed.")
        return when (call.tool) {
            Tools.REPLY -> GateDecision.Allow(call)
            // Only shows the emergency card; the user still presses call.
            Tools.EMERGENCY_HELP -> GateDecision.Allow(call)
            // Reading the health guide, logging exercise and opening the camera counter change nothing outside Healix.
            Tools.HEALTH_INFO, Tools.LOG_WORKOUT, Tools.ACTIVITY_SUMMARY, Tools.LIVE_WORKOUT -> GateDecision.Allow(call)
            // Sensor checks only read the phone's own sensors, and each one has its own Start button.
            Tools.LAB_TEST -> GateDecision.Allow(call)
            // Only asks questions and shows advice inside Healix.
            Tools.SYMPTOM_CHECK -> GateDecision.Allow(call)
            Tools.SET_MEDICINE_REMINDER -> GateDecision.Confirm(
                call, "Set a daily reminder for ${call.arg("medicine")} at ${call.arg("time")}?",
            )
            else -> GateDecision.Block("Unknown skill.")
        }
    }
}

/**
 * Red-flag symptoms skip the model entirely and go straight to the emergency
 * screen. Plain substring matching on purpose: fast, predictable, testable.
 */
object RedFlags {
    data class Match(val phrase: String, val mentalHealth: Boolean)

    private val medical = listOf(
        "chest pain", "pain in my chest", "heart attack", "can't breathe", "cannot breathe", "cant breathe",
        "not able to breathe", "trouble breathing", "fainted", "unconscious", "stroke", "face drooping",
        "slurred speech", "heavy bleeding", "seizure", "worst headache", "sudden severe headache",
        "seene mein dard", "seene me dard", "chhati mein dard", "saans nahi", "sans nahi", "behosh", "lakwa",
        "सीने में दर्द", "छाती में दर्द", "दिल का दौरा", "सांस नहीं", "साँस नहीं", "बेहोश", "लकवा", "खून बह", "दौरा पड़",
    )

    private val mentalHealth = listOf(
        "suicide", "kill myself", "want to die", "end my life", "marna chahta", "marna chahti",
        "आत्महत्या", "मरना चाहता", "मरना चाहती",
    )

    fun check(text: String): Match? {
        val t = text.lowercase()
        mentalHealth.firstOrNull { t.contains(it) }?.let { return Match(it, mentalHealth = true) }
        medical.firstOrNull { t.contains(it) }?.let { return Match(it, mentalHealth = false) }
        return null
    }
}
