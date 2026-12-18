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
import com.sahayak.health.core.PhoneGoal

/**
 * Does a task in another app and, when Healix's accessibility service is on, finishes
 * it inside the app (HealixAccessibility). The fastest route wins:
 *  - Spotify / YouTube Music "play": the app's own play-from-search intent plays straight away.
 *  - Maps "directions": turn-by-turn navigation starts straight away.
 *  - YouTube "play": its search opens, then the agent taps the first real video.
 *  - WhatsApp: the chat opens with your approved message, then the agent taps Send.
 *  - Anything else ("open Instagram and show my messages"): the app opens and the agent
 *    works step by step, with the model choosing each tap.
 */
object AppControl {
    const val YOUTUBE = "com.google.android.youtube"
    const val YT_MUSIC = "com.google.android.apps.youtube.music"
    const val SPOTIFY = "com.spotify.music"
    const val MAPS = "com.google.android.apps.maps"
    const val PLAY_STORE = "com.android.vending"
    const val WHATSAPP = "com.whatsapp"
    const val WHATSAPP_BIZ = "com.whatsapp.w4b"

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

    /** App info, where Android 13+ hides "Allow restricted settings" for apps installed from a file. */
    fun openAppInfo(context: Context) {
        try {
            context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + context.packageName))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (_: ActivityNotFoundException) {}
    }

    private fun agent(context: Context, goal: PhoneGoal, listener: HealixAccessibility.Listener?): Boolean =
        tapperOn(context) && listener != null && (HealixAccessibility.start(goal, listener) || HealixAccessibility.instance == null)

    /** Runs [task]; returns what to say now. Progress inside the app goes to [listener]. */
    fun run(context: Context, task: AppTask, hindi: Boolean, listener: HealixAccessibility.Listener? = null): String {
        val q = task.query
        val app = task.app.label
        val needTapper = Lang.t(hindi, " To let me finish it inside the app, turn on Healix in Accessibility settings.",
            " ऐप के अंदर काम पूरा करवाना हो तो Accessibility सेटिंग में Healix चालू कीजिए।")
        when (task.app) {
            AppTask.App.YOUTUBE -> {
                val inApp = installed(context, YOUTUBE)
                val ok = if (inApp) start(context, Intent(Intent.ACTION_SEARCH).setPackage(YOUTUBE).putExtra("query", q).putExtra(SearchManager.QUERY, q))
                    else start(context, Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/results?search_query=" + Uri.encode(q))))
                if (!ok) return cantOpen(app, hindi)
                if (!task.play) return Lang.t(hindi, "Searching YouTube for \"$q\".", "यूट्यूब पर \"$q\" खोज रही हूँ।")
                if (inApp && agent(context, PhoneGoal("YouTube", YOUTUBE, "play $q", PhoneGoal.Recipe.YT_PLAY, listOf(q), hindi = hindi), listener))
                    return Lang.t(hindi, "Opening YouTube and playing \"$q\".", "यूट्यूब पर \"$q\" चला रही हूँ।")
                return Lang.t(hindi, "Searching YouTube for \"$q\". Tap a video to play it.", "यूट्यूब पर \"$q\" खोज रही हूँ। चलाने के लिए वीडियो पर टैप कीजिए।") + needTapper
            }
            AppTask.App.YT_MUSIC, AppTask.App.SPOTIFY -> {
                val pkg = if (task.app == AppTask.App.SPOTIFY) SPOTIFY else YT_MUSIC
                if (!installed(context, pkg)) {
                    if (task.app == AppTask.App.SPOTIFY) return Lang.t(hindi, "Spotify isn't installed on this phone.", "इस फ़ोन में स्पॉटिफ़ाई नहीं है।")
                    return if (start(context, Intent(Intent.ACTION_VIEW, Uri.parse("https://music.youtube.com/search?q=" + Uri.encode(q)))))
                        Lang.t(hindi, "Searching YouTube Music for \"$q\".", "यूट्यूब म्यूज़िक पर \"$q\" खोज रही हूँ।") else cantOpen(app, hindi)
                }
                if (task.play) {
                    // The app's own "play from search" starts playback with no taps at all.
                    val play = Intent("android.media.action.MEDIA_PLAY_FROM_SEARCH").setPackage(pkg)
                        .putExtra(SearchManager.QUERY, q).putExtra("android.intent.extra.focus", "vnd.android.cursor.item/*")
                    if (start(context, play)) return Lang.t(hindi, "Playing \"$q\" in $app.", "$app में \"$q\" चला रही हूँ।")
                }
                val search = if (pkg == SPOTIFY) Intent(Intent.ACTION_VIEW, Uri.parse("spotify:search:" + Uri.encode(q))).setPackage(pkg)
                    else Intent(Intent.ACTION_VIEW, Uri.parse("https://music.youtube.com/search?q=" + Uri.encode(q))).setPackage(pkg)
                if (!start(context, search)) return cantOpen(app, hindi)
                if (!task.play) return Lang.t(hindi, "Searching $app for \"$q\".", "$app पर \"$q\" खोज रही हूँ।")
                val recipe = if (pkg == SPOTIFY) PhoneGoal.Recipe.SPOTIFY_PLAY else PhoneGoal.Recipe.YTM_PLAY
                if (agent(context, PhoneGoal(app, pkg, "play $q", recipe, listOf(q), hindi = hindi), listener))
                    return Lang.t(hindi, "Opening $app and playing \"$q\".", "$app में \"$q\" चला रही हूँ।")
                return Lang.t(hindi, "Searching $app for \"$q\". Tap a result to play it.", "$app पर \"$q\" खोज रही हूँ। चलाने के लिए टैप कीजिए।") + needTapper
            }
            AppTask.App.MAPS -> {
                val nav = task.play  // for Maps, "play" means "start directions"
                val uri = if (nav) "google.navigation:q=" + Uri.encode(q) else "geo:0,0?q=" + Uri.encode(q)
                val i = Intent(Intent.ACTION_VIEW, Uri.parse(uri))
                if (installed(context, MAPS)) i.setPackage(MAPS)
                if (!start(context, i)) return cantOpen(app, hindi)
                return if (nav) Lang.t(hindi, "Starting directions to \"$q\" in Maps.", "मैप्स में \"$q\" का रास्ता शुरू कर रही हूँ।")
                    else Lang.t(hindi, "Showing \"$q\" in Maps.", "मैप्स में \"$q\" दिखा रही हूँ।")
            }
            AppTask.App.PLAY_STORE -> return if (start(context, Intent(Intent.ACTION_VIEW, Uri.parse("market://search?q=" + Uri.encode(q) + "&c=apps"))))
                Lang.t(hindi, "Searching the Play Store for \"$q\". Installing is your step.", "प्ले स्टोर पर \"$q\" खोज रही हूँ। इंस्टॉल आप ख़ुद करें।") else cantOpen(app, hindi)
            AppTask.App.WEB -> return if (start(context, Intent(Intent.ACTION_WEB_SEARCH).putExtra(SearchManager.QUERY, q)) ||
                start(context, Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/search?q=" + Uri.encode(q)))))
                Lang.t(hindi, "Searching the web for \"$q\" in your browser.", "आपके ब्राउज़र में \"$q\" खोज रही हूँ।") else cantOpen(app, hindi)
        }
    }

    /**
     * Opens a WhatsApp chat with [message] filled in. The person already said yes in
     * Healix, so with the accessibility service on the agent taps Send; otherwise they do.
     */
    fun whatsApp(context: Context, phone: String?, name: String, message: String, hindi: Boolean,
                 listener: HealixAccessibility.Listener?): String {
        val pkg = when {
            installed(context, WHATSAPP) -> WHATSAPP
            installed(context, WHATSAPP_BIZ) -> WHATSAPP_BIZ
            else -> return Lang.t(hindi, "WhatsApp isn't installed on this phone.", "इस फ़ोन में व्हाट्सऐप नहीं है।")
        }
        val digits = phone?.filter { it.isDigit() }.orEmpty().let { if (it.length == 10) "91$it" else it.trimStart('0') }
        val i = if (digits.length >= 10)
            Intent(Intent.ACTION_VIEW, Uri.parse("https://api.whatsapp.com/send?phone=$digits&text=" + Uri.encode(message))).setPackage(pkg)
        else Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, message).setPackage(pkg)
        if (!start(context, i)) return cantOpen("WhatsApp", hindi)
        if (digits.length < 10) return Lang.t(hindi, "Pick $name in WhatsApp; your message is ready to send.",
            "व्हाट्सऐप में $name को चुनिए; आपका संदेश तैयार है।")
        val goal = PhoneGoal("WhatsApp", pkg, "send the message to $name", PhoneGoal.Recipe.WA_SEND, listOf(message), sendConfirmed = true, hindi = hindi)
        if (agent(context, goal, listener)) return Lang.t(hindi, "Sending your message to $name on WhatsApp.", "व्हाट्सऐप पर $name को संदेश भेज रही हूँ।")
        return Lang.t(hindi, "Your message to $name is ready in WhatsApp. Tap Send.", "$name के लिए संदेश व्हाट्सऐप में तैयार है। भेजें दबाइए।")
    }

    /** Opens [pkg] and lets the agent work on [task] inside it. */
    fun phoneTask(context: Context, pkg: String, label: String, task: String, userText: String, hindi: Boolean,
                  listener: HealixAccessibility.Listener?): String {
        val launch = context.packageManager.getLaunchIntentForPackage(pkg) ?: return cantOpen(label, hindi)
        if (!start(context, launch)) return cantOpen(label, hindi)
        if (task.isBlank()) return Lang.t(hindi, "Opening $label.", "$label खोल रही हूँ।")
        val goal = PhoneGoal(label, pkg, task, PhoneGoal.Recipe.GENERIC, listOf(task, userText), hindi = hindi)
        if (agent(context, goal, listener)) return Lang.t(hindi, "Opening $label and working on it.", "$label खोलकर काम कर रही हूँ।")
        return Lang.t(hindi, "Opening $label.", "$label खोल रही हूँ।") + Lang.t(hindi,
            " To let me finish it inside the app, turn on Healix in Accessibility settings.",
            " ऐप के अंदर काम पूरा करवाना हो तो Accessibility सेटिंग में Healix चालू कीजिए।")
    }

    private fun cantOpen(app: String, hindi: Boolean) = Lang.t(hindi, "I couldn't open $app on this phone.", "इस फ़ोन पर $app नहीं खुल पाया।")

    private fun start(context: Context, intent: Intent): Boolean = try {
        context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); true
    } catch (t: Throwable) { false }
}
