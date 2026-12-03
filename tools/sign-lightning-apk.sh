#!/usr/bin/env bash
set -euo pipefail

if [[ $# != 3 ]]; then
  echo 'Usage: sign-lightning-apk.sh unsigned.apk signed.apk keystore' >&2
  exit 2
fi
input=$1 output=$2 keystore=$3
sdk="${ANDROID_HOME:?}/build-tools/37.0.0"
: "${LIGHTNING_APK_KEY_ALIAS:?}" "${LIGHTNING_APK_STORE_PASSWORD:?}"
: "${LIGHTNING_APK_KEY_PASSWORD:?}" "${LIGHTNING_EXPECTED_CERT_SHA256:?}"

expected=${LIGHTNING_EXPECTED_CERT_SHA256,,}
test "$(keytool -exportcert -keystore "$keystore" -alias "$LIGHTNING_APK_KEY_ALIAS" \
  -storepass:env LIGHTNING_APK_STORE_PASSWORD | sha256sum | cut -d' ' -f1)" = "$expected"
scratch=$(mktemp -d)
trap 'rm -rf "$scratch"' EXIT
"$sdk/zipalign" -P 16 -f 4 "$input" "$scratch/aligned.apk"
"$sdk/apksigner" sign --ks "$keystore" --ks-key-alias "$LIGHTNING_APK_KEY_ALIAS" \
  --ks-pass env:LIGHTNING_APK_STORE_PASSWORD --key-pass env:LIGHTNING_APK_KEY_PASSWORD \
  --v1-signing-enabled false --v2-signing-enabled true --v3-signing-enabled true \
  --v4-signing-enabled false --out "$scratch/signed.apk" "$scratch/aligned.apk"
"$sdk/zipalign" -c -P 16 4 "$scratch/signed.apk"
"$sdk/apksigner" verify --verbose --print-certs "$scratch/signed.apk" > "$scratch/certificate.txt"
cat "$scratch/certificate.txt"
"$sdk/apksigner" verify --min-sdk-version 24 --max-sdk-version 27 --verbose \
  "$scratch/signed.apk" > "$scratch/v2.txt"
grep -Fq 'Verified using v2 scheme (APK Signature Scheme v2): true' "$scratch/v2.txt"
grep -Fq 'Verified using v3 scheme (APK Signature Scheme v3): true' "$scratch/certificate.txt"
mapfile -t digests < <(sed -n 's/^.*certificate SHA-256 digest: //p' "$scratch/certificate.txt" | sort -u)
test "${#digests[@]}" = 1
test "${digests[0]}" = "$expected"
mv "$scratch/signed.apk" "$output"
