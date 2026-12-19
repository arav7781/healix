package com.sahayak.health.ui

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.view.View
import android.widget.Toast
import com.sahayak.health.app.AppPrefs
import com.sahayak.health.app.DeviceStats
import com.sahayak.health.app.EngineHolder
import com.sahayak.health.app.ModelFiles
import com.sahayak.health.app.TrainingLog

/** First tab: is the app private, which phone is this, and where is the model. */
class SetupScreen(private val activity: Activity, private val voiceInfo: () -> String) : Screen {
    private val page = Column.page(activity)
    override val view: View = page.first
    private val col = page.second
    @Volatile private var importing: String? = null

    override fun refresh() {
        col.clear()
        col.title("Healix setup")
        col.muted("An offline health helper. Everything runs on this phone.")

        val privacy = col.card("Privacy")
        if (DeviceStats.hasNoInternetPermission(activity)) {
            privacy.text("This app has no internet permission. Nothing you type can leave the phone.")
        } else {
            privacy.text("Warning: this build has the internet permission. It should not.", color = Ui.DANGER)
        }

        val a = col.card("Assistant")
        a.text("Speak answers aloud")
        a.choices(listOf("On" to true, "Off" to false), AppPrefs.speak(activity)) { AppPrefs.setSpeak(activity, it) }
        a.text("Answer question cards by voice (\"haan\", \"no\", \"roz\")")
        a.choices(listOf("On" to true, "Off" to false), AppPrefs.handsFree(activity)) { AppPrefs.setHandsFree(activity, it) }
        a.text("Language I listen for")
        a.choices(listOf("Hindi + English" to "hi-IN", "English only" to "en-IN"), AppPrefs.voiceLanguage(activity)) {
            AppPrefs.setVoiceLanguage(activity, it)
        }
        a.text("Show model details under answers (for testing)")
        a.choices(listOf("Off" to false, "On" to true), AppPrefs.showDetails(activity)) { AppPrefs.setShowDetails(activity, it) }

        val v = col.card("Voice")
        v.muted(voiceInfo())
        v.muted(
            "Voice uses the phone's own speech services. For it to work without internet, the phone needs its " +
                "offline Hindi and English (India) packs. On most phones: Settings, Google, Voice (or Speech), " +
                "Offline speech recognition, add Hindi. For speaking: Text-to-speech settings, install voice data.",
        )
        v.button("Open text-to-speech settings", primary = false) {
            try {
                activity.startActivity(Intent("com.android.settings.TTS_SETTINGS"))
            } catch (e: ActivityNotFoundException) {
                Toast.makeText(activity, "This phone has no text-to-speech settings page", Toast.LENGTH_SHORT).show()
            }
        }

        val model = col.card("1. The model file")
        val files = ModelFiles.list(activity)
        if (files.isEmpty()) {
            model.text("No model yet. The app needs one .gguf file (about 0.5 to 1.3 GB).")
        } else {
            files.forEach { f ->
                val built = if (f.name == ModelFiles.BUNDLED_FILE) "  · built into the app" else ""
                model.text("${ModelFiles.displayName(f)}  (${f.length() / 1024 / 1024} MB)$built")
            }
        }
        model.muted("Status: ${EngineHolder.status}")
        importing?.let { model.text(it, bold = true) }

        val get = col.card("2. Get a model (once)")
        get.text("Option A, on the phone: open a download page, download the file that ends in UD-Q2_K_XL.gguf (about 1 GB) with your browser, then tap Import.")
        ModelFiles.DOWNLOAD_PAGES.forEach { (label, url) ->
            get.button("Open page: $label", primary = false) {
                try {
                    activity.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                } catch (e: ActivityNotFoundException) {
                    Toast.makeText(activity, "No browser found", Toast.LENGTH_SHORT).show()
                }
            }
        }
        get.button("Import a model file from Downloads") { pickFile() }
        get.text("Option B, from a computer with a USB cable:")
        get.code(ModelFiles.pushCommand(activity))
        get.button("Copy this command", primary = false) { Ui.copy(activity, "adb push", ModelFiles.pushCommand(activity)) }
        get.button("Check again for model files", primary = false) {
            refresh()
            val f = ModelFiles.preferred(activity)
            if (f != null && EngineHolder.engine == null && !EngineHolder.busy) EngineHolder.load(activity, f, EngineHolder.threads)
        }

        val phone = col.card("This phone")
        phone.muted(DeviceStats.phoneSummary())
        val ram = DeviceStats.ram(activity)
        phone.stat("RAM", "${ram.totalMb} MB total, ${ram.availableMb} MB free")
        if (EngineHolder.cpuFeatures.isNotEmpty()) phone.muted("Engine CPU features: ${EngineHolder.cpuFeatures}")
        EngineHolder.loadInfo?.let { phone.muted("Engine build in use: ${it.engineFlavour}") }

        EngineHolder.engine?.let { e ->
            val log = col.card("Engine log (for fixing problems)")
            log.code(e.recentLog().lines().takeLast(8).joinToString("\n").ifBlank { "(empty)" })
            log.button("Copy the engine log", primary = false) { Ui.copy(activity, "engine log", e.recentLog()) }
        }

        val ft = col.card("Fine-tuning data")
        ft.muted(
            "Each command you try and whether you said yes is saved on this phone only, to build training " +
                "examples later (${TrainingLog.count(activity)} so far). Copy them to a computer with:",
        )
        ft.code("adb pull /sdcard/Android/data/${activity.packageName}/files/finetune/examples.jsonl")
    }

    private fun pickFile() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*")
        try {
            activity.startActivityForResult(intent, REQUEST_IMPORT)
        } catch (e: ActivityNotFoundException) {
            Toast.makeText(activity, "No file picker found", Toast.LENGTH_SHORT).show()
        }
    }

    /** Called by MainActivity with the file the user picked. */
    fun onPicked(uri: Uri) {
        importing = "Copying the model file… 0 MB"
        refresh()
        Thread {
            try {
                val f = ModelFiles.import(activity, uri) { mb ->
                    importing = "Copying the model file… $mb MB"
                    EngineHolder.postToMain { refresh() }
                }
                importing = null
                EngineHolder.postToMain {
                    if (!f.name.endsWith(".gguf", true)) {
                        Toast.makeText(activity, "That file is not a .gguf model", Toast.LENGTH_LONG).show()
                    }
                    refresh()
                    EngineHolder.load(activity, f, EngineHolder.threads)
                }
            } catch (t: Throwable) {
                importing = "Copy failed: ${t.message}"
                EngineHolder.postToMain { refresh() }
            }
        }.start()
    }

    companion object {
        const val REQUEST_IMPORT = 41
    }
}
