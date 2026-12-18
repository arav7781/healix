package com.sahayak.health.app

import android.content.Context
import com.sahayak.health.core.Json
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Saves each command and the tool call that came out of it, on the phone only,
 * as JSON Lines. Later you can copy the file to your computer
 * (adb pull .../files/finetune/examples.jsonl) and use the approved, corrected
 * examples to fine-tune the model for health tasks and Hindi.
 *
 * Nothing leaves the phone by itself: the app has no internet permission.
 * Real users' words are health data, so only log your own test commands until
 * you have consent and a data-handling note (Phase 5 gate).
 */
object TrainingLog {
    var enabled = true

    fun file(context: Context): File = File(context.getExternalFilesDir(null), "finetune/examples.jsonl")

    fun append(context: Context, input: String, modelOutput: String, outcome: String, format: String) {
        if (!enabled) return
        val f = file(context)
        f.parentFile?.mkdirs()
        val line = Json.write(
            mapOf(
                "time" to SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.US).format(Date()),
                "input" to input,
                "output" to modelOutput.trim(),
                "outcome" to outcome, // approved, declined, blocked, not_understood, test_pass, test_fail
                "format" to format,
            ),
        )
        synchronized(this) { f.appendText(line + "\n") }
    }

    fun count(context: Context): Int = file(context).takeIf { it.exists() }?.useLines { it.count() } ?: 0
}
