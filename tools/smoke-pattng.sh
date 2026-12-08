#!/usr/bin/env bash
set -euo pipefail

build_dir="$(mktemp -d)"
export ANDROID_AVD_HOME="$build_dir/avd"
mkdir -p "$ANDROID_AVD_HOME"
api="${STORM_ANDROID_API:-29}"
image="system-images;android-$api;${STORM_ANDROID_IMAGE_TAG:-google_apis};x86_64"
name='ligh7ning-pattng'
app='com.ligh7ning.pattngbase'
sdkmanager emulator "$image"
avdmanager create avd --force --name "$name" --package "$image" \
  --device pixel_2 --path "$ANDROID_AVD_HOME/$name.avd" <<< no
sudo chmod a+rw /dev/kvm
renderer="${STORM_ANDROID_GPU:-swiftshader}"
render_flags=(-gpu "$renderer")
# API 35's SwiftShader Vulkan run crashed the host emulator in CI. A guest OpenGL
# retry can be selected without changing the common software-rendering benchmark.
if [[ "$renderer" != swiftshader ]]; then render_flags+=(-feature -Vulkan); fi
"$ANDROID_HOME/emulator/emulator" -avd "$name" -no-window -no-audio -no-boot-anim \
  -no-snapshot -memory 4096 "${render_flags[@]}" >"$build_dir/emulator.log" 2>&1 &
emulator_pid=$!
cleanup() {
  if [[ $? != 0 ]]; then
    timeout 10 adb logcat -b crash -d -t 100 || true
    tail -35 "$build_dir/emulator.log"
  fi
  timeout 5 adb emu kill >/dev/null 2>&1 || true
  kill "$emulator_pid" 2>/dev/null || true
  for _ in {1..5}; do
    if ! kill -0 "$emulator_pid" 2>/dev/null; then break; fi
    sleep 1
  done
  kill -KILL "$emulator_pid" 2>/dev/null || true
  wait "$emulator_pid" 2>/dev/null || true
  rm -rf "$build_dir" || true
}
trap cleanup EXIT
timeout 20 adb start-server
deadline=$((SECONDS + 240))
until [[ "$(timeout 10 adb shell getprop sys.boot_completed 2>/dev/null | tr -d '\r' || true)" == 1 ]]; do
  if ! kill -0 "$emulator_pid" 2>/dev/null || (( SECONDS >= deadline )); then
    echo 'Android did not complete boot.'
    exit 1
  fi
  sleep 3
done
timeout 15 adb shell getprop ro.build.version.sdk | tr -d '\r' | grep -Fx "$api"
timeout 15 adb shell getprop ro.product.cpu.abi | tr -d '\r' | grep -Fx x86_64
if [[ "${STORM_INSTALL_AUDIT:-0}" == 1 ]]; then
  bash tools/smoke-apk-installation.sh "$@"
  exit
fi
if [[ "${STORM_OPEN_SMOKE:-0}" == 1 ]]; then
  timeout --kill-after=10 180 adb install --no-streaming "$1"
  timeout 30 adb shell am start -W -n com.ligh7ning.pattngbase.personal/com.v2ray.ang.ui.mobile.main.MainActivity
  python3 tools/smoke-open-access.py
  exit
fi
if [[ "${STORM_SIGNATURE_NOTIFICATION_ONLY:-0}" == 1 ]]; then
  # Android 10 system_server can start with night changes locked on a fresh emulator.
  # Seed the saved setting before this dedicated test boot, before any entitlement is activated.
  timeout 15 adb shell settings put global device_provisioned 1
  timeout 15 adb shell settings put secure user_setup_complete 1
  timeout 15 adb shell settings put secure ui_night_mode 2
  timeout 20 adb reboot
  timeout 40 adb wait-for-device
  deadline=$((SECONDS + 120))
  until [[ "$(timeout 10 adb shell getprop sys.boot_completed 2>/dev/null | tr -d '\r' || true)" == 1 ]]; do
    if (( SECONDS >= deadline )); then exit 1; fi
    sleep 2
  done
  timeout 15 adb shell cmd uimode night
  timeout 15 adb shell am get-config
fi
if [[ "${STORM_V7_REDEEM_TEST:-0}" == 1 ]]; then
  # Mount a trust store containing the ephemeral staging CA in this disposable API 29 VM.
  timeout 15 adb root
  timeout 30 adb wait-for-device
  timeout 15 adb shell 'mkdir -p /data/local/tmp/ligh7ning-ca && cp /system/etc/security/cacerts/* /data/local/tmp/ligh7ning-ca/'
  timeout 25 adb push "$LIGH7NING_STAGE_CA_FILE" /data/local/tmp/ligh7ning-ca/
  timeout 15 adb shell 'chown root:root /data/local/tmp/ligh7ning-ca/* && chmod 755 /data/local/tmp/ligh7ning-ca && chmod 644 /data/local/tmp/ligh7ning-ca/* && chcon -R u:object_r:system_file:s0 /data/local/tmp/ligh7ning-ca'
  timeout 15 adb shell 'nsenter -t 1 -m -- mount -o bind /data/local/tmp/ligh7ning-ca /system/etc/security/cacerts'
  timeout 15 adb shell "ls /system/etc/security/cacerts/$(basename "$LIGH7NING_STAGE_CA_FILE")"
fi
timeout 15 adb shell wm size 720x1440
timeout 15 adb shell wm density 288
timeout 20 adb shell am start -a android.intent.action.MAIN -c android.intent.category.HOME
for apk in "$@"; do
  timeout 120 adb install "$apk"
done
timeout 30 adb shell am start -n "$app/com.v2ray.ang.ui.mobile.main.MainActivity"
deadline=$((SECONDS + 40))
until timeout 10 adb shell pidof "$app"; do
  if (( SECONDS >= deadline )); then exit 1; fi
  sleep 2
done
timeout 10 adb shell pidof "$app"
package_path="$(timeout 15 adb shell pm path "$app" | tr -d '\r')"
native_dir="${package_path#package:}"
native_dir="${native_dir%/*}/lib/x86_64"
timeout 15 adb shell run-as "$app" /system/bin/toybox setsid "$native_dir/libaether.so" --version | grep -i '^aether '

if [[ "${STORM_V7_REDEEM_TEST:-0}" == 1 ]]; then
  aapt="$ANDROID_HOME/build-tools/37.0.0/aapt2"
  STORM_SIGNATURE_ICON="$("$aapt" dump resources "$1" | awk '$1 == "resource" && $3 == "drawable/ic_stat_ligh7ning" {print $2}')"
  export STORM_SIGNATURE_ICON
  timeout 400 python3 tools/smoke-v7-redeem.py
  exit
fi

if [[ "${STORM_V7_TEST:-0}" == 1 ]]; then
  timeout 740 python3 tools/smoke-signature-v7.py "$1"
  exit
fi

if [[ "${STORM_V5_TEST:-0}" == 1 ]]; then
  timeout 740 python3 tools/smoke-signature-v5.py "$1"
  exit
fi

if [[ "${STORM_SIGNATURE_TEST:-0}" == 1 || "${STORM_HERO_TEST:-0}" == 1 ]]; then
  aapt="$ANDROID_HOME/build-tools/37.0.0/aapt2"
  export STORM_SIGNATURE_ICON
  STORM_SIGNATURE_ICON="$("$aapt" dump resources "$1" | awk '$1 == "resource" && $3 == "drawable/ic_stat_ligh7ning" {print $2}')"
  test -n "$STORM_SIGNATURE_ICON"
fi

if [[ "${STORM_ACCOUNT_TEST:-0}" == 1 ]]; then
  timeout 720 python3 tools/smoke-account.py
  exit
fi

# Network availability is external to the build. Keep the APK even if the live check fails.
if ! timeout 425 python3 tools/smoke-pattng-connection.py; then
  timeout 10 adb logcat -b crash -d -t 100 || true
  if [[ "${STORM_PROFILE_NAME:-LIGH7NING-CI}" == LIGH7NING-CI ]]; then
    timeout 15 adb logcat -d -s "$app" | tail -95 || true
  fi
  echo '::warning::The Aether connection with the sample profile was not verified on this runner.'
fi
