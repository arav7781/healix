package com.sahayak.health.core

sealed class ParseResult {
    data class Ok(val call: ToolCall) : ParseResult()
    data class Error(val reason: String) : ParseResult()
}

/**
 * Turns the model's raw text into a checked [ToolCall].
 * Everything is validated here in code; the model's output is never trusted as-is.
 */
object ToolCallParser {
    private val TIME = Regex("^([01]?\\d|2[0-3]):([0-5]\\d)$")
    private val THINK = Regex("<think>.*?</think>", RegexOption.DOT_MATCHES_ALL)

    fun parse(raw: String): ParseResult {
        val cleaned = THINK.replace(raw, "").trim()
        val objectText = Json.findFirstObject(cleaned)
            ?: return ParseResult.Error("No JSON object in the model's answer")
        val parsed = try {
            Json.parse(objectText)
        } catch (e: Json.ParseException) {
            return ParseResult.Error("Bad JSON: ${e.message}")
        }
        val obj = parsed as? Map<*, *> ?: return ParseResult.Error("JSON is not an object")
        val tool = obj["tool"] as? String ?: return ParseResult.Error("Missing \"tool\"")
        val spec = Tools.byName(tool) ?: return ParseResult.Error("Unknown tool \"$tool\"")
        val argsObj = obj["args"] as? Map<*, *> ?: return ParseResult.Error("Missing \"args\" object")

        val args = LinkedHashMap<String, String>()
        for (param in spec.params) {
            val value = argsObj[param.name]?.toString()?.trim().orEmpty()
            if (value.isEmpty()) return ParseResult.Error("Missing argument \"${param.name}\"")
            if (value.length > param.maxLength) return ParseResult.Error("Argument \"${param.name}\" is too long")
            args[param.name] = if (param.kind == "time") {
                normalizeTime(value) ?: return ParseResult.Error("\"$value\" is not a HH:MM time")
            } else value
        }
        return ParseResult.Ok(ToolCall(tool, args))
    }

    /** Accepts 8:00, 08:00 and 21:30; returns zero-padded HH:MM, or null. */
    fun normalizeTime(value: String): String? {
        val m = TIME.matchEntire(value.trim()) ?: return null
        val h = m.groupValues[1].toInt()
        val min = m.groupValues[2].toInt()
        return "%02d:%02d".format(h, min)
    }
}
