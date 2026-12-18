package com.sahayak.health.app

import android.content.Context

/** The few settings the user can change, kept on the phone. */
object AppPrefs {
    private const val FILE = "sahayak"

    private fun p(c: Context) = c.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    /** Read answers aloud. */
    fun speak(c: Context) = p(c).getBoolean("speak", true)
    fun setSpeak(c: Context, v: Boolean) = p(c).edit().putBoolean("speak", v).apply()

    /** After a question card is read out, listen for "yes", "haan", "call" or "no". */
    fun handsFree(c: Context) = p(c).getBoolean("hands_free", true)
    fun setHandsFree(c: Context, v: Boolean) = p(c).edit().putBoolean("hands_free", v).apply()

    /** "hi-IN" (Hindi, Hinglish and English) or "en-IN" (English only). */
    fun voiceLanguage(c: Context) = p(c).getString("voice_lang", "hi-IN") ?: "hi-IN"
    fun setVoiceLanguage(c: Context, v: String) = p(c).edit().putString("voice_lang", v).apply()

    /** Show the model's raw JSON and speed under each answer (for testing). */
    fun showDetails(c: Context) = p(c).getBoolean("details", false)
    fun setShowDetails(c: Context, v: Boolean) = p(c).edit().putBoolean("details", v).apply()

    /** Whether Healix already asked for the notification permission (Android 13 and newer). */
    fun askedNotifications(c: Context) = p(c).getBoolean("asked_notif", false)
    fun setAskedNotifications(c: Context) = p(c).edit().putBoolean("asked_notif", true).apply()
}
