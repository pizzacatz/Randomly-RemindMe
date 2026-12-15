#!/usr/bin/env bash
# Publish the version in app/build.gradle.kts as a GitHub release the app can update from.
# Usage: ./release.sh notes.md
set -euo pipefail
cd "$(dirname "$0")"
REPO=pizzacatz/Randomly-RemindMe
NOTES=${1:?Usage: ./release.sh notes.md}
VERSION=$(sed -n 's/.*versionName = "\(.*\)"/\1/p' app/build.gradle.kts)
CODE=$(sed -n 's/.*versionCode = \([0-9]*\)/\1/p' app/build.gradle.kts)
# Every release must carry this key, or phones will refuse the update.
CERT=$(cat signing-cert.sha256)

[ -z "$(git status --porcelain)" ] || { echo "Commit your changes first."; exit 1; }
! gh release view "v$VERSION" -R "$REPO" >/dev/null 2>&1 || { echo "v$VERSION is already released; raise versionCode and versionName."; exit 1; }

bash gradlew testDebugUnitTest assembleRelease --console=plain -q
APK=app/build/outputs/apk/release/app-release.apk
[ -f "$APK" ] || { echo "No signed APK: signing key not found."; exit 1; }
SIGNER=$(ls -d "$ANDROID_HOME"/build-tools/* | sort -V | tail -1)/apksigner
"$SIGNER" verify --print-certs "$APK" | grep -qi "$CERT" || { echo "APK is signed with the wrong key."; exit 1; }

mkdir -p build && OUT="build/RandomlyRemindMe-$VERSION.apk" && cp "$APK" "$OUT"
git push origin HEAD
gh release create "v$VERSION" "$OUT" -R "$REPO" --target "$(git rev-parse HEAD)" --title "$VERSION" --notes-file "$NOTES" --latest
echo "Released $VERSION ($CODE)"
