package com.sahayak.health.core

/**
 * Looks inside the tool call while the model is still writing it, so the app
 * can react early: show which skill is coming, and stream a reply's words
 * onto the screen as they arrive.
 */
object StreamPeek {
    private val toolRe = Regex("\"tool\"\\s*:\\s*\"([a-z_]+)\"")

    /** The tool name, once the model has written it in full. */
    fun tool(partial: String): String? = toolRe.find(partial)?.groupValues?.get(1)

    /** The words of a reply written so far, unescaped; null if this isn't a reply (yet). */
    fun replyText(partial: String): String? {
        if (tool(partial) != Tools.REPLY) return null
        val key = Regex("\"text\"\\s*:\\s*\"").find(partial) ?: return null
        val sb = StringBuilder()
        var i = key.range.last + 1
        while (i < partial.length) {
            val c = partial[i]
            if (c == '"') break
            if (c == '\\') {
                if (i + 1 >= partial.length) break
                when (val n = partial[i + 1]) {
                    'n' -> sb.append('\n')
                    't' -> sb.append(' ')
                    'u' -> {
                        if (i + 5 >= partial.length) break
                        partial.substring(i + 2, i + 6).toIntOrNull(16)?.let { sb.append(it.toChar()) }
                        i += 4
                    }
                    else -> sb.append(n)
                }
                i += 2
                continue
            }
            sb.append(c)
            i++
        }
        return sb.toString()
    }
}
