#!/usr/bin/env bash
# App Store에 올릴 .ipa를 만든다. 올리기는 하지 않는다(Xcode Organizer나 Transporter로 사람이 올린다).
#
#   BUILD_NUMBER=2 scripts/release.sh
#
# 버전(MARKETING_VERSION)은 프로젝트 설정에 있다. 같은 버전을 다시 올리면 BUILD_NUMBER를 올린다.
# 서명은 자동 서명(팀 Q77G9L4656)을 쓴다. 배포 인증서와 Push Notifications가 켜진 App ID(dev.duse.live.app)가 필요하다.
set -euo pipefail
cd "$(dirname "$0")/.."

build_number="${BUILD_NUMBER:-1}"
out="build/release"
archive="$out/DuseLive.xcarchive"
rm -rf "$out"
mkdir -p "$out"

cat > "$out/ExportOptions.plist" <<PLIST
<?xml version="1.0" encoding="UTF-8"?>
<!DOCTYPE plist PUBLIC "-//Apple//DTD PLIST 1.0//EN" "http://www.apple.com/DTDs/PropertyList-1.0.dtd">
<plist version="1.0">
<dict>
	<key>method</key><string>app-store-connect</string>
	<key>destination</key><string>export</string>
	<key>signingStyle</key><string>automatic</string>
	<key>teamID</key><string>Q77G9L4656</string>
</dict>
</plist>
PLIST

xcodebuild -project app.xcodeproj -scheme app -configuration Release \
  -destination 'generic/platform=iOS' -archivePath "$archive" \
  CURRENT_PROJECT_VERSION="$build_number" -allowProvisioningUpdates archive

xcodebuild -exportArchive -archivePath "$archive" -exportPath "$out" \
  -exportOptionsPlist "$out/ExportOptions.plist" -allowProvisioningUpdates

app="$archive/Products/Applications/app.app"
echo "버전: $(plutil -extract CFBundleShortVersionString raw "$app/Info.plist") ($(plutil -extract CFBundleVersion raw "$app/Info.plist"))"
echo "최소 iOS: $(plutil -extract MinimumOSVersion raw "$app/Info.plist")"
codesign -d --entitlements - "$app" 2>/dev/null | grep -A1 aps-environment || echo "경고: aps-environment 권한이 없다. 알림을 받을 수 없다"
ls "$out"/*.ipa
