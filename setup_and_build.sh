#!/usr/bin/env bash
set -euo pipefail

cd /data/user/0/com.agy/files/barq

echo "=== [Step A] Recovering any interrupted dpkg state ==="
dpkg --configure -a || true

echo "=== [Step B] Installing lightweight Kotlin + Android APK toolchain (no duplicate JDK) ==="
pkg install openjdk-21 kotlin aapt2 d8 apksigner zip

echo "=== [Step C] Ensuring Android API 34 stub jar (resuming partial download) ==="
mkdir -p tools
if [[ -f tools/android-34.jar ]]; then
  CUR_SIZE=$(wc -c < tools/android-34.jar)
else
  CUR_SIZE=0
fi

# Expected size of Sable android-34/android.jar is ~26,353,517 bytes
if [[ "$CUR_SIZE" -lt 26000000 ]]; then
  curl -C - -fL --retry 5 \
    "https://raw.githubusercontent.com/Sable/android-platforms/master/android-34/android.jar" \
    -o tools/android-34.jar
fi

# Verify valid zip header/archive
unzip -tq tools/android-34.jar >/dev/null

echo "=== [Step D] Building & Signing barq.apk ==="
bash build.sh

echo "=== [Step E] Copying signed APK to Shared Downloads ==="
if [[ -d /storage/emulated/0/Download ]]; then
  cp -f build/barq.apk /storage/emulated/0/Download/barq.apk
  echo "Copied to: /storage/emulated/0/Download/barq.apk"
fi

ls -lh build/barq.apk
