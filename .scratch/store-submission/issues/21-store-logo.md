# 21. 새 로고와 Microsoft Store 로고 이미지 (2026-12-03)

## 왜

Partner Center의 Store 등록 정보에 "Microsoft Store 로고" 칸이 있다(9:16 포스터 아트, 1:1 박스 아트, 앱 타일 아이콘 300·150·71). 이미지를 만들려고 앱 아이콘을 살펴보니, 지금까지 쓰던 보라색 번개 아이콘은 **Vite 프로젝트 템플릿의 기본 파비콘(Vite 로고)** 이었다. 웹을 처음 만들 때 `web/public/favicon.svg`가 그대로 남았고, `app/icons/make-icons.sh`가 그 파비콘으로 앱·MSIX 아이콘을 만들었다.

다른 회사 로고를 앱과 Store 로고로 쓰면 지식재산권 정책(10.1) 때문에 심사에서 떨어질 수 있다. 그래서 Duse Live만의 로고를 새로 만들고, 같은 그림으로 모든 아이콘을 바꿨다.

## 새 로고

- 원본: `app/icons/logo.svg` (100×100 viewBox, 1024px)
- 모양: 초록 화면 테두리 안의 재생 버튼, 오른쪽 위에 빨간 "방송 중" 점
- 색: 웹 CSS 변수와 같다. 배경 `#141517`(bg), 초록 `#00d68f`(accent), 빨강 `#e5243b`(live)
- 웹 파비콘 `web/public/favicon.svg`는 같은 그림에 모서리만 둥글게(rx 22) 한 것이다.

## 바꾼 것

- `app/icons/make-icons.sh`: 파비콘을 흰 정사각형에 넣던 단계를 지우고 `logo.svg`를 바로 그린다. 넓은 타일(310×150) 배경을 흰색에서 로고 배경색으로 바꿨다. 옛 `app/icons/icon.svg`는 지웠다.
- 다시 만든 아이콘: `icon-1024.png`, `icon.ico`, `macos-1024.png`, `macos.icns`, `ios/AppIcon*.png`, `app/msix/Assets/*.png`
- `app/icons/make-store-art.sh` (새로): Chrome 헤드리스로 글자가 든 포스터·박스 아트를 찍고, 타일은 `icon-1024.png`를 줄여 만든다.
- `app/README.md`: 아이콘 원본 설명을 `icons/logo.svg`로 고쳤다.
- `web/public/og-image.png`(링크 미리보기)는 로고가 없는 글자 이미지라 그대로 두었다. `deploy/download/index.html`은 `/favicon.svg`를 쓰므로 웹을 배포하면 같이 바뀐다.

## Partner Center에 올릴 파일 (`app/icons/store/`)

| Partner Center 칸 | 파일 |
|---|---|
| 9:16 포스터 아트 720×1080 | `poster-720x1080.png` |
| 9:16 포스터 아트 1440×2160 | `poster-1440x2160.png` |
| 1:1 박스 아트 1080×1080 | `box-1080x1080.png` |
| 1:1 박스 아트 2160×2160 | `box-2160x2160.png` |
| 1:1 앱 타일 아이콘 300×300 | `tile-300.png` |
| 1:1 150×150 | `tile-150.png` |
| 1:1 71×71 | `tile-71.png` |

모두 PNG이고 1MB 이하다(제한: 포스터·박스 50MB, 타일 5MB). 포스터에는 "Duse Live"와 "카메라로 바로 시작하는 라이브 방송"을, 박스 아트에는 "Duse Live"만 넣었다.

## 남은 일

- **MSIX를 다시 빌드해야 한다.** 패키지 안 아이콘(시작 메뉴, 작업 표시줄, 설치 화면)이 바뀌었다. Store에 올릴 MSIX는 이 변경이 main에 들어간 뒤 다시 만든 것을 쓴다.
- 웹 파비콘은 운영에 배포해야 바뀐다.

## 확인

- 모든 이미지의 크기를 `magick identify`로 확인했다.
- 포스터, 박스 아트, 타일, macOS 아이콘, 넓은 타일을 눈으로 확인했다.
- 처음에는 `logo.svg` 주석에 `--`가 들어 있어 XML 오류가 났고, Quick Look이 오류 화면을 아이콘으로 찍었다. 주석을 고치고 `xmllint`로 검사한 뒤 다시 만들었다.

## 영상 메모

1. "템플릿 파비콘이 앱 아이콘이 되어 있었다": 프로젝트를 만들 때 생긴 기본 파일이 Store 심사 직전까지 남아 있던 이야기
2. 로고 하나(`logo.svg`)에서 웹 파비콘, iOS·macOS·Windows 아이콘, MSIX 타일, Store 포스터까지 스크립트로 뽑는 흐름
3. SVG 주석 안의 `--`가 XML 오류가 된 실수
