#!/usr/bin/env bash
set -euo pipefail

version=2.4.3-ligh7ning.5
package=com.ligh7ning.pattngbase
mkdir -p dist
for flavor in playstore fdroid; do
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
