#!/usr/bin/env bash
# Build manual Storm Passage native APK (tanpa Gradle, tanpa WebView):
# aapt2 + javac + d8 + zipalign + apksigner.
#
# Toolchain dicari berurutan:
#   JAVA_HOME / ANDROID_HOME / ANDROID_SDK_ROOT (CI GitHub Actions), atau
#   ~/workspace/tools/jdk dan ~/workspace/tools/android-sdk (lokal).
set -euo pipefail
APP_DIR="$(cd "$(dirname "$0")" && pwd)"

if [ -z "${JAVA_HOME:-}" ] && [ -d "$HOME/workspace/tools/jdk" ]; then
  JAVA_HOME="$HOME/workspace/tools/jdk"
fi
if [ -n "${JAVA_HOME:-}" ]; then
  export JAVA_HOME
  export PATH="$JAVA_HOME/bin:$PATH"
fi

SDK="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-$HOME/workspace/tools/android-sdk}}"
BT="$SDK/build-tools/34.0.0"
ANDROID_JAR="$SDK/platforms/android-34/android.jar"
if [ ! -x "$BT/aapt2" ] || [ ! -f "$ANDROID_JAR" ]; then
  echo "Android SDK build-tools 34.0.0 / platform android-34 tidak ditemukan di: $SDK" >&2
  exit 1
fi

BUILD="$APP_DIR/build"
rm -rf "$BUILD"
mkdir -p "$BUILD/gen" "$BUILD/classes" "$BUILD/dex"

echo "== aapt2 compile =="
"$BT/aapt2" compile --dir "$APP_DIR/res" -o "$BUILD/res.zip"
echo "== aapt2 link =="
"$BT/aapt2" link -o "$BUILD/app-unsigned.apk" -I "$ANDROID_JAR" \
  --manifest "$APP_DIR/AndroidManifest.xml" --java "$BUILD/gen" -A "$APP_DIR/assets" \
  --min-sdk-version 26 --target-sdk-version 34 \
  --version-code 1 --version-name 1.0.0 "$BUILD/res.zip"

echo "== javac =="
# shellcheck disable=SC2046
javac -encoding UTF-8 -source 17 -target 17 -Xlint:-options \
  -classpath "$ANDROID_JAR" -d "$BUILD/classes" \
  $(find "$APP_DIR/src" "$BUILD/gen" -name '*.java')

echo "== d8 =="
# shellcheck disable=SC2046
JAVA_OPTS="-Xmx1024m" "$BT/d8" --min-api 26 --lib "$ANDROID_JAR" \
  --output "$BUILD/dex" $(find "$BUILD/classes" -name '*.class')
(cd "$BUILD/dex" && zip -q -X "$BUILD/app-unsigned.apk" classes.dex)

echo "== zipalign + sign =="
"$BT/zipalign" -f -p 4 "$BUILD/app-unsigned.apk" "$BUILD/app-aligned.apk"
if [ ! -f "$APP_DIR/debug.keystore" ]; then
  keytool -genkeypair -v -keystore "$APP_DIR/debug.keystore" \
    -storepass android -keypass android -alias androiddebugkey \
    -keyalg RSA -keysize 2048 -validity 10000 \
    -dname "CN=Android Debug,O=Storm Passage,C=ID" >/dev/null 2>&1
fi
JAVA_OPTS="-Xmx512m" "$BT/apksigner" sign --ks "$APP_DIR/debug.keystore" \
  --ks-pass pass:android --key-pass pass:android \
  --out "$BUILD/storm-passage.apk" "$BUILD/app-aligned.apk"
JAVA_OPTS="-Xmx512m" "$BT/apksigner" verify --verbose "$BUILD/storm-passage.apk"

if [ -d "$HOME/workspace/your_files" ]; then
  cp "$BUILD/storm-passage.apk" "$HOME/workspace/your_files/storm-passage.apk"
  echo "Disalin ke ~/workspace/your_files/storm-passage.apk"
fi
echo "== selesai =="
ls -lh "$BUILD/storm-passage.apk"
"$BT/aapt2" dump badging "$BUILD/storm-passage.apk" | sed -n '1,8p'
