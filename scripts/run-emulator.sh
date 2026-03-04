#!/usr/bin/env bash
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "$0")/.." && pwd)"
SDK_ROOT=${SDK_ROOT:-"$ROOT_DIR/android-sdk"}
AVD_HOME=${AVD_HOME:-"$ROOT_DIR/.android/avd"}
AVD_NAME=${AVD_NAME:-Pixel_6_API_34}
BOOT_WAIT=${BOOT_WAIT:-120}
EMU_ARGS=${EMU_ARGS:-"-gpu swiftshader_indirect -no-snapshot -no-boot-anim"}

mkdir -p "$AVD_HOME"
export ANDROID_SDK_ROOT="$SDK_ROOT"
export ANDROID_HOME="$SDK_ROOT"
export ANDROID_AVD_HOME="$AVD_HOME"
export PATH="$SDK_ROOT/emulator:$SDK_ROOT/platform-tools:$SDK_ROOT/cmdline-tools/latest/bin:$PATH"

ADB_BIN="$SDK_ROOT/platform-tools/adb"

EMULATOR_BIN="$SDK_ROOT/emulator/emulator"
if [[ ! -x "$EMULATOR_BIN" ]]; then
  echo "emulator binary not found at $EMULATOR_BIN" >&2
  exit 1
fi

running=$(pgrep -lf "emulator.*@${AVD_NAME}" || true)
if [[ -n "${running}" ]]; then
  echo "AVD ${AVD_NAME} already running"
  exit 0
fi

echo "Starting AVD ${AVD_NAME}..."
EMULATOR_ARGS=(
  -avd "${AVD_NAME}"
  -netdelay none
  -netspeed full
  -no-snapshot-save
  -no-boot-anim
)

if [[ -n "$EMU_ARGS" ]]; then
  # shellcheck disable=SC2206
  extra_args=($EMU_ARGS)
  EMULATOR_ARGS+=("${extra_args[@]}")
fi

"$EMULATOR_BIN" "${EMULATOR_ARGS[@]}" &
emu_pid=$!

# Wait for device to report ready
if [[ -x "$ADB_BIN" ]]; then
  "$ADB_BIN" start-server >/dev/null 2>&1 || true
  echo "Waiting for emulator to boot (${BOOT_WAIT}s timeout)..."
  if command -v timeout >/dev/null 2>&1; then
    timeout "${BOOT_WAIT}" "$ADB_BIN" wait-for-device || {
      echo "Emulator did not become ready in time" >&2
      kill "${emu_pid}" 2>/dev/null || true
      exit 1
    }
  else
    end=$((SECONDS + BOOT_WAIT))
    until "$ADB_BIN" get-state 2>/dev/null | grep -q device; do
      if (( SECONDS >= end )); then
        echo "Emulator did not become ready in time" >&2
        kill "${emu_pid}" 2>/dev/null || true
        exit 1
      fi
      sleep 2
    done
  fi
else
  echo "adb not found; started emulator without readiness check"
fi

echo "Emulator started (PID ${emu_pid})"
