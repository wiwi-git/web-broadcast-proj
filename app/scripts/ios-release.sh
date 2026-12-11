#!/usr/bin/env bash
# App Store에 올릴 iOS 앱을 만든다 (macOS, Xcode 필요). 운영 서버(https://live.duse.dev)를 쓴다.
#
#   app/scripts/ios-release.sh
#
# 결과:
#   - 늘: app/dist/ios/Duse Live.app (서명 전 앱. 아래 고칠 것을 모두 넣은 상태)
#   - 배포 서명 정보를 주면: app/dist/ios/DuseLive-<버전>-<빌드 번호>.ipa (App Store Connect에 올릴 파일)
#
# 환경 변수 (모두 생략 가능):
#   SERVER         앱이 쓸 서버. 기본 https://live.duse.dev
#   BUILD_NUMBER   CFBundleVersion. 같은 버전을 다시 올릴 때마다 키운다. 기본 1
#   DIST_IDENTITY  배포 서명 인증서 이름. 예: "Apple Distribution: 이름 (TEAMID)"
#   DIST_PROFILE   App Store 배포용 프로비저닝 프로파일(.mobileprovision) 경로. 번들 ID dev.duse.live.app
#   DIST_IDENTITY와 DIST_PROFILE을 둘 다 주면 서명해 .ipa를 만든다. 둘 다 Apple Developer Program 가입 뒤에 만든다.
#
# dx(0.7)가 만든 iOS 앱은 App Store에 그대로 올릴 수 없어서 빌드 뒤에 고친다.
#   - 이름: CFBundleDisplayName이 WebBroadcastApp이다 → Duse Live
#   - 아이콘: PNG 몇 개만 넣는다 → Xcode의 actool로 에셋 카탈로그(Assets.car, 1024px 마케팅 아이콘 포함)를 만든다
#   - 실행 화면: 없는 LaunchScreen 스토리보드를 가리킨다 → UILaunchScreen(빈 화면)으로 바꾼다
#   - 최소 iOS 버전: Info.plist에 없고 실행 파일은 10.0이다 → 16.0 (IPHONEOS_DEPLOYMENT_TARGET, MinimumOSVersion)
#   - 기기: 아이폰·아이패드 둘 다 → 아이폰만 (아이패드 화면을 따로 맞추지 않았다), 세로 화면만 (앱이 가로로 돌지 않는다)
#   - 심사 업로드가 보는 빌드 정보(DT*)와 수출 규정 표시(ITSAppUsesNonExemptEncryption = false, HTTPS만 쓴다)
#   - 개인정보 매니페스트(PrivacyInfo.xcprivacy): app/ios/PrivacyInfo.xcprivacy를 넣는다
set -euo pipefail

app_dir="$(cd "$(dirname "$0")/.." && pwd)"
cd "$app_dir"

server="${SERVER:-https://live.duse.dev}"
build_number="${BUILD_NUMBER:-1}"
version="$(sed -n 's/^version = "\(.*\)"/\1/p' Cargo.toml | head -1)"
min_ios="16.0"
display_name="Duse Live"

export API_ORIGIN="$server"          # /api, /media → Spring
export HLS_ORIGIN="$server/hls"      # /hls → MediaMTX HLS
export WHIP_ORIGIN="$server/whip"    # /whip → MediaMTX WHIP
export WEB_ORIGIN="$server"          # 약관·비밀번호 찾기는 기본 브라우저의 웹 화면을 연다
export IPHONEOS_DEPLOYMENT_TARGET="$min_ios"

echo "서버: $server · 버전: $version ($build_number) · 최소 iOS: $min_ios"

# dx bundle은 서명하지 않은 앱으로 .ipa를 만들지 않으므로 dx build로 .app만 만든다. 서명은 아래에서 한다
dx build --platform ios --release --target aarch64-apple-ios

built="target/dx/web-broadcast-app/release/ios/WebBroadcastApp.app"
[ -x "$built/web-broadcast-app" ] || { echo "빌드한 앱이 없습니다: $built" >&2; exit 1; }

out_dir="dist/ios"
bundle="$out_dir/$display_name.app"
rm -rf "$out_dir"
mkdir -p "$out_dir"
cp -R "$built" "$bundle"
rm -f "$bundle"/AppIcon*.png "$bundle/_CodeSignature" 2>/dev/null || true

# 아이콘: 1024px 원본 하나로 에셋 카탈로그를 만든다 (Xcode 14부터 한 장이면 된다). 알파 채널이 없어야 한다
work="$(mktemp -d)"
trap 'rm -rf "$work"' EXIT
catalog="$work/Assets.xcassets"
mkdir -p "$catalog/AppIcon.appiconset"
cp icons/icon-1024.png "$catalog/AppIcon.appiconset/icon-1024.png"
cat > "$catalog/Contents.json" <<'EOF'
{ "info" : { "author" : "xcode", "version" : 1 } }
EOF
cat > "$catalog/AppIcon.appiconset/Contents.json" <<'EOF'
{
  "images" : [ { "filename" : "icon-1024.png", "idiom" : "universal", "platform" : "ios", "size" : "1024x1024" } ],
  "info" : { "author" : "xcode", "version" : 1 }
}
EOF
xcrun actool "$catalog" --compile "$bundle" --platform iphoneos --minimum-deployment-target "$min_ios" \
  --target-device iphone --app-icon AppIcon --output-partial-info-plist "$work/icon-info.plist" \
  --output-format human-readable-text --notices --warnings --errors >/dev/null

# Info.plist
plist="$bundle/Info.plist"
pb() { /usr/libexec/PlistBuddy -c "$1" "$plist" >/dev/null 2>&1 || true; }
for key in CFBundleIcons "CFBundleIcons~ipad" UILaunchStoryboardName UIDeviceFamily UISupportedInterfaceOrientations \
  "UISupportedInterfaceOrientations~ipad" UISupportsTrueScreenSizeOnMac CFBundleSupportedPlatforms; do
  pb "Delete :$key"
done
/usr/libexec/PlistBuddy -c "Merge $work/icon-info.plist" "$plist" >/dev/null
pb "Delete :CFBundleIcons~ipad"

sdk_version="$(xcrun --sdk iphoneos --show-sdk-version)"
sdk_build="$(xcrun --sdk iphoneos --show-sdk-build-version)"
xcode_build="$(xcodebuild -version | sed -n 's/^Build version //p')"
xcode_version="$(xcodebuild -version | sed -n 's/^Xcode //p')"
# DTXcode는 "26.2" → "2620" 형식이다
IFS=. read -r xc_major xc_minor xc_patch <<<"$xcode_version"
dt_xcode="$(printf '%d%d%d' "$xc_major" "${xc_minor:-0}" "${xc_patch:-0}")"

set_key() { pb "Delete :$1"; /usr/libexec/PlistBuddy -c "Add :$1 $2 $3" "$plist" >/dev/null; }
set_key CFBundleDisplayName string "$display_name"
set_key CFBundleName string "$display_name"
set_key CFBundleShortVersionString string "$version"
set_key CFBundleVersion string "$build_number"
set_key MinimumOSVersion string "$min_ios"
set_key ITSAppUsesNonExemptEncryption bool false
set_key UIDeviceFamily array ""
/usr/libexec/PlistBuddy -c "Add :UIDeviceFamily:0 integer 1" "$plist"
set_key UISupportedInterfaceOrientations array ""
/usr/libexec/PlistBuddy -c "Add :UISupportedInterfaceOrientations:0 string UIInterfaceOrientationPortrait" "$plist"
set_key UILaunchScreen dict ""
set_key CFBundleSupportedPlatforms array ""
/usr/libexec/PlistBuddy -c "Add :CFBundleSupportedPlatforms:0 string iPhoneOS" "$plist"
set_key CFBundlePackageType string APPL
set_key DTPlatformName string iphoneos
set_key DTPlatformVersion string "$sdk_version"
set_key DTPlatformBuild string "$sdk_build"
set_key DTSDKName string "iphoneos$sdk_version"
set_key DTSDKBuild string "$sdk_build"
set_key DTXcode string "$dt_xcode"
set_key DTXcodeBuild string "$xcode_build"
set_key DTCompiler string com.apple.compilers.llvm.clang.1_0
set_key BuildMachineOSBuild string "$(sw_vers -buildVersion)"
plutil -lint "$plist" >/dev/null

cp ios/PrivacyInfo.xcprivacy "$bundle/PrivacyInfo.xcprivacy"
plutil -lint "$bundle/PrivacyInfo.xcprivacy" >/dev/null

# 실행 파일의 최소 iOS 버전이 Info.plist와 같은지 본다 (다르면 업로드에서 거절된다)
binary_min="$(vtool -show-build "$bundle/web-broadcast-app" | awk '/minos/ {print $2; exit}')"
[ "$binary_min" = "$min_ios" ] || { echo "실행 파일의 최소 iOS가 $binary_min 입니다 ($min_ios 이어야 함)" >&2; exit 1; }

echo "앱: $app_dir/$bundle"

if [ -z "${DIST_IDENTITY:-}" ] || [ -z "${DIST_PROFILE:-}" ]; then
  echo "DIST_IDENTITY·DIST_PROFILE이 없어 서명하지 않았습니다. App Store에 올리려면 둘 다 주고 다시 실행하세요."
  exit 0
fi

# 배포 서명: 프로파일을 넣고, 프로파일의 권한(entitlements)으로 서명한다
cp "$DIST_PROFILE" "$bundle/embedded.mobileprovision"
security cms -D -i "$DIST_PROFILE" > "$work/profile.plist"
plutil -extract Entitlements xml1 -o "$work/entitlements.plist" "$work/profile.plist"
profile_app_id="$(/usr/libexec/PlistBuddy -c 'Print :Entitlements:application-identifier' "$work/profile.plist")"
case "$profile_app_id" in
  *.dev.duse.live.app) ;;
  *) echo "프로파일의 앱 ID가 dev.duse.live.app이 아닙니다: $profile_app_id" >&2; exit 1 ;;
esac
codesign --force --sign "$DIST_IDENTITY" --entitlements "$work/entitlements.plist" --generate-entitlement-der "$bundle"
codesign --verify --strict "$bundle"

ipa="$app_dir/$out_dir/DuseLive-$version-$build_number.ipa"
mkdir -p "$work/Payload"
cp -R "$bundle" "$work/Payload/"
(cd "$work" && zip -qry "$ipa" Payload)
echo "업로드 파일: $ipa"
echo "올리기: Transporter 앱에 끌어 놓거나, xcrun altool --upload-app -t ios -f \"$ipa\" --apiKey ... --apiIssuer ..."
