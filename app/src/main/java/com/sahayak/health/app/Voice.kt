package com.sahayak.health.app

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import java.util.Locale

/**
 * Speech in and out, using the phone's own speech services.
 *
 * Listening tries, in order, until one works:
 *  1. Android's on-device recognizer (Android 12+), which never leaves the phone;
 *  2. Google's speech service with "offline only" set (needs the offline pack);
 *  3. the same in English (India), if the Hindi pack is missing.
 * If none of these can listen offline, Healix says so and offers two ways on:
 * download the offline pack, or (only if the person agrees) Google voice typing,
 * which sends the voice to Google. In that online mode, if the speech service
 * still fails, the phone's own voice typing pop-up is used.
 *
 * Speaking: Android's text-to-speech. [speakChunk] queues sentences one after
 * another, so a reply can be spoken while the model is still writing it.
 * Everything here runs on the main thread.
 */
class Voice(context: Context, private val listener: Listener) {

    interface Listener {
        fun onListening()
        fun onLevel(level: Float)
        fun onPartial(text: String)
        fun onHeard(text: String)
        fun onListenError(message: String)
        fun onSpeakStart()
        fun onSpeakDone()
        /** Something the person can fix in the phone's settings, like a missing voice. */
        fun onVoiceHelp(message: String, settingsAction: String, buttonLabel: String)
        /** Offline listening isn't possible: offer the pack download or Google voice typing. [tried] lists what failed. */
        fun onVoiceOffer(message: String, tried: String)
        /** The speech service can't run in this app: open the phone's own voice typing pop-up with [intent]. */
        fun onSystemVoice(intent: Intent)
    }

    private val app = context.applicationContext
    private val main = Handler(Looper.getMainLooper())
    private var recognizer: SpeechRecognizer? = null
    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var hindiVoiceOk = false
    private var englishVoiceOk = false
    var listening = false
        private set
    var speaking = false
        private set

    /** "hi-IN" understands Hindi and Hinglish (and plenty of English); "en-IN" is English only. */
    var language: String = "hi-IN"

    /** The person agreed to Google voice typing (sends audio to Google). */
    var online = false

    /** One way of listening: which recognizer, which language, offline or not. */
    private data class Way(val kind: Int, val lang: String, val offline: Boolean) {
        fun label() = when (kind) {
            ON_DEVICE -> "on-device"
            GOOGLE -> "Google speech service"
            else -> "phone's default speech service"
        } + " $lang" + if (offline) " offline" else " online"
    }
    private var ways: List<Way> = emptyList()
    private var wayIndex = 0
    private var currentWay: Way? = null
    /** The way that worked last time, tried first next time. */
    private var goodWay: Way? = null
    private val tried = mutableListOf<String>()
    private var toldAboutTts = false
    private var heardSomething = false

    /** A short line for the Setup screen. */
    var describe: String = "Voice not started yet"
        private set

    val canListen: Boolean get() = SpeechRecognizer.isRecognitionAvailable(app) || onDeviceAvailable()

    private var gen = 0
    private var pending = 0
    private var serial = 0

    init {
        tts = TextToSpeech(app) { status ->
            ttsReady = status == TextToSpeech.SUCCESS
            if (ttsReady) {
                val hi = tts?.isLanguageAvailable(Locale("hi", "IN")) ?: -2
                hindiVoiceOk = hi >= TextToSpeech.LANG_AVAILABLE
                englishVoiceOk = (tts?.isLanguageAvailable(Locale("en", "IN")) ?: -2) >= TextToSpeech.LANG_AVAILABLE
                if (!hindiVoiceOk && !englishVoiceOk) main.post { tellTts() }
                tts?.setSpeechRate(1.0f)
                tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) {
                        main.post {
                            if (genOf(utteranceId) != gen) return@post
                            if (!speaking) { speaking = true; listener.onSpeakStart() }
                        }
                    }
                    override fun onDone(utteranceId: String?) { main.post { finished(utteranceId) } }
                    @Deprecated("old API, still called on some phones")
                    override fun onError(utteranceId: String?) { main.post { finished(utteranceId) } }
                    override fun onError(utteranceId: String?, errorCode: Int) {
                        main.post { finished(utteranceId); if (errorCode != -2) tellTts() }
                    }
                })
            } else main.post { tellTts() }
            updateDescription()
        }
    }

    // --- speaking -------------------------------------------------------------------

    /** Utterances of one answer share a generation; stopping starts a new one, so old callbacks are ignored. */

    private fun genOf(id: String?): Int = id?.split('-')?.getOrNull(1)?.toIntOrNull() ?: -1

    private fun finished(id: String?) {
        if (genOf(id) != gen) return
        pending--
        if (pending <= 0) {
            pending = 0
            if (speaking) { speaking = false; listener.onSpeakDone() }
        }
    }

    /** The phone's voice couldn't speak: once, offer the screen where its voice data is installed. */
    private fun tellTts() {
        if (toldAboutTts) return
        toldAboutTts = true
        listener.onVoiceHelp(
            "I can't speak out loud yet: the phone's Hindi or English (India) voice isn't installed. " +
                "Install it once and it works offline. Until then I'll answer in text.",
            "android.speech.tts.engine.INSTALL_TTS_DATA", "Install the voice")
    }

    /** Speaks [text] on its own, stopping anything being spoken. */
    fun speak(text: String, hindi: Boolean) = speakChunk(text, hindi, first = true)

    /**
     * Queues one piece of a reply. [first] stops whatever was being said and starts
     * a new answer; later pieces are spoken right after the earlier ones.
     */
    fun speakChunk(text: String, hindi: Boolean, first: Boolean) {
        val t = tts ?: return
        if (!ttsReady) return
        val clean = text.replace(Regex("[\\p{So}\\p{Cn}*_#`]"), " ").replace("·", ",").trim()
        if (clean.isEmpty()) return
        if (first) { gen++; pending = 0 }
        val locale = when {
            hindi && hindiVoiceOk -> Locale("hi", "IN")
            englishVoiceOk -> Locale("en", "IN")
            else -> Locale.getDefault()
        }
        if (t.language != locale) t.language = locale
        pending++
        serial++
        t.speak(clean, if (first) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD, Bundle(), "hx-$gen-$serial")
    }

    fun stopSpeaking() {
        gen++
        pending = 0
        tts?.stop()
        if (speaking) { speaking = false; listener.onSpeakDone() }
    }

    // --- listening -------------------------------------------------------------------

    private fun updateDescription() {
        val ears = when {
            online -> "Listening: Google voice typing (online, you agreed)"
            goodWay != null -> "Listening: " + goodWay!!.label()
            onDeviceAvailable() -> "Listening: on-device speech recognizer"
            SpeechRecognizer.isRecognitionAvailable(app) -> "Listening: phone's speech service, offline pack"
            else -> "Listening: no speech recognizer on this phone"
        }
        val mouth = when {
            !ttsReady -> "Speaking: no text-to-speech voice"
            hindiVoiceOk && englishVoiceOk -> "Speaking: Hindi and English (India) voices"
            hindiVoiceOk -> "Speaking: Hindi voice"
            englishVoiceOk -> "Speaking: English (India) voice"
            else -> "Speaking: default voice"
        }
        describe = "$ears\n$mouth" + if (tried.isNotEmpty()) "\nLast tries: " + tried.joinToString("; ") else ""
    }

    /** Android 12+: a recognizer that is guaranteed to stay on the phone. Called by reflection (built against an older SDK). */
    private fun onDeviceAvailable(): Boolean {
        if (Build.VERSION.SDK_INT < 31) return false
        return try {
            SpeechRecognizer::class.java.getMethod("isOnDeviceRecognitionAvailable", Context::class.java)
                .invoke(null, app) as Boolean
        } catch (_: Throwable) {
            false
        }
    }

    /** Google's speech service, if the Google app is on the phone. Many phones default to another one that lacks Hindi. */
    private fun googleService(): ComponentName? {
        val services = try {
            app.packageManager.queryIntentServices(Intent("android.speech.RecognitionService"), 0)
        } catch (_: Throwable) { emptyList() }
        val s = services.firstOrNull { it.serviceInfo.packageName == GOOGLE_PACKAGE } ?: return null
        return ComponentName(s.serviceInfo.packageName, s.serviceInfo.name)
    }

    private fun planWays(): List<Way> {
        val langs = if (language == "en-IN") listOf("en-IN") else listOf(language, "en-IN")
        val list = mutableListOf<Way>()
        val google = googleService() != null
        if (online) {
            for (l in langs.take(1)) {
                if (google) list += Way(GOOGLE, l, offline = false)
                list += Way(DEFAULT, l, offline = false)
            }
        } else {
            for (l in langs) {
                if (onDeviceAvailable()) list += Way(ON_DEVICE, l, offline = true)
                if (google) list += Way(GOOGLE, l, offline = true)
                list += Way(DEFAULT, l, offline = true)
            }
        }
        goodWay?.let { g -> if (g in list) { list.remove(g); list.add(0, g) } }
        return list
    }

    private fun makeRecognizer(way: Way): SpeechRecognizer? = try {
        when (way.kind) {
            ON_DEVICE -> SpeechRecognizer::class.java.getMethod("createOnDeviceSpeechRecognizer", Context::class.java)
                .invoke(null, app) as SpeechRecognizer
            GOOGLE -> SpeechRecognizer.createSpeechRecognizer(app, googleService())
            else -> if (SpeechRecognizer.isRecognitionAvailable(app)) SpeechRecognizer.createSpeechRecognizer(app) else null
        }
    } catch (_: Throwable) { null }

    private fun intentFor(way: Way) = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
        putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
        putExtra(RecognizerIntent.EXTRA_LANGUAGE, way.lang)
        putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, way.lang)
        putExtra("android.speech.extra.ONLY_RETURN_LANGUAGE_PREFERENCE", way.lang)
        putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
        putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, way.offline)
        putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
        putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, app.packageName)
        // Older people pause mid-sentence: wait a little longer before deciding they're done.
        putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 1500L)
        putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 1200L)
    }

    fun listen() {
        stopSpeaking()
        if (listening) return
        ways = planWays()
        wayIndex = 0
        tried.clear()
        tryWay()
    }

    private fun tryWay() {
        destroyRecognizer()
        while (wayIndex < ways.size) {
            val way = ways[wayIndex]
            val r = makeRecognizer(way)
            if (r == null) { tried += way.label() + ": not on this phone"; wayIndex++; continue }
            recognizer = r
            currentWay = way
            r.setRecognitionListener(recognitionListener)
            heardSomething = false
            listening = true
            try {
                r.startListening(intentFor(way))
                listener.onListening()
                return
            } catch (t: Throwable) {
                listening = false
                tried += way.label() + ": " + (t.message ?: "couldn't start")
                wayIndex++
            }
        }
        outOfWays()
    }

    /** Every way failed. */
    private fun outOfWays() {
        listening = false
        updateDescription()
        val list = tried.joinToString("; ")
        if (online) {
            // The speech service can't run inside Healix on this phone: use the phone's own voice typing pop-up.
            listener.onSystemVoice(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, language)
                putExtra(RecognizerIntent.EXTRA_PROMPT, "Speak to Healix")
            })
            return
        }
        listener.onVoiceOffer(
            "I can't listen offline yet: this phone's offline speech pack isn't installed. " +
                "You can download the pack once (it then works without internet), or use Google voice typing, " +
                "which sends your voice to Google to turn it into text.",
            list)
    }

    fun stopListening() {
        if (listening) recognizer?.stopListening()
    }

    fun cancelListening() {
        if (listening) recognizer?.cancel()
        listening = false
    }

    private fun destroyRecognizer() {
        try { recognizer?.destroy() } catch (_: Throwable) {}
        recognizer = null
    }

    /** Android 13+: asks the phone to download the offline pack for [way] (it shows its own prompt). */
    private fun requestPackDownload(way: Way) {
        if (Build.VERSION.SDK_INT < 33) return
        val r = recognizer ?: return
        try { SpeechRecognizer::class.java.getMethod("triggerModelDownload", Intent::class.java).invoke(r, intentFor(way)) } catch (_: Throwable) {}
    }

    fun shutdown() {
        cancelListening()
        destroyRecognizer()
        tts?.stop()
        tts?.shutdown()
        tts = null
    }

    private val recognitionListener = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) {}
        override fun onBeginningOfSpeech() { heardSomething = true }
        override fun onRmsChanged(rmsdB: Float) {
            // Roughly -2 dB (quiet) to 10 dB (loud) on most phones.
            listener.onLevel(((rmsdB + 2f) / 12f).coerceIn(0f, 1f))
        }
        override fun onBufferReceived(buffer: ByteArray?) {}
        override fun onEndOfSpeech() {}

        override fun onError(error: Int) {
            listening = false
            val way = currentWay
            // These mean this way can't work (missing pack, missing service, refused binding);
            // anything else (didn't hear you, mic busy) is said as it is.
            val wayBroken = error == 12 || error == 13 || error == SpeechRecognizer.ERROR_CLIENT ||
                error == 11 || error == SpeechRecognizer.ERROR_SERVER ||
                (way != null && way.offline && (error == SpeechRecognizer.ERROR_NETWORK || error == SpeechRecognizer.ERROR_NETWORK_TIMEOUT))
            if (way != null && wayBroken && !heardSomething) {
                tried += "${way.label()}: error $error"
                if ((error == 12 || error == 13) && way.kind == ON_DEVICE) requestPackDownload(way)
                if (goodWay == way) goodWay = null
                wayIndex++
                tryWay()
                return
            }
            updateDescription()
            listener.onListenError(
                when (error) {
                    SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT ->
                        "I didn't catch that. Tap the mic and try again."
                    SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "I need the microphone permission to listen."
                    SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "The microphone is busy. Try again in a moment."
                    SpeechRecognizer.ERROR_AUDIO -> "The microphone didn't work. Try again."
                    SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT ->
                        "Google voice typing needs internet on the phone. Try again when you're online."
                    else -> "Listening stopped (code $error). Try again."
                },
            )
        }

        override fun onResults(results: Bundle?) {
            listening = false
            currentWay?.let { goodWay = it }
            updateDescription()
            val text = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
            if (text.isBlank()) listener.onListenError("I didn't catch that. Tap the mic and try again.")
            else listener.onHeard(text)
        }

        override fun onPartialResults(partialResults: Bundle?) {
            val text = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
            if (text.isNotBlank()) listener.onPartial(text)
        }

        override fun onEvent(eventType: Int, params: Bundle?) {}
    }

    companion object {
        private const val ON_DEVICE = 0
        private const val GOOGLE = 1
        private const val DEFAULT = 2
        private const val GOOGLE_PACKAGE = "com.google.android.googlequicksearchbox"
    }
}
