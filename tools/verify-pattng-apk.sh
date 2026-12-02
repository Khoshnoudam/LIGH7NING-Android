#!/usr/bin/env bash
set -euo pipefail

version="${LIGH7NING_APK_VERSION:-2.4.3-ligh7ning.5}"
read -r -a flavors <<< "${LIGH7NING_APK_FLAVORS:-playstore fdroid}"
package=com.ligh7ning.pattngbase
mkdir -p dist
for flavor in "${flavors[@]}"; do
  suffix=''
  if [[ "$flavor" == fdroid ]]; then suffix='_fdroid'; fi
  apk="V2rayNG/app/build/outputs/apk/$flavor/debug/LIGH7NING${suffix}_${version}_universal.apk"
  "$ANDROID_HOME/build-tools/37.0.0/apksigner" verify "$apk"
  badging="$("$ANDROID_HOME/build-tools/37.0.0/aapt" dump badging "$apk")"
  expected="$package"
  if [[ "$flavor" == fdroid ]]; then expected="$package.fdroid"; fi
  grep -F "package: name='$expected'" <<<"$badging"
  grep -Fx "sdkVersion:'29'" <<<"$badging"
  files="$(unzip -Z1 "$apk")"
  for abi in arm64-v8a armeabi-v7a x86_64 x86; do
    engines=(libgojni.so libhev-socks5-tunnel.so libhevsockstun.so)
    if [[ "$abi" != x86 ]]; then
      engines+=(libaether.so libpsiphon-tunnel-core.so liblyrebird.so)
    fi
    for engine in "${engines[@]}"; do
      grep -Fx "lib/$abi/$engine" <<<"$files"
    done
  done
  grep -Fx 'assets/psiphon_servers.dat' <<<"$files"
  grep -Fx 'assets/ligh7ning-locations.txt' <<<"$files"
  cp "$apk" dist/
done

if [[ "$version" == 2.4.3-ligh7ning.[789] ]]; then
  sdk="$ANDROID_HOME/build-tools/37.0.0"
  manifest="$("$sdk/aapt" dump xmltree "dist/LIGH7NING_${version}_universal.apk" AndroidManifest.xml)"
  test "$(grep -c '="android.intent.category.LAUNCHER"' <<< "$manifest")" -eq 1
  release="V2rayNG/app/build/outputs/apk/playstore/release/LIGH7NING_${version}_universal.apk"
  python3 - "$release" <<'PY'
import sys
from zipfile import ZipFile

with ZipFile(sys.argv[1]) as archive:
    dex = [archive.read(name) for name in archive.namelist() if name.startswith("classes") and name.endswith(".dex")]
    assert dex, "Release APK contains no application code"
    fixtures = (b"DEMOPLAN00000001", b"DEMODUAL00000001", b"DEMOHOUR0000", b"DemoLedger")
    assert not any(fixture in part for fixture in fixtures for part in dex), "Fixtures leaked into release"
print("The production APK contains no test entitlement code. The test APK has one mobile launcher entry.")
PY
fi
