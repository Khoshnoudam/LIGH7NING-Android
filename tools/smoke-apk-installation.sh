#!/usr/bin/env bash
set -euo pipefail

previous=$1 personal=$2 qa=$3 lab_previous=$4 lab_current=$5
app=com.ligh7ning.pattngbase
qa_app="$app.installqa"
activity=com.v2ray.ang.ui.mobile.main.MainActivity

launch() {
  local package=$1
  timeout 20 adb shell am start -W -n "$package/$activity" | tee /tmp/lightning-startup.txt
  grep -q '^Status: ok' /tmp/lightning-startup.txt
  sleep 5
  timeout 10 adb shell pidof "$package"
  if timeout 10 adb logcat -b crash -d | grep -Eq "Process: ${package//./\\.},"; then
    timeout 10 adb logcat -b crash -d
    return 1
  fi
  if timeout 10 adb logcat -b events -d -s am_anr | grep -Fq "$package,"; then
    timeout 10 adb logcat -b events -d -s am_anr
    return 1
  fi
}

if [[ "${STORM_ANDROID_API:-}" == 29 ]]; then
  echo 'Clean install of the non-debug QA APK on Android 10:'
  timeout --kill-after=10 180 adb install --no-streaming "$qa"
  launch "$qa_app"
  exit
fi

echo 'Historical public APK, unchanged:'
timeout 120 adb install "$previous"
launch "$app"
echo 'Reported personal APK, unchanged, installed alongside the public .4:'
if timeout 120 adb install "$personal"; then
  launch "$app.personaltest"
  echo 'The reported APK installed and started next to the public .4.'
else
  echo 'The exact personal APK did not install on this API image.'
fi

echo 'New non-debug QA APK, installed alongside the public .4:'
timeout 120 adb install "$qa"
launch "$qa_app"
timeout 10 adb shell pm path "$app"

echo 'Control: different signing certificates for the same application ID:'
if result=$(timeout 120 adb install -r "$lab_current" 2>&1); then
  echo 'Mismatched signer was unexpectedly accepted.'
  exit 1
fi
echo "$result"
[[ "$result" == *INSTALL_FAILED_UPDATE_INCOMPATIBLE* ]]

# Only these disposable emulator packages are removed. Neither original APK is altered.
timeout 60 adb uninstall "$app"
timeout 120 adb install "$lab_previous"
launch "$app"
first_install=$(timeout 10 adb shell dumpsys package "$app" | sed -n 's/^ *firstInstallTime=//p')
test -n "$first_install"
echo 'In-place .4 to .12 lab upgrade using the same test certificate:'
timeout 120 adb install -r "$lab_current"
launch "$app"
test "$first_install" = "$(timeout 10 adb shell dumpsys package "$app" | sed -n 's/^ *firstInstallTime=//p')"
timeout 10 adb shell dumpsys package "$app" | grep 'versionCode=4000774'
echo 'Upgrade retained the initial install record.'
