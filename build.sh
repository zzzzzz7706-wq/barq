#!/usr/bin/env bash
set -euo pipefail

PROJECT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
cd "$PROJECT_DIR"

BUILD_DIR="$PROJECT_DIR/build"
TOOLS_DIR="$PROJECT_DIR/tools"
mkdir -p "$BUILD_DIR/compiled_res" "$BUILD_DIR/gen" "$BUILD_DIR/classes" "$BUILD_DIR/dex" "$TOOLS_DIR"

echo "==> [1/6] Locating Android SDK platform (android.jar) & Kotlin stdlib..."

ANDROID_JAR=""
for candidate in \
  "$TOOLS_DIR/android-34.jar" \
  "$TOOLS_DIR/android.jar" \
  "${PREFIX:-/usr}/share/aapt/android.jar" \
  "${PREFIX:-/usr}/share/java/android.jar"; do
  if [[ -f "$candidate" ]]; then
    ANDROID_JAR="$candidate"
    break
  fi
done

if [[ -z "$ANDROID_JAR" ]]; then
  echo "    Downloading Android API 34 platform stub (android-34.jar)..."
  curl -fL --retry 3 \
    "https://raw.githubusercontent.com/Sable/android-platforms/master/android-34/android.jar" \
    -o "$TOOLS_DIR/android-34.jar"
  ANDROID_JAR="$TOOLS_DIR/android-34.jar"
fi
echo "    Using ANDROID_JAR: $ANDROID_JAR"

KOTLIN_STDLIB=""
for candidate in \
  "${PREFIX:-/usr}/opt/kotlin/lib/kotlin-stdlib.jar" \
  "${PREFIX:-/usr}/share/kotlin/lib/kotlin-stdlib.jar"; do
  if [[ -f "$candidate" ]]; then
    KOTLIN_STDLIB="$candidate"
    break
  fi
done

if [[ -z "$KOTLIN_STDLIB" ]]; then
  KOTLIN_STDLIB="$(find "${PREFIX:-/usr}" -name "kotlin-stdlib.jar" 2>/dev/null | head -n 1 || true)"
fi

if [[ -z "$KOTLIN_STDLIB" || ! -f "$KOTLIN_STDLIB" ]]; then
  echo "ERROR: kotlin-stdlib.jar not found! Make sure 'kotlin' package is installed." >&2
  exit 1
fi
echo "    Using KOTLIN_STDLIB: $KOTLIN_STDLIB"

echo "==> [2/6] Compiling & linking Android resources (aapt2)..."
rm -rf "$BUILD_DIR/compiled_res"/* "$BUILD_DIR/gen"/* "$BUILD_DIR/classes"/* "$BUILD_DIR/dex"/*
rm -f "$BUILD_DIR/barq-res.apk" "$BUILD_DIR/barq-unaligned.apk" "$BUILD_DIR/barq-aligned.apk" "$BUILD_DIR/barq.apk"

aapt2 compile --dir "$PROJECT_DIR/res" -o "$BUILD_DIR/compiled_res/resources.zip"

aapt2 link \
  -I "$ANDROID_JAR" \
  --manifest "$PROJECT_DIR/AndroidManifest.xml" \
  --java "$BUILD_DIR/gen" \
  --auto-add-overlay \
  -o "$BUILD_DIR/barq-res.apk" \
  "$BUILD_DIR/compiled_res/resources.zip"

echo "==> [3/6] Compiling R.java & Kotlin sources (javac + kotlinc)..."
javac -source 11 -target 11 \
  -classpath "$ANDROID_JAR" \
  -d "$BUILD_DIR/classes" \
  $(find "$BUILD_DIR/gen" -name "*.java")

kotlinc \
  "$PROJECT_DIR"/src/com/barq/speedmeter/*.kt \
  -classpath "$ANDROID_JAR:$BUILD_DIR/classes" \
  -jvm-target 11 \
  -no-reflect \
  -d "$BUILD_DIR/classes"

jar cf "$BUILD_DIR/app-classes.jar" -C "$BUILD_DIR/classes" .

echo "==> [4/6] Compiling bytecode to DEX (d8)..."
d8 \
  --release \
  --min-api 26 \
  --lib "$ANDROID_JAR" \
  --output "$BUILD_DIR/dex" \
  "$BUILD_DIR/app-classes.jar" \
  "$KOTLIN_STDLIB"

echo "==> [5/6] Packaging & 4-byte aligning APK..."
cp "$BUILD_DIR/barq-res.apk" "$BUILD_DIR/barq-unaligned.apk"
zip -q -j "$BUILD_DIR/barq-unaligned.apk" "$BUILD_DIR/dex"/*.dex

if command -v zipalign >/dev/null 2>&1; then
  zipalign -p -f 4 "$BUILD_DIR/barq-unaligned.apk" "$BUILD_DIR/barq-aligned.apk"
else
  mkdir -p "$TOOLS_DIR/aligner_cls"
  javac -source 11 -target 11 -d "$TOOLS_DIR/aligner_cls" "$TOOLS_DIR/ZipAlign4.java"
  java -cp "$TOOLS_DIR/aligner_cls" ZipAlign4 "$BUILD_DIR/barq-unaligned.apk" "$BUILD_DIR/barq-aligned.apk"
fi

echo "==> [6/6] Signing APK (apksigner)..."
KEYSTORE="$TOOLS_DIR/barq-release.jks"
if [[ ! -f "$KEYSTORE" ]]; then
  keytool -genkeypair \
    -v \
    -keystore "$KEYSTORE" \
    -alias barqkey \
    -keyalg RSA \
    -keysize 2048 \
    -validity 10000 \
    -storepass barq1234 \
    -keypass barq1234 \
    -dname "CN=Barq Speed Meter, OU=Mobile, O=Barq, L=Riyadh, S=Riyadh, C=SA"
fi

apksigner sign \
  --ks "$KEYSTORE" \
  --ks-key-alias barqkey \
  --ks-pass pass:barq1234 \
  --key-pass pass:barq1234 \
  --v1-signing-enabled true \
  --v2-signing-enabled true \
  --v3-signing-enabled true \
  --out "$BUILD_DIR/barq.apk" \
  "$BUILD_DIR/barq-aligned.apk"

apksigner verify "$BUILD_DIR/barq.apk"

APK_SIZE="$(du -h "$BUILD_DIR/barq.apk" | cut -f1)"
echo "=================================================="
echo " SUCCESS! Built signed APK: $BUILD_DIR/barq.apk ($APK_SIZE)"
echo "=================================================="
