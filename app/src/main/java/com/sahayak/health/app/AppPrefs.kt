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

    /**
     * Voice input mode. "offline": only the phone's offline speech packs (nothing leaves the phone).
     * "online": the person agreed to use Google voice typing, which sends the voice to Google.
     */
    fun voiceOnline(c: Context) = p(c).getBoolean("voice_online", false)
    fun setVoiceOnline(c: Context, v: Boolean) = p(c).edit().putBoolean("voice_online", v).apply()

    /** Speak each sentence as soon as it is written, instead of waiting for the whole answer. */
    fun streamVoice(c: Context) = p(c).getBoolean("stream_voice", true)
    fun setStreamVoice(c: Context, v: Boolean) = p(c).edit().putBoolean("stream_voice", v).apply()

    /** The model file the person picked (its file name); empty means "the best one found". */
    fun modelName(c: Context) = p(c).getString("model_name", "") ?: ""
    fun setModelName(c: Context, v: String) = p(c).edit().putString("model_name", v).apply()

    /** Daily step goal for the activity summary. */
    fun stepGoal(c: Context) = p(c).getInt("step_goal", 6000)

    /** The first-run walkthrough was seen. */
    fun onboarded(c: Context) = p(c).getBoolean("onboarded_v6", false)
    fun setOnboarded(c: Context) = p(c).edit().putBoolean("onboarded_v6", true).apply()

    /** Screens in Hindi (true) or English (false). Chosen in the walkthrough. */
    fun hindiUi(c: Context) = p(c).getBoolean("hindi_ui", false)
    fun setHindiUi(c: Context, v: Boolean) = p(c).edit().putBoolean("hindi_ui", v).apply()

    /** Age group for the symptom check and the checks' typical ranges: UNDER_5, CHILD, ADULT, OLDER or "". */
    fun ageGroup(c: Context) = p(c).getString("age_group", "") ?: ""
    fun setAgeGroup(c: Context, v: String) = p(c).edit().putString("age_group", v).apply()

    /** The age band picked at setup: "18-39", "40-59", "60-74" or "75+". */
    fun ageBand(c: Context) = p(c).getString("age_band", "") ?: ""
    fun setAgeBand(c: Context, v: String) = p(c).edit().putString("age_band", v).apply()
}
