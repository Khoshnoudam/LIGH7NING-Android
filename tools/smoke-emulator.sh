#!/usr/bin/env bash
set -euo pipefail

image='system-images;android-30;google_apis;x86_64'
name='ligh7ning-install'
log="$(mktemp)"
sdkmanager emulator "$image"
avdmanager create avd --force --name "$name" --package "$image" <<< no
sudo chmod a+rw /dev/kvm
"$ANDROID_HOME/emulator/emulator" -avd "$name" -no-window -no-audio -no-boot-anim \
  -no-snapshot -gpu swiftshader >"$log" 2>&1 &
emulator_pid=$!
cleanup() {
  if [[ $? != 0 ]]; then tail -80 "$log"; fi
  adb emu kill >/dev/null 2>&1 || kill "$emulator_pid" 2>/dev/null || true
}
trap cleanup EXIT
timeout 180s adb wait-for-device
timeout 180s bash -c 'until [[ "$(adb shell getprop sys.boot_completed | tr -d "\r")" == 1 ]]; do sleep 3; done'
adb shell getprop ro.build.version.sdk
adb shell getprop ro.product.cpu.abi
adb install "$1"
adb shell am start -W -n com.ligh7ning.vpn/.MainActivity | tee /dev/stderr | grep '^Status: ok'
sleep 2
adb shell pidof com.ligh7ning.vpn
