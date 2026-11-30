#!/usr/bin/env bash
set -euo pipefail

root="$(cd "$(dirname "$0")/.." && pwd)"
scratch="$(mktemp -d)"
trap 'rm -rf "$scratch"' EXIT
archive='PattNG_2.4.1-P76_universal.apk'
gh release download 2.4.1-P76 --repo patterniha/PattNG --dir "$scratch" \
  --pattern "$archive" --pattern "$archive.sig" --pattern 'PattNG-public-key.asc'
gh release download v26.11.24 --repo patterniha/AndroidLibXrayLite --dir "$scratch" --pattern libv2ray.aar

(
  cd "$scratch"
  sha256sum -c <<'SUMS'
07eabfcae8162fd7a02be6894f906a6c57584c7008e8518389d5112efedff272  PattNG_2.4.1-P76_universal.apk
aca2a2c711a2b7fbc8a0a1ba0aff6b82f2dbd84f678122487511d69b7f1ff85c  PattNG_2.4.1-P76_universal.apk.sig
0e3f8933f575bcc5a6c12dc2f615d0f7cdeb6b0d8c6b4b28d6d09f7b89cedd65  PattNG-public-key.asc
132b4aff78a2487d732f909da7c3293b87c30398ac1cf53d441b179b1e24db79  libv2ray.aar
SUMS
  gpg --batch --dearmor --output pattng.gpg PattNG-public-key.asc
  gpgv --keyring "$scratch/pattng.gpg" "$archive.sig" "$archive"
)

# This signed release pins the same Aether, HEV and AndroidLibXrayLite source commits
# as the PattNG source snapshot. Build the Android code independently below.
app="$root/V2rayNG/app"
mkdir -p "$app/libs" "$app/src/main/assets"
cp "$scratch/libv2ray.aar" "$app/libs/"
for abi in arm64-v8a armeabi-v7a x86_64 x86; do
  libs=(libhev-socks5-tunnel.so libhevsockstun.so)
  if [[ "$abi" != x86 ]]; then
    libs+=(libaether.so libpsiphon-tunnel-core.so liblyrebird.so)
  fi
  mkdir -p "$app/libs/$abi"
  for lib in "${libs[@]}"; do
    unzip -p "$scratch/$archive" "lib/$abi/$lib" > "$app/libs/$abi/$lib"
  done
done
for asset in psiphon_servers.dat psiphon_servers.stamp; do
  unzip -p "$scratch/$archive" "assets/$asset" > "$app/src/main/assets/$asset"
done
