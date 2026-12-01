#!/usr/bin/env bash
set -euo pipefail

build_dir="$(mktemp -d)"
export ANDROID_AVD_HOME="$build_dir/avd"
mkdir -p "$ANDROID_AVD_HOME"
image='system-images;android-29;google_apis;x86_64'
name='ligh7ning-pattng'
app='com.ligh7ning.pattngbase'
sdkmanager emulator "$image"
avdmanager create avd --force --name "$name" --package "$image" \
  --device pixel_2 --path "$ANDROID_AVD_HOME/$name.avd" <<< no
sudo chmod a+rw /dev/kvm
"$ANDROID_HOME/emulator/emulator" -avd "$name" -no-window -no-audio -no-boot-anim \
  -no-snapshot -gpu swiftshader >"$build_dir/emulator.log" 2>&1 &
emulator_pid=$!
cleanup() {
  if [[ $? != 0 ]]; then
    adb logcat -b crash -d -t 100 || true
    tail -35 "$build_dir/emulator.log"
  fi
  adb emu kill >/dev/null 2>&1 || true
  kill "$emulator_pid" 2>/dev/null || true
  wait "$emulator_pid" 2>/dev/null || true
  rm -rf "$build_dir" || true
}
trap cleanup EXIT
adb start-server
deadline=$((SECONDS + 240))
until [[ "$(adb shell getprop sys.boot_completed 2>/dev/null | tr -d '\r' || true)" == 1 ]]; do
  if ! kill -0 "$emulator_pid" 2>/dev/null || (( SECONDS >= deadline )); then
    echo 'Android did not complete boot.'
    exit 1
  fi
  sleep 3
done
adb shell getprop ro.build.version.sdk | tr -d '\r' | grep -Fx 29
adb shell getprop ro.product.cpu.abi | tr -d '\r' | grep -Fx x86_64
adb shell wm size 720x1440
adb shell wm density 288
for apk in "$@"; do
  adb install "$apk"
done
adb shell am start -n "$app/com.v2ray.ang.ui.mobile.main.MainActivity"
deadline=$((SECONDS + 40))
until adb shell pidof "$app"; do
  if (( SECONDS >= deadline )); then exit 1; fi
  sleep 2
done
adb shell pidof "$app"
package_path="$(adb shell pm path "$app" | tr -d '\r')"
native_dir="${package_path#package:}"
native_dir="${native_dir%/*}/lib/x86_64"
adb shell run-as "$app" /system/bin/toybox setsid "$native_dir/libaether.so" --version | grep -i '^aether '

# Network availability is external to the build. Keep the APK even if the live check fails.
if ! timeout 300 python3 tools/smoke-pattng-connection.py; then
  adb logcat -b crash -d -t 100 || true
  timeout 15 adb logcat -d -s "$app" | tail -95 || true
  echo '::warning::The Aether connection with the sample profile was not verified on this runner.'
fi
