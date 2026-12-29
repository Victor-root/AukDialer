#!/usr/bin/env bash
# check-release.sh <tag> <folder>: the APKs in the folder are the app, at the version of the tag, signed with its key.
set -euo pipefail
tag=$1
key=f22bd7b463d8d89ca1ac3b6c41db0b25aac77b8624c970e452812d321942a971
tools=$(ls -d "$ANDROID_HOME"/build-tools/* | sort -V | tail -1)
failed=0

expect() {
    if [ "$2" = "$3" ]; then
        echo "$1: $2"
    else
        echo "::error title=Wrong $1::$(basename "$apk"): expected $3, found ${2:-nothing}."
        failed=1
    fi
}

shopt -s nullglob
apks=("$2"/*.apk)
if [ ${#apks[@]} = 0 ]; then
    echo "::error title=No APK::The release $tag has no APK."
    exit 1
fi

for apk in "${apks[@]}"; do
    signers=$("$tools/apksigner" verify --print-certs "$apk" | sed -n 's/.*certificate SHA-256 digest: //p' | sort -u) || signers="no valid signature"
    app=$("$tools/aapt2" dump badging "$apk" | sed -n '/^package: /p') || app=""
    expect "signing key" "$signers" "$key"
    expect "app" "$(sed -n "s/^package: name='\([^']*\)'.*/\1/p" <<< "$app")" auk.dialer.vroot
    expect "version" "$(sed -n "s/.* versionName='\([^']*\)'.*/\1/p" <<< "$app")" "$tag"
done
exit $failed
