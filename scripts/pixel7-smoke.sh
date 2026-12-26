#!/usr/bin/env bash
set -euo pipefail

usage() {
  cat <<'USAGE'
Usage:
  scripts/pixel7-smoke.sh <pixel-7-serial> [apk-path]

Installs and launches Phone Integrity only when the target serial is a connected
physical Pixel 7. This script rejects emulators, missing devices, and non-Pixel
7 models so smoke testing does not accidentally run on another device.
USAGE
}

if [[ "${1:-}" == "-h" || "${1:-}" == "--help" ]]; then
  usage
  exit 0
fi

serial="${1:-}"
if [[ -z "$serial" ]]; then
  usage >&2
  exit 2
fi

if [[ "$serial" == emulator-* ]]; then
  echo "Refusing to test on emulator serial: $serial" >&2
  exit 3
fi

if ! command -v adb >/dev/null 2>&1; then
  echo "adb was not found on PATH." >&2
  exit 4
fi

device_line="$(adb devices -l | awk -v serial="$serial" '$1 == serial && $2 == "device" { print }')"
if [[ -z "$device_line" ]]; then
  echo "Serial $serial is not connected and authorized as an adb device." >&2
  echo "Connected devices:" >&2
  adb devices -l >&2
  exit 5
fi

model="$(adb -s "$serial" shell getprop ro.product.model | tr -d '\r')"
device="$(adb -s "$serial" shell getprop ro.product.device | tr -d '\r')"
product="$(adb -s "$serial" shell getprop ro.product.name | tr -d '\r')"

if [[ "$model" != "Pixel 7" || "$device" != "panther" ]]; then
  echo "Refusing to test on non-Pixel 7 target." >&2
  echo "Serial: $serial" >&2
  echo "Model: $model" >&2
  echo "Device: $device" >&2
  echo "Product: $product" >&2
  exit 6
fi

apk="${2:-}"
if [[ -z "$apk" ]]; then
  apk="$(ls -t app/build/outputs/apk/debug/PhoneIntegrity-debug-*.apk 2>/dev/null | head -1 || true)"
fi

if [[ -z "$apk" || ! -f "$apk" ]]; then
  echo "APK not found. Build first with ./gradlew :app:assembleDebug or pass an APK path." >&2
  exit 7
fi

echo "Target Pixel 7 confirmed: $serial ($model / $device / $product)"
echo "Installing: $apk"
adb -s "$serial" install -r "$apk"
echo "Launching dev.alsatianconsulting.phoneintegrity"
adb -s "$serial" shell monkey -p dev.alsatianconsulting.phoneintegrity 1
