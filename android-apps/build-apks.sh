#!/usr/bin/env bash
set -euo pipefail

ROOT="$(cd "$(dirname "$0")" && pwd)"
OUT_DIR="${OUT_DIR:-$ROOT/out}"
mkdir -p "$OUT_DIR"

# Locate JDK & Android SDK tools
if [ -z "${JAVA_HOME:-}" ]; then
  JAVAC_BIN="$(command -v javac)"
  JAVA_HOME="$(dirname "$(dirname "$JAVAC_BIN")")"
fi
JDK_BIN="$JAVA_HOME/bin"

ANDROID_SDK_ROOT="${ANDROID_SDK_ROOT:-${ANDROID_HOME:-}}"
if [ -z "$ANDROID_SDK_ROOT" ]; then
  echo "ERROR: ANDROID_SDK_ROOT / ANDROID_HOME is not set." >&2
  exit 1
fi

BT_DIR="$(find "$ANDROID_SDK_ROOT/build-tools" -mindepth 1 -maxdepth 1 -type d | sort -V | tail -n 1)"
ANDROID_JAR="$(find "$ANDROID_SDK_ROOT/platforms" -maxdepth 2 -name android.jar | sort -V | tail -n 1)"

if [ -z "$BT_DIR" ] || [ -z "$ANDROID_JAR" ]; then
  echo "ERROR: Missing build-tools or platforms/*/android.jar in $ANDROID_SDK_ROOT" >&2
  exit 1
fi

echo "Using build-tools: $BT_DIR"
echo "Using android.jar: $ANDROID_JAR"

# Ephemeral signing keystore (never committed to Git)
KS_PATH="${KEYSTORE_PATH:-$ROOT/.tmp_tvoptimizer.jks}"
KS_ALIAS="${KEYSTORE_ALIAS:-tvoptimizer}"
KS_PASS="${KEYSTORE_PASS:-tvoptimizer2026}"
GENERATED_KS=0
if [ ! -f "$KS_PATH" ]; then
  "$JDK_BIN/keytool" -genkeypair -noprompt \
    -keystore "$KS_PATH" \
    -alias "$KS_ALIAS" \
    -keyalg RSA -keysize 2048 -validity 10000 \
    -storepass "$KS_PASS" -keypass "$KS_PASS" \
    -dname "CN=TVOptimizer, O=OpenSource, C=CN"
  GENERATED_KS=1
fi

cleanup() {
  rm -rf "$ROOT/.build"
  if [ "$GENERATED_KS" -eq 1 ] && [ -z "${KEYSTORE_PATH:-}" ]; then
    rm -f "$KS_PATH"
  fi
}
trap cleanup EXIT

build_apk() {
  local app_dir="$1"
  local apk_name="$2"
  local build="$ROOT/.build/$apk_name"
  rm -rf "$build"
  mkdir -p "$build/gen" "$build/classes" "$build/dex"

  echo "=== Building $apk_name ==="
  "$BT_DIR/aapt2" compile --dir "$app_dir/res" -o "$build/res_compiled.zip"
  "$BT_DIR/aapt2" link \
    -I "$ANDROID_JAR" \
    --manifest "$app_dir/AndroidManifest.xml" \
    --java "$build/gen" \
    -o "$build/unsigned.apk" \
    "$build/res_compiled.zip"

  mapfile -t java_files < <(find "$app_dir/src" "$build/gen" -name '*.java')
  "$JDK_BIN/javac" -encoding UTF-8 --release 8 -cp "$ANDROID_JAR" -d "$build/classes" "${java_files[@]}"

  mapfile -t class_files < <(find "$build/classes" -name '*.class')
  "$JDK_BIN/java" -cp "$BT_DIR/lib/d8.jar" com.android.tools.r8.D8 \
    --min-api 21 --lib "$ANDROID_JAR" --output "$build/dex" "${class_files[@]}"

  cp "$build/unsigned.apk" "$build/with_dex.apk"
  (cd "$build/dex" && "$JDK_BIN/jar" -uf "$build/with_dex.apk" classes.dex)

  "$BT_DIR/zipalign" -f -p 4 "$build/with_dex.apk" "$build/aligned.apk"
  "$JDK_BIN/java" -jar "$BT_DIR/lib/apksigner.jar" sign \
    --ks "$KS_PATH" --ks-key-alias "$KS_ALIAS" --ks-pass "pass:$KS_PASS" --key-pass "pass:$KS_PASS" \
    --out "$OUT_DIR/$apk_name" "$build/aligned.apk"
  "$JDK_BIN/java" -jar "$BT_DIR/lib/apksigner.jar" verify "$OUT_DIR/$apk_name"
  echo "BUILT_OK: $OUT_DIR/$apk_name"
}

build_apk "$ROOT/tv-cleaner" "TvCleaner.apk"
build_apk "$ROOT/mytv-live-updater" "MytvLiveUpdater.apk"
