#!/usr/bin/env bash
# 스토어에 올릴 서명한 AAB와 APK를 android/dist/에 만든다 (macOS).
#
#   ANDROID_KEYSTORE=~/.android-keys/duse-live-upload.jks android/scripts/release.sh
#   SERVER=https://example.com … android/scripts/release.sh        # 다른 서버를 보는 앱
#
# 버전은 app/build.gradle.kts의 appVersion에서 정한다 (0.2.0 → versionCode 200).
#
# 서명 (키와 비밀번호는 저장소·Gradle·로그에 남기지 않는다. .scratch/android-store/issues/04):
#   ANDROID_KEYSTORE        업로드 키 파일 경로 (필수)
#   ANDROID_KEY_ALIAS       키 별칭 (기본 upload)
#   ANDROID_KEYSTORE_PASS   비밀번호. 없으면 키체인의 "duse-live-android-upload" 항목을 읽고, 그것도 없으면 묻는다
set -euo pipefail

cd "$(dirname "$0")/.."
export ANDROID_HOME="${ANDROID_HOME:-$HOME/Library/Android/sdk}"
build_tools="$(ls -d "$ANDROID_HOME"/build-tools/*/ | sort -V | tail -1)"
keystore="${ANDROID_KEYSTORE:?ANDROID_KEYSTORE에 업로드 키 파일 경로를 정하세요}"
alias="${ANDROID_KEY_ALIAS:-upload}"
version="$(sed -n 's/^val appVersion = "\(.*\)"/\1/p' app/build.gradle.kts)"
[ -n "$version" ] || { echo "app/build.gradle.kts에서 appVersion을 읽지 못했습니다" >&2; exit 1; }

# 이 파일이 없으면 방송 시작 알림이 숨은 앱이 된다. 모르고 스토어에 올리지 않게 멈춘다
if [ ! -f app/google-services.json ] && [ "${WITHOUT_PUSH:-}" != 1 ]; then
  echo "app/google-services.json이 없습니다. Firebase 콘솔에서 받아 넣거나, 알림 없이 만들려면 WITHOUT_PUSH=1을 붙이세요" >&2
  exit 1
fi

echo "버전 $version · 서버 ${SERVER:-https://live.duse.dev}"
./gradlew --quiet :domain:test :data:test :controllers:testDebugUnitTest :app:testDebugUnitTest \
  :app:bundleRelease :app:assembleRelease ${SERVER:+-Pduse.server="$SERVER"}

pass="${ANDROID_KEYSTORE_PASS:-$(security find-generic-password -s duse-live-android-upload -w 2>/dev/null || true)}"
if [ -z "$pass" ]; then
  read -r -s -p "업로드 키 비밀번호: " pass
  echo
fi
export ANDROID_KEYSTORE_PASS="$pass"

mkdir -p dist
aab="$PWD/dist/DuseLive-$version.aab"
apk="$PWD/dist/DuseLive-$version.apk"

cp app/build/outputs/bundle/release/app-release.aab "$aab"
jarsigner -sigalg SHA256withRSA -digestalg SHA-256 -storepass:env ANDROID_KEYSTORE_PASS \
  -keystore "$keystore" "$aab" "$alias" >/dev/null
jarsigner -verify "$aab" | grep -q "jar verified" || { echo "AAB 서명 확인 실패" >&2; exit 1; }

work="$(mktemp -d)"
trap 'rm -rf "$work"' EXIT
"$build_tools/zipalign" -f -P 16 4 app/build/outputs/apk/release/app-release-unsigned.apk "$work/aligned.apk"
"$build_tools/apksigner" sign --ks "$keystore" --ks-key-alias "$alias" --ks-pass env:ANDROID_KEYSTORE_PASS \
  --out "$apk" "$work/aligned.apk"
"$build_tools/apksigner" verify "$apk"
rm -f "$apk.idsig"

echo "서명한 파일:"
echo "  $aab"
echo "  $apk"
