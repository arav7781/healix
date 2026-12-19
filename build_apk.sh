#!/bin/sh
# Builds app-debug.apk WITHOUT Android Studio or the Google SDK downloads.
# Used where Google's Android download site can't be reached. Tools (Ubuntu 24.04):
#   sudo apt-get install aapt zipalign apksigner dalvik-exchange android-sdk-platform-23 openjdk-17-jdk-headless
# The Kotlin 1.9.24 compiler jars come from Maven Central (checked by SHA-256).
# The engine programs must already be in app/src/main/jniLibs (engine/build_engine.sh).
# Optional: SAHAYAK_MODEL=/path/to/Qwen3.5-2B-UD-Q2_K_XL.gguf builds the model into the APK
# (as lib/arm64-v8a/libsahayak_model.so, so Android unpacks it at install time; no download, no copy).
# Output: build/app-debug.apk
set -eu
HERE=$(cd "$(dirname "$0")" && pwd)
B="$HERE/build"
JARS="${SAHAYAK_JARS:-$HOME/.cache/sahayak-build-jars}"
ANDROID_JAR="${ANDROID_JAR:-/usr/lib/android-sdk/platforms/android-23/android.jar}"
VERSION_CODE=8
VERSION_NAME=0.7.0
MODEL="${SAHAYAK_MODEL:-}"
PKG=com.sahayak.health

mkdir -p "$JARS"
fetch() { # path sha256
  f="$JARS/$(basename "$1")"
  [ -f "$f" ] || curl -sfL -o "$f" "https://repo1.maven.org/maven2/$1"
  echo "$2  $f" | sha256sum -c --quiet - || { echo "checksum mismatch: $f"; rm -f "$f"; exit 1; }
}
fetch org/jetbrains/kotlin/kotlin-compiler-embeddable/1.9.24/kotlin-compiler-embeddable-1.9.24.jar e71ff19e6b141ab85a9328fd010941531a302543026bd4244c95adc208d501f6
fetch org/jetbrains/kotlin/kotlin-stdlib/1.9.24/kotlin-stdlib-1.9.24.jar 858b902696da9cf585ab9d98ffc1c2712269828354dfe9107e3711b084a36468
fetch org/jetbrains/kotlin/kotlin-script-runtime/1.9.24/kotlin-script-runtime-1.9.24.jar 314c7d308fe750654365bac6144780613c9169cf3d9e1dafbab91cf80bdc357c
fetch org/jetbrains/kotlin/kotlin-reflect/1.6.10/kotlin-reflect-1.6.10.jar 3277ac102ae17aad10a55abec75ff5696c8d109790396434b496e75087854203
fetch org/jetbrains/kotlin/kotlin-daemon-embeddable/1.9.24/kotlin-daemon-embeddable-1.9.24.jar 177bc8b2a4076dcce7878ad0d8fd07163af3178e3fa90ee63d4f733bb47bfdc9
fetch org/jetbrains/intellij/deps/trove4j/1.0.20200330/trove4j-1.0.20200330.jar c5fd725bffab51846bf3c77db1383c60aaaebfe1b7fe2f00d23fe1b7df0a439d
fetch org/jetbrains/annotations/13.0/annotations-13.0.jar ace2a10dc8e2d5fd34925ecac03e4988b2c0f851650c94b8cef49ba1bd111478
STDLIB="$JARS/kotlin-stdlib-1.9.24.jar"
KCP="$JARS/kotlin-compiler-embeddable-1.9.24.jar:$STDLIB:$JARS/kotlin-script-runtime-1.9.24.jar:$JARS/kotlin-reflect-1.6.10.jar:$JARS/kotlin-daemon-embeddable-1.9.24.jar:$JARS/trove4j-1.0.20200330.jar:$JARS/annotations-13.0.jar"

rm -rf "$B" && mkdir -p "$B/classes" "$B/stdlib" "$B/apk"

echo "1/6 Compiling Kotlin"
find "$HERE/app/src/main/java" -name '*.kt' > "$B/sources.txt"
java -cp "$KCP" org.jetbrains.kotlin.cli.jvm.K2JVMCompiler \
  -no-jdk -no-stdlib -no-reflect -jvm-target 1.8 \
  -Xlambdas=class -Xsam-conversions=class -Xno-param-assertions -Xno-call-assertions -Xno-receiver-assertions \
  -classpath "$ANDROID_JAR:$STDLIB" -d "$B/classes" @"$B/sources.txt"

echo "2/6 Checking the compiled code works on Android (no invokedynamic)"
python3 "$HERE/tools/check_classes.py" "$B/classes"
# These few Kotlin library functions need Java features Android lacks; make sure the app doesn't call them.
if grep -rlq 'kotlin/comparisons/ComparisonsKt__ComparisonsKt\|kotlin/streams/jdk8' "$B/classes"; then
  echo "The app calls a Kotlin library function that does not work with this build (compareBy, nullsFirst, streams)."; exit 1
fi

echo "3/6 Converting to Android's format (dex)"
(cd "$B/stdlib" && unzip -q "$STDLIB" -x 'META-INF/*')
dalvik-exchange --dex --min-sdk-version=26 --output="$B/apk/classes.dex" "$B/classes" "$B/stdlib"

echo "4/6 Packaging the manifest and resources"
sed "s|<manifest xmlns:android=\"http://schemas.android.com/apk/res/android\">|<manifest xmlns:android=\"http://schemas.android.com/apk/res/android\" package=\"$PKG\" android:versionCode=\"$VERSION_CODE\" android:versionName=\"$VERSION_NAME\">|" \
  "$HERE/app/src/main/AndroidManifest.xml" > "$B/AndroidManifest.xml"
grep -q 'uses-permission[^>]*android.permission.INTERNET"' "$B/AndroidManifest.xml" && { echo "INTERNET permission found: refusing to build"; exit 1; }
rm -rf "$B/assets"; mkdir -p "$B/assets"
# Fonts from the design (Poppins, Inter; SIL Open Font License).
[ -d "$HERE/app/src/main/assets" ] && cp -r "$HERE/app/src/main/assets/." "$B/assets/"
if [ -n "$MODEL" ]; then
  [ -f "$MODEL" ] || { echo "SAHAYAK_MODEL file not found: $MODEL"; exit 1; }
  head -c 4 "$MODEL" | grep -q GGUF || { echo "SAHAYAK_MODEL is not a GGUF file"; exit 1; }
  MODEL=$(readlink -f "$MODEL")
  basename "$MODEL" > "$B/assets/bundled-model.txt"
fi
echo "Healix $VERSION_NAME" > "$B/assets/version.txt"
aapt package -f -M "$B/AndroidManifest.xml" -S "$HERE/app/src/main/res" -A "$B/assets" -I "$ANDROID_JAR" \
  --min-sdk-version 28 --target-sdk-version 34 -F "$B/unsigned.apk"
# Android 14 needs foregroundServiceType on the background service; see tools/patch_fgs_type.py.
rm -rf "$B/mf"; mkdir -p "$B/mf"
(cd "$B/mf" && unzip -q "$B/unsigned.apk" AndroidManifest.xml)
python3 "$HERE/tools/patch_fgs_type.py" "$B/mf/AndroidManifest.xml"
(cd "$B/mf" && aapt remove "$B/unsigned.apk" AndroidManifest.xml && aapt add "$B/unsigned.apk" AndroidManifest.xml >/dev/null)
aapt dump xmltree "$B/unsigned.apk" AndroidManifest.xml | grep -q '(0x01010599)=(type 0x1[01])0x40000000' \
  || { echo "foregroundServiceType patch did not take"; exit 1; }

echo "5/6 Adding code and the engine programs"
mkdir -p "$B/apk/lib/arm64-v8a"
cp "$HERE"/app/src/main/jniLibs/arm64-v8a/*.so "$B/apk/lib/arm64-v8a/"
rm -f "$B/apk/lib/arm64-v8a/libsahayak_model.so"
(cd "$B/apk" && aapt add "$B/unsigned.apk" classes.dex lib/arm64-v8a/*.so >/dev/null)
if [ -n "$MODEL" ]; then
  echo "   adding the model: $(basename "$MODEL") ($(du -h "$MODEL" | cut -f1)), stored uncompressed"
  ln -sf "$MODEL" "$B/apk/lib/arm64-v8a/libsahayak_model.so"
  (cd "$B/apk" && aapt add -0 so "$B/unsigned.apk" lib/arm64-v8a/libsahayak_model.so >/dev/null)
  rm -f "$B/apk/lib/arm64-v8a/libsahayak_model.so"
fi
python3 "$HERE/tools/repack_zip.py" "$B/unsigned.apk" "$B/repacked.apk"
zipalign -f -p 4 "$B/repacked.apk" "$B/aligned.apk"

echo "6/6 Signing with a debug key"
KS="${SAHAYAK_KEYSTORE:-$HERE/debug.keystore}"
if [ ! -f "$KS" ]; then
  keytool -genkeypair -keystore "$KS" -storepass android -keypass android -alias sahayakdebug \
    -keyalg RSA -keysize 2048 -validity 10000 -dname "CN=Sahayak Debug" >/dev/null 2>&1
fi
apksigner sign --ks "$KS" --ks-pass pass:android --key-pass pass:android --ks-key-alias sahayakdebug \
  --v1-signing-enabled true --v2-signing-enabled true --v3-signing-enabled true \
  --out "$B/app-debug.apk" "$B/aligned.apk"
apksigner verify "$B/app-debug.apk"
cp "$B/app-debug.apk" "$B/Healix-v$VERSION_NAME.apk"
echo "Built $B/app-debug.apk and $B/Healix-v$VERSION_NAME.apk ($(du -h "$B/app-debug.apk" | cut -f1))"
