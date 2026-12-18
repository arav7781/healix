package com.sahayak.health.app

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper

/**
 * Keeps Healix's agents working when you leave the app. While a task runs (loading
 * the model, or answering a command) a small "Healix is working" notification keeps
 * the app alive, so Android doesn't pause or close it. When the answer is ready and
 * Healix isn't on screen, a notification says so; anything that needs your yes waits
 * in the app for you.
 */
object Background {
    private const val CHANNEL_WORK = "healix_work"
    private const val CHANNEL_DONE = "healix_done"
    const val ID_WORK = 7101
    private const val ID_DONE = 7102

    private val main = Handler(Looper.getMainLooper())
    private var app: Context? = null
    private var active = 0
    @Volatile var label: String = "Working on your request"
        private set

    /** True while a Healix screen is in front of the user (set by MainActivity). */
    @Volatile var visible = false

    fun init(context: Context) {
        val c = context.applicationContext
        app = c
        channel(c, CHANNEL_WORK, "Healix working", 2)   // IMPORTANCE_LOW
        channel(c, CHANNEL_DONE, "Healix answers", 3)   // IMPORTANCE_DEFAULT
    }

    /** A task starts; [what] is shown in the notification. Call on the main thread. */
    fun begin(what: String) {
        val c = app ?: return
        label = what
        active++
        val i = Intent(c, AgentService::class.java)
        try {
            if (Build.VERSION.SDK_INT >= 26) {
                Context::class.java.getMethod("startForegroundService", Intent::class.java).invoke(c, i)
            } else c.startService(i)
        } catch (t: Throwable) {
            // Starting from the background can be refused; the task still runs while the app lives.
        }
        cancelDone()
    }

    /** A task ends. If Healix isn't on screen, [doneText] goes into a notification. */
    fun end(doneText: String?, needsYou: Boolean = false) {
        val c = app ?: return
        active = (active - 1).coerceAtLeast(0)
        if (active == 0) c.stopService(Intent(c, AgentService::class.java))
        if (!visible && doneText != null) notifyDone(c, doneText, needsYou)
    }

    fun cancelDone() {
        val c = app ?: return
        (c.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).cancel(ID_DONE)
    }

    private fun notifyDone(c: Context, text: String, needsYou: Boolean) {
        val title = if (needsYou) "Healix needs your OK" else "Healix finished"
        val n = builder(c, CHANNEL_DONE).setContentTitle(title).setContentText(text)
            .setStyle(Notification.BigTextStyle().bigText(text))
            .setAutoCancel(true).setContentIntent(openApp(c)).build()
        try { (c.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).notify(ID_DONE, n) } catch (_: Throwable) {}
    }

    fun workNotification(c: Context): Notification =
        builder(c, CHANNEL_WORK).setContentTitle("Healix is working").setContentText(label)
            .setOngoing(true).setContentIntent(openApp(c)).build()

    private fun openApp(c: Context): PendingIntent {
        val i = Intent(c, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)
        // FLAG_IMMUTABLE (API 23+), required on Android 12 and newer.
        return PendingIntent.getActivity(c, 0, i, PendingIntent.FLAG_UPDATE_CURRENT or 0x04000000)
    }

    @Suppress("DEPRECATION")
    private fun builder(c: Context, channel: String): Notification.Builder {
        val b = if (Build.VERSION.SDK_INT >= 26) {
            Notification.Builder::class.java.getConstructor(Context::class.java, String::class.java).newInstance(c, channel)
        } else Notification.Builder(c)
        val icon = c.resources.getIdentifier("ic_stat_healix", "drawable", c.packageName)
        b.setSmallIcon(if (icon != 0) icon else android.R.drawable.stat_notify_more)
        b.setColor(0xFF1E7A3C.toInt())
        return b
    }

    private fun channel(c: Context, id: String, name: String, importance: Int) {
        if (Build.VERSION.SDK_INT < 26) return
        try {
            val cls = Class.forName("android.app.NotificationChannel")
            val ch = cls.getConstructor(String::class.java, CharSequence::class.java, Int::class.javaPrimitiveType)
                .newInstance(id, name, importance)
            val nm = c.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            NotificationManager::class.java.getMethod("createNotificationChannel", cls).invoke(nm, ch)
        } catch (_: Throwable) {}
    }
}

/** The foreground service behind [Background]. It does no work itself; it keeps the app alive. */
class AgentService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        try {
            startForeground(Background.ID_WORK, Background.workNotification(this))
        } catch (t: Throwable) {
            stopSelf()
        }
        return START_NOT_STICKY
    }

    /** Android 15 calls this when a time-limited service type runs out. */
    @Suppress("unused")
    fun onTimeout(startId: Int, fgsType: Int) { stopSelf() }

    override fun onDestroy() {
        @Suppress("DEPRECATION")
        stopForeground(true)
        super.onDestroy()
    }
}
