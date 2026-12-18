package com.sahayak.health.core

/**
 * "Play lo-fi music on YouTube", "youtube par bhajan lagao", "search the web for
 * monsoon tips", "directions to AIIMS": a task in another app. This only reads the
 * words; app/AppControl does it on the phone with the app's own search, and (if the
 * person turned on Healix's accessibility service) taps the first result.
 */
data class AppTask(val app: AppTask.App, val query: String, val play: Boolean) {
    enum class App(val label: String) { YOUTUBE("YouTube"), YT_MUSIC("YouTube Music"), SPOTIFY("Spotify"), MAPS("Google Maps"),
        PLAY_STORE("Play Store"), WEB("web") }
}

object AppTasks {
    private val apps = listOf(
        AppTask.App.YT_MUSIC to listOf("youtube music", "yt music"),
        AppTask.App.YOUTUBE to listOf("youtube", "you tube", "yt ", "यूट्यूब"),
        AppTask.App.SPOTIFY to listOf("spotify", "स्पॉटिफ़ाई"),
        AppTask.App.MAPS to listOf("google maps", "maps", "directions to", "navigate to", "take me to", "rasta", "raasta", "रास्ता", "how do i get to"),
        AppTask.App.PLAY_STORE to listOf("play store", "playstore", "install ", "download the app", "प्ले स्टोर"),
        AppTask.App.WEB to listOf("search the web", "web search", "search online", "search google", "google search", "google karo",
            "google pe", "google par", "look up", "internet pe", "internet par", "गूगल"),
    )
    private val doWords = listOf("search", "play", "find", "look for", "show", "put on", "lagao", "laga do", "chalao", "chala do",
        "bajao", "dikhao", "dhundo", "dhoondo", "sunao", "khojo", "navigate", "directions", "install", "download", "look up", "google",
        "लगाओ", "चलाओ", "बजाओ", "दिखाओ", "ढूंढो", "सुनाओ", "खोजो")
    private val playWords = listOf("play", "put on", "lagao", "laga do", "chalao", "chala do", "bajao", "sunao", "start",
        "लगाओ", "चलाओ", "बजाओ", "सुनाओ")
    /** For Maps, these start turn-by-turn directions instead of showing the place. */
    private val navWords = listOf("navigate", "directions", "rasta", "raasta", "रास्ता", "how do i get to", "take me to", "le chalo", "le chalo")
    private val filler = Regex("(?i)\\b(please|can you|could you|healix|open|and|then|for me|kholo|khol ke|kholke|karo|kar do|par|pe|on|in|me|mein|the app|app|a video of|video|videos|song|songs|gaana|gaane|music of|search for|search|play|find|look for|show me|show|put on|lagao|laga do|chalao|chala do|bajao|dikhao|dhundo|dhoondo|sunao|khojo|navigate to|directions to|how do i get to|take me to|rasta|raasta|install|download|look up|google karo|google|web search|search the web|search online|internet|ka|ki|ke|for)\\b")

    fun match(text: String): AppTask? {
        val t = " " + text.lowercase().trim() + " "
        val app = apps.firstOrNull { (_, ws) -> ws.any { t.contains(it) } }?.first ?: return null
        if (doWords.none { t.contains(it) } && app != AppTask.App.MAPS) return null
        var q = t
        for ((_, ws) in apps) for (w in ws) q = q.replace(w, " ")
        q = filler.replace(q, " ").replace(Regex("[\\p{Punct}।]"), " ").replace(Regex("\\s+"), " ").trim()
        q = q.split(' ').filter { it !in setOf("को", "पर", "पे", "में", "मे", "का", "की", "के", "से", "लगाओ", "चलाओ", "बजाओ", "दिखाओ", "खोलो") }
            .joinToString(" ").trim()
        if (q.length < 2) return null
        val play = if (app == AppTask.App.MAPS) navWords.any { t.contains(it) }
            else playWords.any { t.contains(it) } && app in setOf(AppTask.App.YOUTUBE, AppTask.App.YT_MUSIC, AppTask.App.SPOTIFY)
        return AppTask(app, q, play)
    }
}
