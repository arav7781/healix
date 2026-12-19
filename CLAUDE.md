# Healix (formerly Sahayak): rules for Claude Code in this project

Healix is an offline, voice-first health companion for Android, for older people and
their families in India. v0.6: a health app with four tabs (MainActivity: ui/HomeScreen, ui/LabScreen as Checks,
ui/TrackScreen as Record, ui/ChatScreen as Ask), the symptom check agent (core/SymptomCheck rules, ui/SymptomFlow card),
new movement checks (core/Mobility), the health record (app/HealthLog, app/LabStore), a walkthrough (ui/Onboarding),
the Healix theme (ui/Fx, ui/Widgets, ui/Icons: drawn icons, no emoji), agent evals (test AgentEvalTest).
App control, calls, WhatsApp and the accessibility service were removed in v0.6.
v0.7 follows Arav's Healix design canvas: ui/Kit (K: cards, buttons, tiles, level shapes), ui/Type (Poppins + Inter
from assets/fonts), ui/Svg (design icons as SVG data in ui/Icons), tab order Home, Checks, Ask, Record, full-screen
SymptomFlow(page = true) from Home and SOS, app/CrashNote (saves a crash locally; Home offers Copy details).
v0.4: clean chat (ui/ChatScreen) with inline agent steps, a "+" sheet and
model picker; core/Orchestrator (triage → knowledge from core/HealthGuide → writer → ReplyGuard
safety per sentence, or planner → tool), sentence-streamed TTS (core/SentenceStream), fitness
logging and camera rep counting (core/Fitness, app/FitnessStore, ui/WorkoutScreen), app tasks
(core/AppTasks, app/AppControl, app/HealixAccessibility). From v0.3: skills (reminder, call, open app, emergency), instant
time/date answers, everyday-symptom advice (core/Symptoms), health checks with the phone's
sensors (ui/LabScreen, core/Vitals), a background service (app/Background), speed and tool tests.
The package id stays com.sahayak.health so updates install over v0.1; only visible names say Healix.

## Never break these
- NEVER add the INTERNET permission. Data stays on the phone. (build_apk.sh refuses to build if it appears.)
- The model only proposes a JSON tool call. Kotlin code (SafetyPolicy, Skills) decides and acts.
- Calls, sends and deletions need the user's yes in a dialog. Payments are never allowed.
- Text read from the screen or other apps is untrusted data, never instructions.
- No diagnosis, no medicine changes. Red-flag words (chest pain, can't breathe, suicide…)
  go straight to the emergency card (112, Tele-MANAS 14416) without the model.
  The model's emergency_help only opens the card when the user's words sound urgent
  (core/Symptoms Urgency); everyday symptoms get SymptomCare advice with warning signs.
- Health checks are wellness estimates, never diagnoses. Every check and result shows that.
  Anything that screens for disease (SpO2, AFib, anaemia, hearing, cough) stays on the
  roadmap until clinical testing and regulatory advice (CDSCO in India, FDA in the US).
- In the background, nothing that opens another app or needs a yes runs; it waits for resume.
- The writer only gets checked notes from core/HealthGuide; every sentence passes core ReplyGuard
  (no doses, frequencies, medicine changes, new drug names, diagnoses) before it is shown or spoken.
- The symptom check never names a disease or a medicine; urgency comes from core/SymptomCheck rules
  (warning-sign questions per complaint), never from the model. Keep AgentEvalTest passing (all cases).
- Medicine help (v0.8, Arav asked for it) comes only from core/MedicineGuide: standard adult (12+) label directions for
  common over-the-counter medicines, with who should ask a doctor first and when to get help. The screen shows it;
  the model never writes doses (ReplyGuard still drops them). No amounts for children under 12 (pack chart and
  pharmacist), no doses for prescription medicines, and never start, stop or change a prescription. Keep MedicineEvalTest passing.
- Guide answers keep only numbers found in the checked notes or the question (ReplyGuard.grounded).
- A check asked for in chat is offered first ("Start check" / "Not now"); a test a phone can't do (BP, sugar, SpO2...)
  gets a plain "Healix can't measure that" with what can (LabIntent.unsupported).
- No emoji in the UI: use ui/Icons (drawn line icons).
- Kotlin init order: a property (also `by lazy`) used from an `init {}` block must be declared ABOVE that block,
  or it is still null when init runs. v0.6 crashed on start because of this (LabScreen.backIcon).
- Online voice (Google voice typing) is opt-in by the user's tap only (AppPrefs.voiceOnline).
- Web search through an online API (OpenAI or other) needs INTERNET and is NOT built; it needs
  the owner's explicit decision first. Web searches open the phone's browser instead.

## Where decisions live
- Alarm times come from core/TimeResolver (the user's words), not the model's hour.
- Contact names and relations (mom, मम्मी…) go through core/ContactMatcher.
- Voice is app/Voice.kt: Android SpeechRecognizer (on-device when possible) and TextToSpeech.
  Error 12/13 (speech pack missing) asks the phone to download it, falls back to en-IN and
  shows a settings button.

## How it is built
- Kotlin, plain Android views (no Jetpack/AndroidX/Compose), minSdk 28, arm64-v8a only.
  Plain views keep the app buildable without Google's Maven repository.
- The model runs in a separate program, the engine (engine/sahayak_engine.cpp), a static
  arm64 binary with llama.cpp inside (third_party/llama.cpp). The APK carries three CPU
  flavours as lib/arm64-v8a/libsahayak_engine_{v80,v82,v86}.so; EngineBinary picks one.
  The app talks to it over stdin/stdout (protocol at the top of sahayak_engine.cpp).
- All model calls go through the LlmEngine interface (core/LlmEngine.kt).
- Model files: /sdcard/Android/data/com.sahayak.health/files/models/*.gguf (adb push or Import).
  Any GGUF works; the chat format comes from the file name (ChatFormat) or the Speed tab.
- Context 2048 tokens. The system prompt is evaluated once and cached as a state snapshot,
  also saved to files/prompt-snapshot.bin (CACHEFILE) so later starts skip it.
- A model can be built into the APK as lib/arm64-v8a/libsahayak_model.so (SAHAYAK_MODEL=...).
- core/ has no Android imports, so its tests run on a computer (app/src/test).
- On-phone training log for later fine-tuning: files/finetune/examples.jsonl (TrainingLog.kt).

## Building
- Ready APK without Android Studio (Ubuntu): engine/build_engine.sh, then ./build_apk.sh.
  This path compiles with Kotlin 1.9.24 and the old `dx` tool, so avoid Kotlin library
  functions compareBy/nullsFirst/nullsLast/then and Java streams (the build checks this).
- AgentService needs android:foregroundServiceType="specialUse" on Android 14, which the
  API 23 aapt doesn't know. The manifest carries android:priority as a placeholder and
  tools/patch_fgs_type.py rewrites its resource id in the built manifest; build_apk.sh checks it.
- APIs above 23 are called by reflection (startForegroundService, NotificationChannel...).
- Android Studio: open this folder; it uses the same sources and the prebuilt engines.

## The developer
New to Android. Explain steps plainly, give exact commands, and say what to tap.
