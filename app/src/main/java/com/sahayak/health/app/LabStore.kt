package com.sahayak.health.app

import android.content.Context
import com.sahayak.health.core.Json
import java.io.File

/**
 * Results of the health checks, kept only on this phone (files/lab/results.jsonl).
 * One line per result: {"kind":..., "at": epoch ms, "value": ..., "text": ...}.
 */
object LabStore {
    data class Entry(val kind: String, val at: Long, val value: Double, val text: String)

    private fun file(context: Context) = File(File(context.filesDir, "lab").apply { mkdirs() }, "results.jsonl")

    fun add(context: Context, kind: String, value: Double, text: String) {
        val line = "{\"kind\":${Json.quote(kind)},\"at\":${System.currentTimeMillis()},\"value\":$value,\"text\":${Json.quote(text)}}\n"
        try { file(context).appendText(line) } catch (_: Throwable) {}
    }

    fun all(context: Context): List<Entry> = try {
        file(context).readLines().mapNotNull { l ->
            val m = (try { Json.parse(l) } catch (_: Throwable) { null }) as? Map<*, *> ?: return@mapNotNull null
            Entry(m["kind"] as? String ?: return@mapNotNull null,
                (m["at"] as? Number)?.toLong() ?: 0L,
                (m["value"] as? Number)?.toDouble() ?: 0.0,
                m["text"] as? String ?: "")
        }
    } catch (_: Throwable) { emptyList() }

    fun last(context: Context, kind: String): Entry? = all(context).lastOrNull { it.kind == kind }
}
