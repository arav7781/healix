<p align="center"><img src="docs/healix-logo.png" width="220" alt="Healix logo"></p>

# Healix v0.2: offline AI health companion for Android

Healix (हीलिक्स, formerly Sahayak) is a voice-first health companion for older people
in India. Everything runs on the phone, and the app has no internet permission.
v0.2 installs over v0.1 (same package, com.sahayak.health, and the same test key),
so your imported model and settings stay.

## What's new in v0.2
- **Voice**: tap the mic and speak in Hindi, Hinglish or English. Healix answers aloud
  (Hindi voice for Hindi, Indian English otherwise). In hands-free mode it listens again
  after asking you something, so you can just say "haan" or "nahi".
- **New home screen**: an animated orb shows loading, listening, thinking and speaking;
  replies stream word by word in a chat sheet; quick buttons for common asks.
  Model details are hidden (Settings > Show model details turns them back on).
- **Alarms fixed**: the time comes from your words, worked out in code. "At 8:58" said
  at 8:57 PM now means 8:58 PM tonight. If you don't say "every day" or "once", the card
  asks you. Relative times ("in 10 minutes", "30 मिनट बाद") ring once.
- **Calls fixed**: "mom", "mummy", "मम्मी", "papa" and similar words find the contact
  saved as Mom, Mummy, Maa and so on, and names match across Hindi and English spelling
  ("aadi" finds Aadi). One match shows a "Call Aadi?" card; several show a pick list.
- **Emergency**: "main gir gaya hoon" and similar now go to the emergency card.
- **Instant answers**: "kitne baje hain?" and "aaj kya tarikh hai?" answer at once.
- **Faster start**: the app saves its prepared prompt to a file, so after the first run
  the first answer doesn't wait for it, and loading shows a percentage.
- **Model inside the APK (optional)**: a build can carry the model, so nothing needs
  importing. See "Putting the model inside the APK" below.

## 1. Install
Send `Healix-v0.2.0.apk` to your phone and open it, or use
`adb install -r Healix-v0.2.0.apk`. Android 9 or newer, 64-bit ARM.
Play Protect may warn about an unknown developer, because it's a test build.

## 2. The model
If you used v0.1, nothing to do: the model you imported is still there.
Otherwise open **⚙ > Setup**, tap the download page for Qwen3.5-2B UD-Q2_K_XL
(about 1 GB), download `Qwen3.5-2B-UD-Q2_K_XL.gguf`, then **Import a model file**.
A Q4_K_M file works too. An APK built with the model inside skips this step.

## 3. Voice
The first time you tap the mic, allow the microphone. Healix uses the phone's own
speech services and asks them to stay on the device:
- For offline Hindi listening, install the offline speech pack: Settings > Google >
  Search, Assistant and Voice > Voice > Offline speech recognition > Hindi.
- For the Hindi voice: Settings > Accessibility > Text-to-speech > Install voice data >
  Hindi (India). **⚙ > Setup > Voice** shows what your phone has.
Without those packs some phones send speech to Google's servers. Healix itself never does.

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
- Not yet run on a real phone: the screens, voice and orb were built and checked on a
  computer only. The engine and app logic were tested (35 automated checks).
- Android may stop the engine if Healix sits in the background; keep it on screen.
- Hindi listening quality depends on the phone's speech pack.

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
./build_apk.sh                     # writes build/Healix-v0.2.0.apk (no model inside)
tools/get_model.sh                 # downloads the 1 GB model into models/
SAHAYAK_MODEL=models/Qwen3.5-2B-UD-Q2_K_XL.gguf ./build_apk.sh   # APK with the model inside
```

Or open the folder in Android Studio (it downloads the Android build tools itself)
and use **Build > Build App Bundle(s) / APK(s) > Build APK(s)**, or run
`./gradlew assembleDebug`. This project uses the same code and the prebuilt engines,
so no NDK is needed. It wasn't possible to try this path on the build computer.

Core logic tests run on any computer with `./gradlew test` (Android Studio) or the
JVM harness used during development.
