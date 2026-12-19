package com.sahayak.health.app

import android.content.Context
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter

/**
 * If Healix ever closes by itself, the error is written to a file on this phone (never sent
 * anywhere). Home then shows a card that lets the person copy it to share with the developer.
 */
object CrashNote {
    private fun file(c: Context) = File(c.filesDir, "last-crash.txt")

    fun install(c: Context) {
        val app = c.applicationContext
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        if (previous is Handler) return
        Thread.setDefaultUncaughtExceptionHandler(Handler(app, previous))
    }

    private class Handler(val app: Context, val previous: Thread.UncaughtExceptionHandler?) : Thread.UncaughtExceptionHandler {
        override fun uncaughtException(t: Thread, e: Throwable) {
            try {
                val sw = StringWriter()
                e.printStackTrace(PrintWriter(sw))
                val v = try { app.packageManager.getPackageInfo(app.packageName, 0).versionName } catch (_: Throwable) { "?" }
                file(app).writeText("Healix $v on Android ${android.os.Build.VERSION.RELEASE} (${android.os.Build.MODEL})\n" + sw.toString().take(6000))
            } catch (_: Throwable) {}
            previous?.uncaughtException(t, e)
        }
    }

    fun last(c: Context): String? = file(c).takeIf { it.exists() }?.readText()
    fun clear(c: Context) { file(c).delete() }
}
