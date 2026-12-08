#!/usr/bin/env bash
# 로고 원본(app/icons/logo.svg)으로 앱 아이콘을 만든다. macOS에서 실행한다 (qlmanage, ImageMagick 필요).
#
#   app/icons/make-icons.sh
#
# 만드는 파일 (app/icons/):
#   icon-1024.png                투명 없는 정사각형 (iOS 원본)
#   ios/AppIcon*.png             iOS 홈 화면 아이콘. dx가 iOS 빌드에 아이콘을 넣지 않아 scripts/ios-device.sh가 넣는다
#   macos-1024.png               macOS용. macOS는 모서리를 깎아 주지 않으므로 둥근 사각형으로 만든다
#   macos.icns                   macOS 앱 아이콘 (위 PNG를 iconutil로 묶음). scripts/mac-app.sh와 dx bundle이 쓴다
#   icon.ico                     Windows용
#   ../msix/Assets/*.png         Microsoft Store(MSIX) 패키지 아이콘. scripts/msix.sh가 패키지에 넣는다
#   android/res/mipmap-*dpi/ic_launcher.png  Android 7 이하 런처 아이콘. scripts/android.sh가 빌드에 넣는다
set -euo pipefail

dir="$(cd "$(dirname "$0")" && pwd)"
work="$(mktemp -d)"
trap 'rm -rf "$work"' EXIT

# ImageMagick의 SVG 렌더러 대신 WebKit(Quick Look)으로 그린다. 웹 파비콘(web/public/favicon.svg)은 같은 그림에 모서리만 둥글게 한 것이다
qlmanage -t -s 1024 -o "$work" "$dir/logo.svg" >/dev/null 2>&1
magick "$work/logo.svg.png" -alpha off "$dir/icon-1024.png"

mkdir -p "$dir/ios"
for spec in 60x60@2x:120 60x60@3x:180 76x76@2x:152 83.5x83.5@2x:167; do
  name="${spec%%:*}" size="${spec##*:}"
  magick "$dir/icon-1024.png" -resize "${size}x${size}" -alpha off "$dir/ios/AppIcon${name}.png"
done

# macOS 아이콘 격자: 1024 캔버스에 824 둥근 사각형(반지름 185)
magick "$dir/icon-1024.png" -resize 824x824 \
  \( -size 824x824 xc:black -fill white -draw "roundrectangle 0,0 823,823 185,185" \) \
  -alpha off -compose CopyOpacity -composite \
  -compose over -background none -gravity center -extent 1024x1024 "$dir/macos-1024.png"

iconset="$work/macos.iconset"
mkdir -p "$iconset"
for size in 16 32 128 256 512; do
  magick "$dir/macos-1024.png" -resize "${size}x${size}" "$iconset/icon_${size}x${size}.png"
  magick "$dir/macos-1024.png" -resize "$((size * 2))x$((size * 2))" "$iconset/icon_${size}x${size}@2x.png"
done
iconutil -c icns "$iconset" -o "$dir/macos.icns"

magick "$dir/icon-1024.png" -define icon:auto-resize=256,128,64,48,32,16 "$dir/icon.ico"

# MSIX: 시작 메뉴·작업 표시줄(44), 타일(150, 310x150), 설치 화면(StoreLogo 50)
msix="$dir/../msix/Assets"
mkdir -p "$msix"
magick "$dir/icon-1024.png" -resize 44x44 "$msix/Square44x44Logo.png"
magick "$dir/icon-1024.png" -resize 150x150 "$msix/Square150x150Logo.png"
magick "$dir/icon-1024.png" -resize 50x50 "$msix/StoreLogo.png"
magick "$dir/icon-1024.png" -resize 150x150 -background "#141517" -gravity center -extent 310x150 "$msix/Wide310x150Logo.png"

# Android: Android 8(API 26)부터는 android/res/mipmap-anydpi-v26의 adaptive icon(벡터, 손으로 옮김)을 쓰고,
# 그 아래 버전은 이 PNG를 쓴다. dx가 Android 빌드에 아이콘을 넣지 않아 scripts/android.sh가 넣는다
for spec in mdpi:48 hdpi:72 xhdpi:96 xxhdpi:144 xxxhdpi:192; do
  density="${spec%%:*}" size="${spec##*:}"
  mkdir -p "$dir/android/res/mipmap-$density"
  magick "$dir/icon-1024.png" -resize "${size}x${size}" -alpha off "$dir/android/res/mipmap-$density/ic_launcher.png"
done

echo "아이콘을 만들었습니다: $dir"
