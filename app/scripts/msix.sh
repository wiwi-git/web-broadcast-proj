#!/usr/bin/env bash
# Microsoft Store에 올릴 MSIX 패키지를 만든다. Windows(Git Bash)에서 scripts/bundle-desktop.sh 다음에 실행한다.
#
#   app/scripts/bundle-desktop.sh && app/scripts/msix.sh
#
# 결과: app/dist/DuseLive-windows-x64.msix (서명하지 않음)
# - Store는 올린 패키지를 Microsoft 인증서로 다시 서명하므로 따로 서명하지 않는다. 그래서 이 파일은 PC에 바로 설치되지 않는다.
#   설치해 보려면 Partner Center에 올려 Store에서 받거나, 테스트 인증서로 서명해 설치한다.
# - bundle-desktop.sh가 만든 릴리스 빌드(운영 서버 주소가 들어간 실행 파일)를 그대로 담는다.
# - 매니페스트는 msix/AppxManifest.xml, 아이콘은 msix/Assets/ (icons/make-icons.sh가 만든다. 패키지 안에서는 Images/)
# 필요한 것: Windows SDK의 makeappx.exe (GitHub Actions의 windows-latest에 있다)
set -euo pipefail

app_dir="$(cd "$(dirname "$0")/.." && pwd)"
cd "$app_dir"

case "$(uname -s)" in
  MINGW* | MSYS* | CYGWIN*) ;;
  *)
    echo "Windows(Git Bash)에서 실행하세요: $(uname -s)" >&2
    exit 1
    ;;
esac

# Store는 버전의 마지막 자리를 0으로 요구한다: Cargo.toml의 0.1.0 → 0.1.0.0
version="$(sed -n 's/^version = "\(.*\)"/\1/p' Cargo.toml | head -1).0"

# dx가 만든 릴리스 실행 파일. 같은 폴더의 assets 등도 함께 담는다
exe="$(find target/dx -type f -name web-broadcast-app.exe -path '*release*' -printf '%T@ %p\n' 2>/dev/null | sort -n | tail -1 | cut -d' ' -f2-)"
[ -n "$exe" ] || { echo "릴리스 빌드를 찾지 못했습니다. 먼저 scripts/bundle-desktop.sh를 실행하세요." >&2; exit 1; }
build_dir="$(dirname "$exe")"

layout="target/msix-layout"
rm -rf "$layout"
mkdir -p "$layout"
cp -R "$build_dir"/. "$layout"/
find "$layout" -name '*.pdb' -delete
# 패키지 안에서는 Images 폴더에 둔다. dx 빌드 폴더에 이미 assets가 있어서, 대소문자를 가리지 않는 Windows에서
# Assets로 복사하면 assets/Assets 안으로 들어가 매니페스트가 아이콘을 찾지 못한다
mkdir -p "$layout/Images"
cp msix/Assets/*.png "$layout/Images/"
sed "s/__VERSION__/$version/" msix/AppxManifest.xml > "$layout/AppxManifest.xml"

makeappx="$(ls "/c/Program Files (x86)/Windows Kits/10/bin/"*/x64/makeappx.exe 2>/dev/null | sort -V | tail -1)"
[ -n "$makeappx" ] || { echo "makeappx.exe를 찾지 못했습니다. Windows SDK를 설치하세요." >&2; exit 1; }

mkdir -p dist
target="dist/DuseLive-windows-x64.msix"
rm -f "$target"
# Git Bash가 /d, /p 같은 인자를 경로로 바꾸지 않게 한다
MSYS_NO_PATHCONV=1 "$makeappx" pack /o /d "$(cygpath -w "$layout")" /p "$(cygpath -w "$target")"

echo "만들었습니다: app/$target (버전 $version, 실행 파일 $exe)"
