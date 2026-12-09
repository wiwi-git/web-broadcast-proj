#!/usr/bin/env bash
# 운영 서버(https://live.duse.dev)를 쓰는 Android 앱을 만든다 (macOS).
#
#   app/scripts/android.sh                 # 디버그 APK를 만들어 켜진 에뮬레이터·폰에 설치하고 실행한다
#   app/scripts/android.sh release         # 서명한 릴리스 AAB와 APK를 app/dist/에 만든다 (스토어 제출용)
#   SERVER=https://example.com app/scripts/android.sh   # 다른 서버로 빌드
#
# dx(0.7.10)가 만든 Gradle 프로젝트는 앱 이름이 WebBroadcastApp, versionCode가 늘 1, 아이콘이 dx 기본 아이콘이다.
# 그래서 dx build로 Rust 라이브러리와 Gradle 프로젝트를 만든 뒤 아래를 고치고 Gradle을 다시 돌린다.
#   - 앱 이름: Duse Live
#   - versionCode: Cargo.toml 버전에서 만든다 (0.1.6 → 106, 1.2.3 → 10203). 스토어는 이 값이 커져야 업데이트로 받는다
#   - 아이콘: icons/android/res (icons/make-icons.sh)
#   - 뒤로 가기: scripts/android/MainActivity.kt (src/components/android_back.rs와 짝)
#   - 액티비티를 다시 만들지 않게: 매니페스트의 configChanges를 넓히고 launchMode를 singleTask로
#
# 필요한 것 (.scratch/android-store/issues/01-android-build-env.md):
#   Android SDK(platforms;android-36, build-tools;36.1.0), NDK 29, JDK 17 이상,
#   rustup target add aarch64-linux-android, dx 0.7.10
#   ANDROID_HOME이 없으면 ~/Library/Android/sdk, ANDROID_NDK_HOME이 없으면 그 안의 가장 새 NDK를 쓴다.
#
# 릴리스 서명 (키는 저장소에 넣지 않는다. 04-release-signing.md):
#   ANDROID_KEYSTORE        업로드 키 파일 경로 (필수)
#   ANDROID_KEY_ALIAS       키 별칭 (기본 upload)
#   ANDROID_KEYSTORE_PASS   비밀번호. 없으면 macOS 키체인의 "duse-live-android-upload" 항목을 읽고, 그것도 없으면 묻는다
#
# 지금은 arm64-v8a(64비트 ARM)만 넣는다. 요즘 폰과 Apple Silicon 맥의 에뮬레이터가 이것을 쓴다.
set -euo pipefail

mode="${1:-debug}"
case "$mode" in
  debug | release) ;;
  *) echo "사용법: $0 [debug|release]" >&2; exit 1 ;;
esac

app_dir="$(cd "$(dirname "$0")/.." && pwd)"
cd "$app_dir"

export ANDROID_HOME="${ANDROID_HOME:-$HOME/Library/Android/sdk}"
if [ -z "${ANDROID_NDK_HOME:-}" ]; then
  ANDROID_NDK_HOME="$(ls -d "$ANDROID_HOME"/ndk/*/ 2>/dev/null | sort -V | tail -1)"
  export ANDROID_NDK_HOME="${ANDROID_NDK_HOME%/}"
fi
[ -d "$ANDROID_NDK_HOME" ] || { echo "NDK가 없습니다. ANDROID_NDK_HOME을 정하세요." >&2; exit 1; }
build_tools="$(ls -d "$ANDROID_HOME"/build-tools/*/ | sort -V | tail -1)"
# dx가 쓰는 Android Gradle Plugin 8.7의 Lint는 JDK 25의 버전 문자열을 읽지 못해 릴리스 빌드가 실패한다.
# JDK 21이 있으면 Gradle만 그것으로 돌린다 (brew install openjdk@21)
jdk21="/opt/homebrew/opt/openjdk@21/libexec/openjdk.jdk/Contents/Home"
if [ -z "${DX_ANDROID_JAVA_HOME:-}" ] && [ -d "$jdk21" ]; then
  export JAVA_HOME="$jdk21"
fi

server="${SERVER:-https://live.duse.dev}"
export API_ORIGIN="$server"          # /api, /media → Spring
export HLS_ORIGIN="$server/hls"      # /hls → MediaMTX HLS
export WHIP_ORIGIN="$server/whip"    # /whip → MediaMTX WHIP
export WEB_ORIGIN="$server"          # 후원 결제는 기본 브라우저의 웹 화면에서 한다

version="$(sed -n 's/^version = "\(.*\)"/\1/p' Cargo.toml | head -1)"
IFS=. read -r major minor patch <<<"$version"
version_code=$((major * 10000 + minor * 100 + patch))
echo "서버: $server · 버전: $version (versionCode $version_code) · $mode"

# 서버 주소가 바뀌어도 다시 컴파일되도록 이전 빌드 결과의 주소를 무효로 만든다
touch src/config.rs

profile="$mode"
project="target/dx/web-broadcast-app/$profile/android/app"
# dx는 res 폴더를 비우지 않고 덮어쓴다. 지난번에 넣은 아이콘 PNG가 dx 기본 webp와 겹치지 않게 먼저 지운다
rm -rf "$project/app/src/main/res"

if [ "$mode" = release ]; then
  dx build --platform android --release
else
  dx build --platform android
fi

res="$project/app/src/main/res"
[ -d "$res" ] || { echo "dx가 만든 Gradle 프로젝트가 없습니다: $project" >&2; exit 1; }

# 앱 이름 (런처 아래 글자, 최근 앱 목록)
cat > "$res/values/strings.xml" <<'EOF'
<resources>
    <string name="app_name">Duse Live</string>
</resources>
EOF

# versionCode
sed -i '' -E "s/versionCode = [0-9]+/versionCode = $version_code/" "$project/app/build.gradle.kts"
grep -q "versionCode = $version_code" "$project/app/build.gradle.kts" || { echo "versionCode를 바꾸지 못했습니다" >&2; exit 1; }

# 아이콘: dx 기본 아이콘(같은 이름의 webp, v24 전경)을 지우고 우리 것을 넣는다
rm -f "$res"/mipmap-*/ic_launcher.webp "$res"/mipmap-*/ic_launcher_round.* \
  "$res"/drawable*/ic_launcher_foreground.xml "$res"/drawable*/ic_launcher_background.xml
cp -R icons/android/res/. "$res/"

# 뒤로 가기를 앱 안의 이전 화면으로 보내는 액티비티 (scripts/android/MainActivity.kt)
cp scripts/android/MainActivity.kt "$project/app/src/main/kotlin/dev/dioxus/main/MainActivity.kt"

# 액티비티가 다시 만들어지지 않게 한다 (.scratch/android-store/issues/02 "4.").
# dx/wry 앱은 액티비티를 없애면 렌더 스레드가 "destroyed mutex"로 죽고, 한 프로세스에 액티비티를 하나 더 만들면
# Rust 쪽 Android 컨텍스트를 두 번 등록하려다 abort한다. 그래서
#   - 설정 변경(글자 크기, 표시 크기, 언어, 다크 모드, 창 크기 등)은 액티비티를 다시 만들지 않고 그대로 받는다
#   - 아이콘·딥링크·다른 앱 등 어디서 열어도 액티비티는 하나만 둔다 (singleTask)
manifest="$project/app/src/main/AndroidManifest.xml"
config_changes="orientation|screenLayout|screenSize|smallestScreenSize|keyboardHidden|keyboard|navigation|touchscreen|fontScale|fontWeightAdjustment|density|uiMode|locale|layoutDirection|colorMode|mcc|mnc|grammaticalGender"
sed -i '' -E "s/android:configChanges=\"[^\"]*\"/android:configChanges=\"$config_changes\"/" "$manifest"
grep -q 'android:launchMode=' "$manifest" ||
  sed -i '' 's/android:name="dev.dioxus.main.MainActivity"/& android:launchMode="singleTask"/' "$manifest"
grep -q "android:configChanges=\"$config_changes\"" "$manifest" && grep -q 'android:launchMode="singleTask"' "$manifest" ||
  { echo "매니페스트의 액티비티 설정을 바꾸지 못했습니다" >&2; exit 1; }

# 마이크: wry(RustWebChromeClient.onPermissionRequest)는 웹뷰가 마이크를 열 때 RECORD_AUDIO와 함께
# MODIFY_AUDIO_SETTINGS도 요청하고, 하나라도 거부되면 웹뷰 요청 전체를 거부한다.
# 매니페스트에 없는 권한은 늘 거부로 돌아오므로, 카메라·마이크를 허용해도 getUserMedia가 NotAllowedError로 끝났다
# (원스토어 반려 2026-12-09, .scratch/android-store/issues/07). 이 권한은 설치 때 자동으로 주어지는 일반 권한이다
grep -q 'android.permission.MODIFY_AUDIO_SETTINGS' "$manifest" ||
  sed -i '' 's|^\( *\)<uses-permission android:name="android.permission.RECORD_AUDIO" />|&\
\1<uses-permission android:name="android.permission.MODIFY_AUDIO_SETTINGS" />|' "$manifest"
grep -q 'android.permission.MODIFY_AUDIO_SETTINGS' "$manifest" ||
  { echo "매니페스트에 MODIFY_AUDIO_SETTINGS를 넣지 못했습니다" >&2; exit 1; }

cd "$project"
# dx가 먼저 돌린 Gradle의 증분 리소스 병합 상태가 지운 아이콘 파일을 기억해 링크가 실패하므로 처음부터 다시 만든다
./gradlew --quiet clean
if [ "$mode" = debug ]; then
  ./gradlew --quiet assembleDebug
  apk="$PWD/app/build/outputs/apk/debug/app-debug.apk"
  echo "APK: $apk"
  adb="$ANDROID_HOME/platform-tools/adb"
  if [ "$("$adb" devices | grep -c -w device)" -gt 0 ]; then
    "$adb" install -r "$apk"
    "$adb" shell am start -n dev.duse.live.app/dev.dioxus.main.MainActivity
  else
    echo "연결된 에뮬레이터·폰이 없어 설치하지 않았습니다."
  fi
  exit 0
fi

# 릴리스: 서명 전 AAB와 APK를 만들고 업로드 키로 서명한다
keystore="${ANDROID_KEYSTORE:?ANDROID_KEYSTORE에 업로드 키 파일 경로를 정하세요}"
alias="${ANDROID_KEY_ALIAS:-upload}"
pass="${ANDROID_KEYSTORE_PASS:-$(security find-generic-password -s duse-live-android-upload -w 2>/dev/null || true)}"
if [ -z "$pass" ]; then
  read -r -s -p "업로드 키 비밀번호: " pass
  echo
fi
export ANDROID_KEYSTORE_PASS="$pass"

./gradlew --quiet bundleRelease assembleRelease
out="$app_dir/dist"
mkdir -p "$out"
aab="$out/DuseLive-$version.aab"
apk="$out/DuseLive-$version.apk"

cp app/build/outputs/bundle/release/app-release.aab "$aab"
jarsigner -sigalg SHA256withRSA -digestalg SHA-256 -storepass:env ANDROID_KEYSTORE_PASS \
  -keystore "$keystore" "$aab" "$alias" >/dev/null
jarsigner -verify "$aab" | grep -q "jar verified" || { echo "AAB 서명 확인 실패" >&2; exit 1; }

aligned="$(mktemp -d)/aligned.apk"
"$build_tools/zipalign" -f -p 4 app/build/outputs/apk/release/app-release-unsigned.apk "$aligned"
"$build_tools/apksigner" sign --ks "$keystore" --ks-key-alias "$alias" --ks-pass env:ANDROID_KEYSTORE_PASS \
  --out "$apk" "$aligned"
"$build_tools/apksigner" verify "$apk"
rm -f "$apk.idsig"

echo "서명한 파일:"
echo "  $aab"
echo "  $apk"
