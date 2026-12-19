#!/data/data/com.termux/files/usr/bin/sh
set -eu
ROOT="$(CDPATH= cd -- "$(dirname -- "$0")" && pwd)"
ANDROID_JAR="/mnt/termux300/termux/home/LinuxShared/GradleAndroidBuildSmokeTest-20261216/sdk-overlay/platforms/android-37.2-ext24/android.jar"
OUT="$ROOT/build"
CLASSES="$OUT/classes"
DEX="$OUT/dex"
APK="$OUT/antigem-security-bridge-unsigned.apk"
ALIGNED="$OUT/antigem-security-bridge-aligned.apk"
FINAL="$OUT/antigem-security-bridge-debug.apk"
for tool in javac d8 aapt2 zip zipalign apksigner; do command -v "$tool" >/dev/null 2>&1 || { echo "MISSING_TOOL:$tool"; exit 2; }; done
[ -f "$ANDROID_JAR" ] || { echo "MISSING_ANDROID_JAR:$ANDROID_JAR"; exit 2; }
[ -f "$HOME/.android/debug.keystore" ] || { echo "MISSING_DEBUG_KEYSTORE"; exit 2; }
rm -rf "$CLASSES" "$DEX"
mkdir -p "$CLASSES" "$DEX"
find "$ROOT/src/main/java" -name '*.java' > "$OUT/java-sources.txt"
javac -source 8 -target 8 -bootclasspath "$ANDROID_JAR" -d "$CLASSES" @"$OUT/java-sources.txt"
jar cf "$OUT/classes.jar" -C "$CLASSES" .
d8 --min-api 30 --lib "$ANDROID_JAR" --output "$DEX" "$OUT/classes.jar"
aapt2 link -o "$APK" --manifest "$ROOT/src/main/AndroidManifest.xml" -I "$ANDROID_JAR" --min-sdk-version 30 --target-sdk-version 35 --version-code 1 --version-name 0.1.0
(cd "$DEX" && zip -q -j "$APK" classes.dex)
zipalign -f 4 "$APK" "$ALIGNED"
apksigner sign --ks "$HOME/.android/debug.keystore" --ks-key-alias androiddebugkey --ks-pass pass:android --key-pass pass:android --out "$FINAL" "$ALIGNED"
apksigner verify --verbose --print-certs "$FINAL"
echo "BUILD_OK:$FINAL"
