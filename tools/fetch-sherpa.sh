#!/usr/bin/env bash
# Fetch the exact Sherpa-ONNX v2.0.4 Android native libraries and Kotlin API.
# CI runs the same steps.
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
TAG="v2.0.4"
TMP="$(mktemp -d)"
trap 'rm -rf "$TMP"' EXIT

echo "Downloading Sherpa-ONNX ${TAG} Android libraries..."
curl -fL --retry 3 -o "$TMP/sherpa.tar.bz2" \
  "https://github.com/k2-fsa/sherpa-onnx/releases/download/${TAG}/sherpa-onnx-${TAG}-android.tar.bz2"
tar -xjf "$TMP/sherpa.tar.bz2" -C "$TMP"

for abi in arm64-v8a armeabi-v7a; do
  mkdir -p "$ROOT/app/src/main/jniLibs/$abi"
  cp "$TMP"/jniLibs/"$abi"/*.so "$ROOT/app/src/main/jniLibs/$abi"/
done

echo "Downloading Kotlin API ${TAG}..."
DEST="$ROOT/app/src/main/java/com/k2fsa/sherpa/onnx"
mkdir -p "$DEST"
curl -fL --retry 3 -o "$DEST/Tts.kt" \
  "https://raw.githubusercontent.com/k2-fsa/sherpa-onnx/${TAG}/sherpa-onnx/kotlin-api/Tts.kt"

if [ ! -f "$ROOT/gradlew" ]; then
  echo "Downloading the Gradle wrapper scripts..."
  curl -fL --retry 3 -o "$ROOT/gradlew" \
    "https://raw.githubusercontent.com/gradle/gradle/v8.7.0/gradlew"
  curl -fL --retry 3 -o "$ROOT/gradlew.bat" \
    "https://raw.githubusercontent.com/gradle/gradle/v8.7.0/gradlew.bat"
  chmod +x "$ROOT/gradlew"
fi

if [ ! -f "$ROOT/gradle/wrapper/gradle-wrapper.jar" ]; then
  echo "Downloading the Gradle wrapper jar..."
  curl -fL --retry 3 -o "$ROOT/gradle/wrapper/gradle-wrapper.jar" \
    "https://raw.githubusercontent.com/gradle/gradle/v8.7.0/gradle/wrapper/gradle-wrapper.jar"
  chmod +x "$ROOT/gradlew"
fi

echo "Done."
