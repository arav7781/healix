package com.sahayak.health.core

/**
 * Builds a GBNF grammar (llama.cpp's format) that only lets the model write
 * one valid tool call for the known skills. With it, a small model cannot
 * invent tool names, drop arguments or ramble.
 */
object GrammarBuilder {

    fun forTools(tools: List<ToolSpec> = Tools.all): String {
        val sb = StringBuilder()
        val ruleNames = tools.map { "call-" + it.name.replace('_', '-') }
        sb.append("root ::= ").append(ruleNames.joinToString(" | ")).append('\n')
        tools.forEachIndexed { i, spec ->
            sb.append(ruleNames[i]).append(" ::= \"{\" ws \"\\\"tool\\\"\" ws \":\" ws ")
                .append("\"\\\"").append(spec.name).append("\\\"\" ws \",\" ws ")
                .append("\"\\\"args\\\"\" ws \":\" ws \"{\" ws ")
            spec.params.forEachIndexed { j, p ->
                if (j > 0) sb.append("\",\" ws ")
                sb.append("\"\\\"").append(p.name).append("\\\"\" ws \":\" ws ")
                sb.append(if (p.kind == "time") "time" else "str${p.maxLength}").append(" ws ")
            }
            sb.append("\"}\" ws \"}\"\n")
        }
        tools.flatMap { it.params }.filter { it.kind != "time" }.map { it.maxLength }.distinct().forEach { n ->
            sb.append("str").append(n).append(" ::= \"\\\"\" char{1,").append(n).append("} \"\\\"\"\n")
        }
        sb.append("char ::= [^\"\\\\\\x7F\\x00-\\x1F] | \"\\\\\" [\"\\\\/bfnrt]\n")
        sb.append("time ::= \"\\\"\" ([01] [0-9] | \"2\" [0-3]) \":\" [0-5] [0-9] \"\\\"\"\n")
        sb.append("ws ::= \" \"?\n")
        return sb.toString()
    }
}
