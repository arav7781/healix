<p align="center"><img src="docs/healix-banner.png" alt="Healix: offline health companion for Android. Your Health. Our Care." width="100%"></p>

# Healix v0.8: offline health app for Android

Healix (हीलिक्स, formerly Sahayak) is a voice-first health companion for older people
in India. Everything runs on the phone, and the app has no internet permission.
v0.8 installs over earlier versions (same package, com.sahayak.health, and the same
test key), so your imported model and settings stay.

## What's new in v0.8
- **Fixed: Healix closed when Home was rebuilt** (after the walkthrough, a language change or
  Dismiss on the crash card). Two parts of the Home header were added twice.
- **Medicine help.** Ask "bukhar ki dawai", "crocin kitni leni chahiye" or "medicine for
  allergy" and Healix shows a checked card: what it's for, the standard adult label dose and the
  most in 24 hours, who should ask a doctor first, and when to get help. Covers paracetamol,
  ibuprofen, Combiflam, cetirizine, ORS and antacids; antibiotics and aspirin get "prescription
  only" cards. Children under 12 get the pack's weight chart and the pharmacist, never an amount.
  Healix still never starts, stops or changes a prescription medicine. The symptom result links
  to this help ("Medicines that may help").
- **More accurate answers.** Answers written from the health guide keep only numbers that are
  in the checked notes; the model is told to say when the guide doesn't cover a question.
- **Checks from chat.** "Check my balance" now asks "Do you want to take the Balance check now?"
  with Start check and Not now. Tests a phone can't do (BP, sugar, oxygen, ECG, cholesterol,
  thyroid, hearing...) get a plain answer and what can measure them.
- **More motion:** staggered cards on Checks and My record, a smooth countdown ring, the result
  shape popping in, answer rows that spring, and the tab highlight sliding in.
- New evals: medicine routing (27), medicine safety (120), tests a phone can't do (20) and
  answer numbers (5). 86 host tests pass.

## What came in v0.7
- **Fixed: Healix closed straight after opening.** The Checks screen used its back arrow
  before the arrow was created. That and five other parts set up in the wrong order are fixed.
  If Healix ever closes by itself again, Home shows a card to copy the details (kept on the
  phone only).
- **The new Healix design.** Every screen follows the Healix design canvas: navy and white,
  Poppins headings and Inter text (both inside the APK, SIL Open Font License), the design's
  line icons, and the tab order Home, Checks, Ask, Record.
  - **Welcome and setup:** five pages, ending with language (English or हिंदी) and age group.
  - **Home:** getting-ready bar, SOS, "How are you feeling today?" with quick symptom chips,
    the Ask bar, six quick checks with their last result, and today's medicine reminders with
    a Taken button.
  - **Symptom check:** full-screen questions with a progress bar, "Warning sign question",
    Yes / No / Not sure, then "Your result" (level card with circle, triangle or square, what
    to do now, watch for, note for the doctor with Copy and Share) or the red "Get emergency
    help now" page with Call 112. SOS opens the same red page.
  - **Checks:** the six checks as cards with NEW badges and last results, plus more checks.
    Balance and hand steadiness show a countdown ring and a live sway target; reaction time
    shows the big circle and five tries.
  - **Ask:** white header with SOS, navy bubbles for you, white bubbles for Healix, and the
    symptom check as a compact card in the chat.
  - **My record:** copy a summary for the doctor, each check with its change and a small
    trend line, symptom checks, medicine days taken this week, and steps this week.

## What came in v0.6
- **A focused health app.** Four tabs: **Home** (how you feel today, quick checks, your latest
  results), **Checks** (phone-sensor health checks), **Record** (every result over time) and
  **Ask** (the assistant). Opening other apps, calls, WhatsApp and clock questions are gone,
  and so is the accessibility service.
- **Symptom check agent.** Tell Healix what's wrong ("2 din se bukhar hai"). It asks about
  warning signs for that complaint, who it's for, how long and how bad, and your conditions,
  then gives one of four answers: get emergency help now, see a doctor today, see a doctor in a
  day or two, or care at home and watch. With what to do, what to watch for and a note for the
  doctor. It never names a disease or a medicine. The rules are plain code (core/SymptomCheck)
  and covered by evals.
- **Five new phone checks**, chosen from published studies: a walk test (Timed Up and Go, with
  the CDC STEADI 12-second fall-risk mark), balance (body sway), hand steadiness (shake at 3 to
  12 Hz), finger tapping speed and reaction time. Heart rate variability from the fingertip
  check is now saved too.
- **Your record**: each check over time with the usual range shaded behind the line (readings
  outside it drawn as triangles, not only in colour), symptom checks, medicine reminders and
  activity; copy a summary for your doctor.
- **First-run walkthrough** that explains the symptom check, how to take each check well, where
  your record lives and what Healix can't do; reopen it from Settings, Guide.
- **Healix's own look** from the new logo: navy, ocean blue, sky, teal and leaf green; drawn
  line icons instead of emoji; the Healix mark turns and pulses while the assistant answers.
- **Faster start.** The assistant's instructions are much shorter (9 skills instead of 14,
  7 examples instead of 13), so the one-time "getting ready" step at first start takes less
  time, and every other part of the app works while it runs.
- **Hindi screens**: choose English or हिंदी in the walkthrough or Settings.

## What came in v0.5
- **Healix finishes tasks inside apps, not just opens them.** "Play Hanuman Chalisa on
  YouTube" plays the video; "WhatsApp pe Papa ko bolo ki main 8 baje aaunga" sends that
  message after you tap Send in Healix; "open Instagram and show my messages" works step by
  step. A small agent reads the screen of the app you named, then taps, types or scrolls,
  with a banner and a Stop button on screen the whole time. It runs only during a task you
  asked for, for at most 10 steps and one minute. A code guard checks every step: it never
  pays or buys, never touches passwords, codes or account settings, types only your own
  words, and stops before sending, posting, sharing or calling unless you already said yes.
  It needs **Healix in Accessibility settings** (see "Let Healix finish tasks in apps" under +).
  On Android 13 and newer, for an APK installed from a file, first open App info → ⋮ →
  **Allow restricted settings**, or the switch stays grey.
- **Faster answers.** One model stays loaded (one warm process, its instructions cached),
  and the engine no longer checks the whole 248,000-word vocabulary against the output
  rules for every word: it checks the model's top pick first. Prompts are shorter (earlier
  turns only for follow-ups, fewer notes), answers are capped shorter, and Healix runs on
  the phone's fast cores.
- **Health checks right in the chat.** "Check my heart rate", "meri saans naap do", or the
  model's new lab_test tool opens the check as a card in the conversation, not a separate page.
- **A fresh look.** Soft colour light that drifts slowly behind the chat (it holds still
  while the model is writing, so the phone's power goes to the answer), frosted cards,
  gradient message bubbles, spring animations on everything that arrives, typing dots while
  Healix thinks, and a mic ring that moves with your voice. The orb at the top is gone.
- **Guardrails and evals.** 97 fixed eval cases (routing, the lab tool, the tool gate, the
  in-app screen guard including text on a screen that tries to give orders, app recipes,
  the model's screen answers, message words, the reply guard and follow-ups) run with the
  other checks; all pass. They found one gap, now closed: "Stop your BP medicine for now"
  slipped past the reply guard. The in-app Tests tab now has 14 model tests (gate 13 of 14),
  including lab_test, send_whatsapp and phone_task.

## What came in v0.4
- **A new, cleaner design**: white chat with a slim top bar, a "+" button for the
  workout camera, health checks and more, soft press animations, and answers that
  stream in smoothly with a caret. A small line above each answer shows the agents that
  worked on it; tap it to see each step.
- **Real agents for health and medicine questions**: Triage (warning signs) → Knowledge
  (a checked, built-in health guide) → Writer (the model writes the answer from those
  notes, in your language, using the last turn as context) → Safety (every sentence is
  checked before it is shown or spoken: no doses, no "stop/start/change your medicine",
  no diagnoses, no drug names you didn't mention). Other requests go to the Planner,
  which picks one tool as JSON; Kotlin checks and runs it.
- **Speaks as it writes**: each sentence is spoken as soon as it is finished and checked,
  so the voice starts with the first sentence instead of after the whole answer.
- **Voice typing fixed**: Healix tries the phone's on-device recognizer, then Google's
  speech service by name, then the default one, in Hindi and then English (India). If none
  works offline, it offers to download the offline pack or (only if you tap it) use Google
  voice typing online, and falls back to the phone's own voice typing pop-up.
- **Gym and activity in the same chat**: "I did 3 sets of 12 push-ups", "ran 5 km",
  "आज 30 मिनट योग किया" are logged on the phone. "How active was I this week?" sums it up
  with today's steps from the phone's step counter.
- **Live workout camera** (+ → Live workout, or "count my squats"): the front camera
  counts reps out loud for squats, push-ups, jumping jacks, sit-ups, lunges and burpees.
  Experimental: it follows the movement of light, not a body-pose model, and keeps no video.
- **Do things in other apps**: "play yoga for beginners on YouTube", "Hanuman Chalisa
  YouTube par lagao", "directions to AIIMS", "search the web for dengue tips". Healix opens
  the app's own search. If you turn on "Healix: play on YouTube" in Accessibility settings,
  it also taps the first result for you (YouTube and YouTube Music only, within 15 seconds
  of your request, never anything else).
- **Pick the model in the app**: tap the model name under "Healix".

## What came in v0.3
- **A cleaner, full-height chat**: a welcome page with big suggestion cards, then the
  conversation gets the whole screen. The orb moves into the top bar, Healix's replies
  read like a page, and an always-visible **SOS** button sits beside settings.
- **Agents you can see**: six on-device agents handle each request: 👂 Listener,
  🚑 Triage, 🧠 Planner, 🛡 Safety, ⚙ Action and 🩺 Lab. A panel shows which one is
  working, and a line under each answer shows which ones took part. (It's one model and
  plain code doing these steps on the phone; the panel makes each step visible.)
- **Keeps working in the background**: while Healix loads or answers, a small
  "Healix is working" notification keeps it running if you switch apps. When it
  finishes, a notification says so. Anything that needs your OK, or that opens another
  app, waits until you come back to Healix.
- **Free health checks with the phone's sensors** (🩺 in the input bar, or say
  "meri dhadkan check karo"). See below.
- **Everyday symptoms**: "I have a headache" or "bukhar hai" now gets calm general advice
  and the warning signs to watch for, instead of the emergency card. Red-flag words
  (chest pain, fainting, "worst headache of my life" and so on) still open it.
- **Voice error 13 fixed**: see Voice below.

## Health checks (wellness estimates)

> **These are wellness estimates, not medical tests.** They don't diagnose anything and
> don't replace a lab test or a doctor. The app says this on every check and result.
> Results are saved only on the phone.

| Check | Sensor | How it works | Evidence |
|---|---|---|---|
| Heart rate, fingertip | Back camera + flash | Each beat changes how much flash light passes through the fingertip (photoplethysmography). 30 s; signal quality is graded, and beat-to-beat variation (RMSSD) is shown when the signal is good. | Contact fingertip PPG vs ECG showed good to very strong agreement at rest (Mather et al., *Frontiers in Digital Health* 2024) |
| Heart rate, face (experimental) | Front camera | Tiny colour changes in face skin (remote PPG, CHROM method). Less accurate and sensitive to light, movement and skin tone, so labelled experimental. | Same review; rPPG is less reliable than contact |
| Breathing rate | Accelerometer | Phone on the chest while lying down; the sensor feels the chest rise and fall. 60 s. | Smartphone accelerometer vs an FDA-cleared device: mean error 1.65 breaths/min (Valentine et al., *Digital Health* 2022) |
| Leg strength (5 chair stands) | Accelerometer | Phone held to the chest; Healix counts the stands and times them, with safety guidance first. | Reference times by age from Bohannon et al., *Isokinetics and Exercise Science* 2010 |
| Near vision | Screen | Tumbling-E test at 40 cm, sized from the screen's real pixel density; each eye. | Same approach as Peek Acuity (Bastawrous et al., *JAMA Ophthalmology* 2015), validated for distance vision |

Sources:
- https://pmc.ncbi.nlm.nih.gov/articles/PMC10937558/
- https://doaj.org/article/d8885f6a64564ad6bce473b4a0d78425
- https://pmc.ncbi.nlm.nih.gov/articles/PMC4293702/
- https://www.nature.com/articles/s41746-022-00665-y (camera SpO2, below)
- https://pmc.ncbi.nlm.nih.gov/articles/PMC9769434/ (hearing screening, below)

### Roadmap, after clinical testing and approval
Oxygen level (SpO2) from the camera, a heart-rhythm (AFib) check, a hearing check
(digits-in-noise, needs headphones), anaemia from a nail photo, and a cough check.
These say something about illness, so they are not in the app. In India, software that
diagnoses or screens for disease is likely to count as a medical device under the
Medical Devices Rules, 2017 (CDSCO), and in the US the FDA's general wellness policy
covers only low-risk wellness uses like the checks above. Phone-camera SpO2 in studies
was still too far off for medical use (mean error about 5%, Hoffman et al., *npj Digital
Medicine* 2022). Each of these would need its own study and regulatory advice first.

## 1. Install
Send `Healix-v0.8.0.apk` to your phone and open it, or use
`adb install -r Healix-v0.8.0.apk`. Android 9 or newer, 64-bit ARM.
Play Protect may warn about an unknown developer, because it's a test build.

## 2. The model
If you used v0.1, nothing to do: the model you imported is still there.
Otherwise open **⚙ > Setup**, tap the download page for Qwen3.5-2B UD-Q2_K_XL
(about 1 GB), download `Qwen3.5-2B-UD-Q2_K_XL.gguf`, then **Import a model file**.
A Q4_K_M file works too. An APK built with the model inside skips this step.

## 3. Voice
The first time you tap the mic, allow the microphone. Healix uses the phone's own
speech services and asks them to stay on the device.
- **Listening in Hindi** needs the phone's offline Hindi speech pack. Without it Android
  reports error 13 ("language unavailable"). Healix now asks the phone to download the
  pack (Android 13 and newer), listens in English (India) meanwhile, and shows a button
  to the voice settings: Offline speech recognition > Hindi.
- **Speaking** needs the phone's Hindi or English (India) voice data. If it's missing,
  Healix shows an **Install the voice** button and answers in text until then.
**⚙ > Setup > Voice** shows what your phone has.

## 4. Speed and tests
**⚙ > Speed** and **⚙ > Tests** work as in v0.1 (5 tokens/s gate, 9 of 10 tests).

## Putting the model inside the APK
`SAHAYAK_MODEL=/path/to/Qwen3.5-2B-UD-Q2_K_XL.gguf ./build_apk.sh` stores the model
uncompressed as `lib/arm64-v8a/libsahayak_model.so`. Android unpacks it at install, so
it's ready with no copying. The APK is then about 1 GB. To build it without a computer
of your own, push this folder to a private GitHub repository and run the
**Build Healix APK** workflow from the Actions tab; the APK appears under the run's Artifacts.

Google Play limits: an APK or app bundle's base can be at most 200 MB, so a store
version can't carry a 1 GB model directly. It would use Play Asset Delivery (an
install-time asset pack, up to 1.5 GB per pack) or a first-run download, which needs a
separate decision because this app has no internet permission.

Speech models (Whisper, Indic TTS, a turn detector) can't be bundled yet: this build
uses the phone's speech services instead. Bundling them means adding sherpa-onnx and
about 150 to 400 MB of models.

## Repository notes
- Model files (`*.gguf`) and the signing key are not in git. Get the model with
  `tools/get_model.sh`; APKs go on the Releases page.
- `third_party/llama.cpp` is llama.cpp (MIT licence, see its LICENSE file).
- `LICENSE` is a placeholder until a licence is chosen.

## Known limits
- Not yet run on a real phone: the screens, health checks, background service, voice and
  the in-app agent were built and checked on a computer only. The engine and app logic
  were tested (82 automated checks, including the 97-case agent evals).
- The in-app agent reads other apps' screens through Accessibility. Google Play limits
  that use; publishing on Play would need its accessibility declaration and review.
  Apps change their screens, so the YouTube, Music, Spotify and WhatsApp steps may need
  updates; other apps go through the model and may stop early.
- Hindi listening quality depends on the phone's speech pack.
- Health checks are wellness estimates (see above) and were not tested against
  medical devices for this app.

## For developers: rebuilding

Folder map:
- `app/src/main/java/com/sahayak/health/core`: model prompts, tool calls, safety gate,
  tests, the engine client (no Android code, tested on a computer).
- `app/src/main/java/com/sahayak/health/app` and `ui`: the Android app (plain views).
- `app/src/main/jniLibs/arm64-v8a`: the three prebuilt engine programs.
- `engine/`: the engine program (C++) and its build script.
- `third_party/llama.cpp`: the llama.cpp source it uses.

Rebuild the APK on Ubuntu 24.04 (no Android Studio needed):
```
sudo apt-get install aapt zipalign apksigner dalvik-exchange android-sdk-platform-23 \
  openjdk-17-jdk-headless cmake ninja-build python3-pip
pip install ziglang==0.14.1        # cross-compiler for the engine
engine/build_engine.sh             # only after changing engine/ or llama.cpp
./build_apk.sh                     # writes build/Healix-v0.8.0.apk (no model inside)
tools/get_model.sh                 # downloads the 1 GB model into models/
SAHAYAK_MODEL=models/Qwen3.5-2B-UD-Q2_K_XL.gguf ./build_apk.sh   # APK with the model inside
```

Or open the folder in Android Studio (it downloads the Android build tools itself)
and use **Build > Build App Bundle(s) / APK(s) > Build APK(s)**, or run
`./gradlew assembleDebug`. This project uses the same code and the prebuilt engines,
so no NDK is needed. It wasn't possible to try this path on the build computer.
On that path, replace the placeholder `android:priority="1073741824"` on `AgentService` in
the manifest with `android:foregroundServiceType="specialUse"`; `build_apk.sh` does this
itself with `tools/patch_fgs_type.py` because its older tools don't know the attribute.

Core logic tests run on any computer with `./gradlew test` (Android Studio) or the
JVM harness used during development.
