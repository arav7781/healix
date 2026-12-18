package com.sahayak.health.app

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
 * Speech in and out, using the phone's own speech services:
 * - listening: Android's speech recognizer, on-device where the phone offers it
 *   (Android 12 and later), otherwise with "prefer offline" set;
 * - speaking: Android's text-to-speech, with the Hindi (India) voice for Hindi
 *   and the English (India) voice for English.
 * The recognizer also decides when you have finished speaking (end of turn).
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
        /** Something the person can fix in the phone's settings, like a missing language pack. */
        fun onVoiceHelp(message: String, settingsAction: String, buttonLabel: String)
    }

    private val app = context.applicationContext
    private val main = Handler(Looper.getMainLooper())
    private var recognizer: SpeechRecognizer? = null
    private var recognizerOnDevice = false
    private var tryOnDevice = true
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
        set(v) { field = v; activeLanguage = v; triedFallback = false }
    /** The language really used: falls back to English (India) when the Hindi pack is missing. */
    private var activeLanguage = "hi-IN"
    private var triedFallback = false
    private var toldAboutPack = false
    private var toldAboutTts = false
    private var lastIntent: Intent? = null

    /** A short line for the Setup screen. */
    var describe: String = "Voice not started yet"
        private set

    val canListen: Boolean get() = SpeechRecognizer.isRecognitionAvailable(app) || onDeviceAvailable()

    init {
        tts = TextToSpeech(app) { status ->
            ttsReady = status == TextToSpeech.SUCCESS
            if (ttsReady) {
                val hi = tts?.isLanguageAvailable(Locale("hi", "IN")) ?: -2
                hindiVoiceOk = hi >= TextToSpeech.LANG_AVAILABLE
                englishVoiceOk = (tts?.isLanguageAvailable(Locale("en", "IN")) ?: -2) >= TextToSpeech.LANG_AVAILABLE
                if (hi == TextToSpeech.LANG_MISSING_DATA) main.post { tellTts() }
                tts?.setSpeechRate(0.95f)
                tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) {
                        main.post { speaking = true; listener.onSpeakStart() }
                    }
                    override fun onDone(utteranceId: String?) {
                        main.post { speaking = false; listener.onSpeakDone() }
                    }
                    @Deprecated("old API, still called on some phones")
                    override fun onError(utteranceId: String?) {
                        main.post { speaking = false; listener.onSpeakDone() }
                    }
                    override fun onError(utteranceId: String?, errorCode: Int) {
                        main.post { speaking = false; listener.onSpeakDone(); tellTts() }
                    }
                })
            }
            if (!ttsReady) main.post { tellTts() }
            updateDescription()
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

    private fun updateDescription() {
        val ears = when {
            onDeviceAvailable() -> "Listening: on-device speech recognizer"
            SpeechRecognizer.isRecognitionAvailable(app) -> "Listening: phone's speech service (offline preferred)"
            else -> "Listening: no speech recognizer on this phone"
        }
        val mouth = when {
            !ttsReady -> "Speaking: no text-to-speech voice"
            hindiVoiceOk && englishVoiceOk -> "Speaking: Hindi and English (India) voices"
            hindiVoiceOk -> "Speaking: Hindi voice"
            englishVoiceOk -> "Speaking: English (India) voice"
            else -> "Speaking: default voice"
        }
        describe = "$ears\n$mouth"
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

    private fun makeRecognizer(): SpeechRecognizer? {
        if (tryOnDevice && onDeviceAvailable()) {
            try {
                val r = SpeechRecognizer::class.java.getMethod("createOnDeviceSpeechRecognizer", Context::class.java)
                    .invoke(null, app) as SpeechRecognizer
                recognizerOnDevice = true
                return r
            } catch (_: Throwable) {
            }
        }
        recognizerOnDevice = false
        return if (SpeechRecognizer.isRecognitionAvailable(app)) SpeechRecognizer.createSpeechRecognizer(app) else null
    }

    fun listen() {
        stopSpeaking()
        if (listening) return
        if (recognizer == null) {
            recognizer = makeRecognizer()
            recognizer?.setRecognitionListener(recognitionListener)
        }
        val r = recognizer ?: run { listener.onListenError("This phone has no speech recognizer. You can still type."); return }
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, activeLanguage)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, activeLanguage)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, app.packageName)
            // Older people pause mid-sentence: wait a little longer before deciding they're done.
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 1500L)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 1200L)
        }
        listening = true
        lastIntent = intent
        try {
            r.startListening(intent)
            listener.onListening()
        } catch (t: Throwable) {
            listening = false
            listener.onListenError("Couldn't start listening: ${t.message}")
        }
    }

    private fun tellPack(hindiMissing: Boolean) {
        if (toldAboutPack) return
        toldAboutPack = true
        listener.onVoiceHelp(
            if (hindiMissing) "The phone's offline Hindi speech pack isn't installed, so I'm listening in English (India) for now. " +
                "To speak Hindi, add Hindi under the phone's voice input settings: Offline speech recognition, then Hindi."
            else "The phone's offline speech pack isn't installed. Add one under the phone's voice input settings: " +
                "Offline speech recognition, then English (India) or Hindi. It's a one-time download, then it works offline.",
            "android.settings.VOICE_INPUT_SETTINGS", "Open voice settings")
    }

    /** Android 13+: SpeechRecognizer.triggerModelDownload, called by reflection (built against an older SDK). */
    private fun requestPackDownload() {
        if (Build.VERSION.SDK_INT < 33) return
        val r = recognizer ?: return
        val i = lastIntent ?: return
        try { SpeechRecognizer::class.java.getMethod("triggerModelDownload", Intent::class.java).invoke(r, i) } catch (_: Throwable) {}
    }

    fun stopListening() {
        if (listening) recognizer?.stopListening()
    }

    fun cancelListening() {
        if (listening) recognizer?.cancel()
        listening = false
    }

    /** Speaks [text]; Hindi text uses the Hindi voice. */
    fun speak(text: String, hindi: Boolean) {
        val t = tts ?: return
        if (!ttsReady || text.isBlank()) return
        val locale = when {
            hindi && hindiVoiceOk -> Locale("hi", "IN")
            englishVoiceOk -> Locale("en", "IN")
            else -> Locale.getDefault()
        }
        t.language = locale
        val clean = text.replace(Regex("[\\p{So}\\p{Cn}]"), " ").replace("·", ",")
        t.speak(clean, TextToSpeech.QUEUE_FLUSH, Bundle(), "sahayak-" + System.nanoTime())
    }

    fun stopSpeaking() {
        if (speaking) tts?.stop()
        speaking = false
    }

    fun shutdown() {
        cancelListening()
        recognizer?.destroy()
        recognizer = null
        tts?.stop()
        tts?.shutdown()
        tts = null
    }

    private val recognitionListener = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) {}
        override fun onBeginningOfSpeech() {}
        override fun onRmsChanged(rmsdB: Float) {
            // Roughly -2 dB (quiet) to 10 dB (loud) on most phones.
            listener.onLevel(((rmsdB + 2f) / 12f).coerceIn(0f, 1f))
        }
        override fun onBufferReceived(buffer: ByteArray?) {}
        override fun onEndOfSpeech() {}

        override fun onError(error: Int) {
            listening = false
            // 12 = language not supported, 13 = language unavailable: the offline speech pack
            // for this language isn't on the phone yet.
            val packMissing = error == 12 || error == 13
            if (packMissing && recognizerOnDevice) {
                // Android 13+: ask the phone to download the pack (it shows its own prompt).
                requestPackDownload()
            }
            // The on-device recognizer may not know Hindi yet: fall back once to the phone's speech service.
            if (recognizerOnDevice && (packMissing || error == SpeechRecognizer.ERROR_CLIENT)) {
                tryOnDevice = false
                recognizer?.destroy()
                recognizer = null
                updateDescription()
                if (error != SpeechRecognizer.ERROR_CLIENT) { listen(); return }
            }
            // Still no Hindi pack: listen in English (India), which most phones have offline,
            // and tell the person once how to add Hindi.
            if (packMissing && !triedFallback && activeLanguage != "en-IN") {
                triedFallback = true
                activeLanguage = "en-IN"
                recognizer?.destroy(); recognizer = null
                tellPack(hindiMissing = true)
                listen()
                return
            }
            if (packMissing) {
                tellPack(hindiMissing = false)
                listener.onListenError("The phone's offline speech pack is missing, so I can't listen yet. You can type for now.")
                return
            }
            listener.onListenError(
                when (error) {
                    SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT ->
                        "I didn't catch that. Tap the orb and try again."
                    SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS ->
                        "I need the microphone permission to listen."
                    SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT ->
                        "The offline speech pack for this language isn't on the phone. See Settings, Voice."
                    SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "The microphone is busy. Try again in a moment."
                    SpeechRecognizer.ERROR_AUDIO -> "The microphone didn't work. Try again."
                    SpeechRecognizer.ERROR_CLIENT -> "Listening stopped. Tap the orb to try again."
                    else -> "Listening stopped (code $error). Try again."
                },
            )
        }

        override fun onResults(results: Bundle?) {
            listening = false
            val text = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
            if (text.isBlank()) listener.onListenError("I didn't catch that. Tap the orb and try again.")
            else listener.onHeard(text)
        }

        override fun onPartialResults(partialResults: Bundle?) {
            val text = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
            if (text.isNotBlank()) listener.onPartial(text)
        }

        override fun onEvent(eventType: Int, params: Bundle?) {}
    }
}
