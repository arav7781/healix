package com.sahayak.health.app

import android.content.Context
import com.sahayak.health.core.Json
import java.io.File

/**
 * The person's health record that isn't a sensor reading: symptom checks and the medicine
 * reminders set through Healix. Kept only on this phone (files/record, one JSON line per entry), like LabStore.
 */
object HealthLog {
    data class SymptomEntry(val at: Long, val area: String, val level: String, val note: String)
    data class ReminderEntry(val at: Long, val medicine: String, val time: String, val daily: Boolean)

    private fun file(context: Context, name: String) = File(File(context.filesDir, "record").apply { mkdirs() }, name)

    private fun append(context: Context, name: String, map: Map<String, Any?>) {
        try { synchronized(this) { file(context, name).appendText(Json.write(map) + "\n") } } catch (_: Throwable) {}
    }

    private fun read(context: Context, name: String): List<Map<*, *>> = try {
        file(context, name).takeIf { it.exists() }?.readLines()?.mapNotNull { l ->
            (try { Json.parse(l) } catch (_: Throwable) { null }) as? Map<*, *>
        } ?: emptyList()
    } catch (_: Throwable) { emptyList() }

    fun addSymptom(context: Context, area: String, level: String, note: String) =
        append(context, "symptoms.jsonl", mapOf("at" to System.currentTimeMillis(), "area" to area, "level" to level, "note" to note))

    fun symptoms(context: Context): List<SymptomEntry> = read(context, "symptoms.jsonl").map {
        SymptomEntry((it["at"] as? Number)?.toLong() ?: 0L, it["area"] as? String ?: "", it["level"] as? String ?: "", it["note"] as? String ?: "")
    }

    fun addReminder(context: Context, medicine: String, time: String, daily: Boolean) =
        append(context, "reminders.jsonl", mapOf("at" to System.currentTimeMillis(), "medicine" to medicine, "time" to time, "daily" to daily))

    /** The person tapped Taken for a medicine reminder. */
    fun addTaken(context: Context, medicine: String) =
        append(context, "taken.jsonl", mapOf("at" to System.currentTimeMillis(), "medicine" to medicine))

    /** When each medicine was marked taken (milliseconds). */
    fun taken(context: Context, medicine: String): List<Long> = read(context, "taken.jsonl")
        .filter { (it["medicine"] as? String ?: "").equals(medicine, ignoreCase = true) }
        .map { (it["at"] as? Number)?.toLong() ?: 0L }

    fun reminders(context: Context): List<ReminderEntry> = read(context, "reminders.jsonl").map {
        ReminderEntry((it["at"] as? Number)?.toLong() ?: 0L, it["medicine"] as? String ?: "", it["time"] as? String ?: "", it["daily"] as? Boolean ?: true)
    }
}
