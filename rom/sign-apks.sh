#!/usr/bin/env bash
# SPDX-License-Identifier: Apache-2.0
#
# Builds the ROM pair and signs both APKs with one key. Exports its public certificate.
# Usage: rom/sign-apks.sh <keystore outside this repository> <alias>
set -euo pipefail

[ $# -eq 2 ] || { echo "Usage: $0 <keystore> <alias>" >&2; exit 2; }
keystore=$(realpath -- "$1")
alias=$2
root=$(cd -- "$(dirname -- "$0")/.." && pwd)
case $keystore in "$root"/*) echo "Keep the keystore outside this repository" >&2; exit 2 ;; esac

sdk=${ANDROID_HOME:-$HOME/Android/Sdk}
tools=$(printf '%s\n' "$sdk"/build-tools/* | sort -V | tail -n 1)
out=$root/rom/prebuilts
work=$(mktemp -d)
trap 'rm -rf -- "$work"' EXIT

(cd "$root" && ./gradlew :app:assembleRom :glyphengine:assembleRelease)

read -rsp "Keystore password: " KS_PASS; echo
export KS_PASS
sign() {
    "$tools/zipalign" -P 16 -f 4 "$root/$1" "$work/$2"
    "$tools/apksigner" sign --ks "$keystore" --ks-key-alias "$alias" --ks-pass env:KS_PASS \
        --v4-signing-enabled false "$work/$2"
    "$tools/apksigner" verify --print-certs "$work/$2"
}
sign app/build/outputs/apk/rom/app-rom-unsigned.apk AsteroidsParts-rom.apk
sign glyphengine/build/outputs/apk/release/glyphengine-release-unsigned.apk GlyphEngine-release.apk
keytool -exportcert -rfc -keystore "$keystore" -alias "$alias" -storepass:env KS_PASS \
    -file "$work/asteroids-glyph.x509.pem"

mkdir -p "$out"
mv -- "$work"/*.apk "$out/"
mv -- "$work/asteroids-glyph.x509.pem" "$root/rom/glyph/"
(cd "$out" && sha256sum -- *.apk)
