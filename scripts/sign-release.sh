#!/usr/bin/env bash
# Run from the repository root after ./gradlew assembleRelease.
set -euo pipefail

tag=${1:?Expected a release tag such as v0.1.0}
[[ $tag =~ ^v[0-9]+\.[0-9]+\.[0-9]+$ ]] || { echo 'Invalid release tag' >&2; exit 1; }
version=${tag#v}
tools="${ANDROID_HOME:?Set ANDROID_HOME}/build-tools/36.0.0"
unsigned=app/build/outputs/apk/release/app-release-unsigned.apk
output=app/build/distributions
filename="norish-companion-$tag.apk"

badging=$("$tools/aapt" dump badging "$unsigned")
[[ $badging == "package: name='au.aidan.norishcompanion' "*"versionName='$version' "* ]] || {
    echo "Package or version does not match Norish Companion $tag" >&2
    exit 1
}
[[ $badging != *application-debuggable* ]] || { echo 'Debuggable build rejected' >&2; exit 1; }
"$tools/zipalign" -c -P 16 4 "$unsigned"

expected=$(printf '%s' "${SIGNING_CERT_SHA256:?Missing expected certificate fingerprint}" | tr -d ':' | tr 'A-F' 'a-f')
[[ $expected =~ ^[a-f0-9]{64}$ ]] || { echo 'Invalid certificate fingerprint' >&2; exit 1; }
mkdir -p "$output"
work=$(mktemp -d "$output/.sign.XXXXXXXX")
trap 'rm -rf "$work"' EXIT
password=()
if [[ -n ${KEYSTORE_PASSWORD:-} ]]; then
    password=(--ks-pass env:KEYSTORE_PASSWORD)
fi
"$tools/apksigner" sign --ks "${KEYSTORE_PATH:?Missing keystore path}" \
    --ks-key-alias norish-companion ${password[@]+"${password[@]}"} \
    --v4-signing-enabled false --out "$work/$filename" "$unsigned"
verification=$("$tools/apksigner" verify --verbose --print-certs "$work/$filename")
actual=$(printf '%s\n' "$verification" | awk '/^Signer #1 certificate SHA-256 digest:/ {print $NF}')
[[ $actual == "$expected" ]] || { echo 'Unexpected signing certificate' >&2; exit 1; }
echo "Verified $filename (certificate SHA-256: $actual)"
(
    cd "$work"
    shasum -a 256 "$filename" > "$filename.sha256"
    shasum -a 256 -c "$filename.sha256"
)
mv "$work/$filename" "$work/$filename.sha256" "$output/"
