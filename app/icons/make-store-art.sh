#!/usr/bin/env bash
# Partner Center "Microsoft Store 로고"에 올릴 이미지를 로고 원본(app/icons/logo.svg)으로 만든다.
# macOS에서 실행한다 (Google Chrome, ImageMagick 필요). 글자를 그리려고 Chrome(헤드리스)으로 찍는다.
#
#   app/icons/make-store-art.sh
#
# 만드는 파일 (app/icons/store/):
#   poster-1440x2160.png, poster-720x1080.png   9:16 포스터 아트 (Xbox에 필요, Windows에서도 기본 로고로 쓰임)
#   box-2160x2160.png, box-1080x1080.png        1:1 박스 아트
#   tile-300.png, tile-150.png, tile-71.png      Store 표시 이미지 (앱 타일 아이콘)
#   onestore-feature-1024x578.png               원스토어 그래픽 이미지 (메인 화면 배너)
#   onestore-icon-512.png                       원스토어 대표 아이콘
set -euo pipefail

dir="$(cd "$(dirname "$0")" && pwd)"
out="$dir/store"
work="$(mktemp -d)"
trap 'rm -rf "$work"' EXIT
chrome="/Applications/Google Chrome.app/Contents/MacOS/Google Chrome"
mkdir -p "$out"
# 로고를 HTML 안에 바로 넣는다 (파일로 두면 찍기 전에 안 불러와질 때가 있다)
logo="$(grep -v '<!--' "$dir/logo.svg" | tr -d '\n')"

# 큰 크기로 한 번 찍고 작은 크기는 줄여서 만든다
shoot() { # html 이름, 가로, 세로, 결과 파일
  "$chrome" --headless --disable-gpu --hide-scrollbars --force-device-scale-factor=1 \
    --window-size="$2,$3" --screenshot="$work/$1.png" "file://$work/$1.html" >/dev/null 2>&1
  magick "$work/$1.png" -crop "$2x$3+0+0" +repage -alpha off "$4"
}

page() { # html 이름, 가로, 세로, 로고 크기, 제목 글자 크기, 부제 글자 크기, 부제(빈 문자열이면 없음)
  cat > "$work/$1.html" <<HTML
<!doctype html><meta charset="utf-8">
<style>
  html, body { margin: 0; width: $2px; height: $3px; overflow: hidden; }
  body {
    display: flex; flex-direction: column; align-items: center; justify-content: center; gap: $(($4 / 8))px;
    background: linear-gradient(135deg, #1b3a2e 0%, #141517 60%);
    font-family: "Apple SD Gothic Neo", "Helvetica Neue", sans-serif; color: #f1f2f4;
  }
  svg { width: $4px; height: $4px; border-radius: $(($4 * 22 / 100))px; }
  h1 { margin: 0; font-size: $5px; font-weight: 800; letter-spacing: -0.02em; }
  h1 span { color: #00d68f; }
  p { margin: 0; font-size: $6px; color: #9a9ca3; font-weight: 600; }
</style>
$logo
<h1>Duse <span>Live</span></h1>
$( [ -n "$7" ] && echo "<p>$7</p>" )
HTML
}

page poster 1440 2160 760 200 76 "카메라로 바로 시작하는 라이브 방송"
shoot poster 1440 2160 "$out/poster-1440x2160.png"
magick "$out/poster-1440x2160.png" -resize 720x1080 "$out/poster-720x1080.png"

page box 2160 2160 1000 260 0 ""
shoot box 2160 2160 "$out/box-2160x2160.png"
magick "$out/box-2160x2160.png" -resize 1080x1080 "$out/box-1080x1080.png"

# 타일은 글자 없이 로고만. 앱 아이콘과 같은 그림이다
for size in 300 150 71; do
  magick "$dir/icon-1024.png" -resize "${size}x${size}" -alpha off "$out/tile-$size.png"
done

# 원스토어: 그래픽 이미지 1024x578, 대표 아이콘 512x512 (JPG/PNG)
page feature 2048 1156 520 150 56 "카메라로 바로 시작하는 라이브 방송"
shoot feature 2048 1156 "$work/feature.png"
magick "$work/feature.png" -resize 1024x578 "$out/onestore-feature-1024x578.png"
magick "$dir/icon-1024.png" -resize 512x512 -alpha off "$out/onestore-icon-512.png"

echo "Store 로고 이미지를 만들었습니다: $out"
