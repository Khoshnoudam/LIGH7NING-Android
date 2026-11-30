#!/usr/bin/env bash
set -euo pipefail

image='system-images;android-24;google_apis;x86_64'
name='ligh7ning-install'
log="$(mktemp)"
export ANDROID_AVD_HOME="$(mktemp -d)"
sdkmanager emulator "$image"
avdmanager create avd --force --name "$name" --package "$image" \
  --device pixel_2 --path "$ANDROID_AVD_HOME/$name.avd" <<< no
"$ANDROID_HOME/emulator/emulator" -list-avds | grep -Fx "$name"
sudo chmod a+rw /dev/kvm
"$ANDROID_HOME/emulator/emulator" -avd "$name" -no-window -no-audio -no-boot-anim \
  -no-snapshot -gpu swiftshader >"$log" 2>&1 &
emulator_pid=$!
cleanup() {
  if [[ $? != 0 ]]; then tail -80 "$log"; fi
  adb emu kill >/dev/null 2>&1 || kill "$emulator_pid" 2>/dev/null || true
}
trap cleanup EXIT
adb start-server
deadline=$((SECONDS + 240))
until [[ "$(adb shell getprop sys.boot_completed 2>/dev/null | tr -d '\r' || true)" == 1 ]]; do
  if ! kill -0 "$emulator_pid" 2>/dev/null || (( SECONDS >= deadline )); then
    echo "The Android emulator did not complete boot."
    exit 1
  fi
  sleep 3
done
sdk=$(adb shell getprop ro.build.version.sdk | tr -d '\r')
echo "Android API: $sdk"
test "$sdk" = 24
adb shell getprop ro.product.cpu.abi
adb install "$1"
adb shell am start -W -n com.ligh7ning.vpn/.MainActivity | tee /dev/stderr | grep '^Status: ok'
sleep 2
adb shell pidof com.ligh7ning.vpn
package_path=$(adb shell pm path com.ligh7ning.vpn | tr -d '\r')
native_dir="${package_path#package:}"
native_dir="${native_dir%/*}/lib/x86_64"
adb shell run-as com.ligh7ning.vpn /system/bin/toybox setsid "$native_dir/libaether_legacy.so" --version | grep -F '2.3.0'
