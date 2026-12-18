package com.sahayak.health.app

import android.app.SearchManager
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import com.sahayak.health.core.AppTask
import com.sahayak.health.core.Lang

/**
 * Does a task in another app with that app's own search: YouTube, YouTube Music,
 * Spotify, Maps, Play Store, or the phone's browser. When the person has turned on
 * Healix's accessibility service and asked to play something on YouTube, the
 * service taps the first (non-sponsored) result once, within 15 seconds; it reacts
 * only to YouTube and YouTube Music, and never types or taps anywhere else.
 */
object AppControl {
    const val YOUTUBE = "com.google.android.youtube"
    const val YT_MUSIC = "com.google.android.apps.youtube.music"
    const val SPOTIFY = "com.spotify.music"
    const val MAPS = "com.google.android.apps.maps"
    const val PLAY_STORE = "com.android.vending"

    fun installed(context: Context, pkg: String): Boolean = try {
        context.packageManager.getPackageInfo(pkg, 0); true
    } catch (t: Throwable) { false }

    /** Whether Healix's accessibility service is on (Settings > Accessibility > Healix). */
    fun tapperOn(context: Context): Boolean {
        val enabled = Settings.Secure.getString(context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: return false
        val me = ComponentName(context, HealixAccessibility::class.java).flattenToString()
        return enabled.split(':').any { it.equals(me, ignoreCase = true) }
    }

    fun openAccessibilitySettings(context: Context) {
        try {
            context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (_: ActivityNotFoundException) {}
    }

    /** Runs [task]; returns what to say. */
    fun run(context: Context, task: AppTask, hindi: Boolean): String {
        val q = task.query
        val ok: Boolean
        var tapping = false
        when (task.app) {
            AppTask.App.YOUTUBE -> {
                ok = if (installed(context, YOUTUBE)) start(context, Intent(Intent.ACTION_SEARCH).setPackage(YOUTUBE).putExtra("query", q).putExtra(SearchManager.QUERY, q))
                    else start(context, Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/results?search_query=" + Uri.encode(q))))
                if (ok && task.play && installed(context, YOUTUBE) && tapperOn(context)) { HealixAccessibility.armFirstResult(YOUTUBE); tapping = true }
            }
            AppTask.App.YT_MUSIC -> {
                val i = Intent(Intent.ACTION_VIEW, Uri.parse("https://music.youtube.com/search?q=" + Uri.encode(q)))
                if (installed(context, YT_MUSIC)) i.setPackage(YT_MUSIC)
                ok = start(context, i)
                if (ok && task.play && installed(context, YT_MUSIC) && tapperOn(context)) { HealixAccessibility.armFirstResult(YT_MUSIC); tapping = true }
            }
            AppTask.App.SPOTIFY -> ok = if (installed(context, SPOTIFY)) start(context, Intent(Intent.ACTION_VIEW, Uri.parse("spotify:search:" + Uri.encode(q))).setPackage(SPOTIFY))
                else false
            AppTask.App.MAPS -> {
                val i = Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=" + Uri.encode(q)))
                if (installed(context, MAPS)) i.setPackage(MAPS)
                ok = start(context, i)
            }
            AppTask.App.PLAY_STORE -> ok = start(context, Intent(Intent.ACTION_VIEW, Uri.parse("market://search?q=" + Uri.encode(q) + "&c=apps")))
            AppTask.App.WEB -> ok = start(context, Intent(Intent.ACTION_WEB_SEARCH).putExtra(SearchManager.QUERY, q)) ||
                start(context, Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/search?q=" + Uri.encode(q))))
        }
        val app = task.app.label
        if (!ok) return Lang.t(hindi, "I couldn't open $app on this phone.", "इस फ़ोन पर $app नहीं खुल पाया।")
        return when {
            task.app == AppTask.App.WEB -> Lang.t(hindi, "Searching the web for \"$q\" in your browser.", "आपके ब्राउज़र में \"$q\" खोज रही हूँ।")
            task.app == AppTask.App.MAPS -> Lang.t(hindi, "Opening Maps for \"$q\".", "\"$q\" के लिए मैप्स खोल रही हूँ।")
            tapping -> Lang.t(hindi, "Searching $app for \"$q\" and playing the first result.", "$app पर \"$q\" खोजकर पहला वीडियो चला रही हूँ।")
            task.play && (task.app == AppTask.App.YOUTUBE || task.app == AppTask.App.YT_MUSIC) ->
                Lang.t(hindi, "Searching $app for \"$q\". Tap a result to play it. To let me tap it for you, turn on Healix in Accessibility settings.",
                    "$app पर \"$q\" खोज रही हूँ। चलाने के लिए किसी नतीजे पर टैप कीजिए। मुझसे टैप करवाना हो तो Accessibility सेटिंग में Healix चालू कीजिए।")
            else -> Lang.t(hindi, "Searching $app for \"$q\".", "$app पर \"$q\" खोज रही हूँ।")
        }
    }

    private fun start(context: Context, intent: Intent): Boolean = try {
        context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); true
    } catch (t: Throwable) { false }
}
