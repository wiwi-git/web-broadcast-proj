# 03. Android 앱 아이콘

Status: resolved (2026-12-08)
Blocked by: 01

## 왜

dx(0.7)는 Android 빌드에 아이콘을 넣지 않아 지금은 dx 기본 아이콘이다. 원스토어 등록과 심사 화면에서 바로 보인다.

## 할 일

- 로고 원본 `app/icons/logo.svg`로 Android 런처 아이콘(mipmap 각 밀도, 가능하면 adaptive icon의 전경·배경)을 만든다. `app/icons/make-icons.sh`에 이어 붙인다.
- 빌드 결과에 넣는 방법을 정한다. iOS의 `scripts/ios-device.sh`처럼 빌드 뒤 리소스를 넣는 스크립트가 필요할 수 있다.
- 앱 이름(런처 아래 글자)이 Duse Live로 보이는지 확인한다.

## 끝난 기준

- 에뮬레이터 홈 화면에서 Duse Live 로고와 이름이 보인다(스크린샷). → `shots/11-drawer.png` (API 34 앱 서랍, 동그란 마스크 안에 초록 화면·재생 버튼·빨간 점, 아래 "Duse Live")

## 한 것

`app/icons/android/res/` (git에 넣을 파일):

| 파일 | 무엇 |
|---|---|
| `mipmap-anydpi-v26/ic_launcher.xml` | Android 8(API 26)+ adaptive icon. 배경 색 + 전경 벡터. 테마 아이콘(Android 13+)용 `monochrome`도 같은 전경을 쓴다 |
| `drawable/ic_launcher_foreground.xml` | 전경 벡터. `logo.svg`의 경로를 VectorDrawable로 손으로 옮겼다(배경 사각형만 뺌). 108dp 캔버스 가운데에 로고를 68dp로 놓아 런처가 원·둥근 사각형 어느 모양으로 잘라도 빨간 점까지 보인다(안전 영역 지름 66dp) |
| `values/ic_launcher_background.xml` | 배경 색 `#141517` (로고 배경과 같다) |
| `mipmap-{m,h,xh,xxh,xxxh}dpi/ic_launcher.png` | Android 7 이하(API 24~25)용 48~192px PNG. `make-icons.sh`가 `icon-1024.png`에서 만든다 |

- `app/icons/make-icons.sh` 끝에 PNG 만드는 부분을 붙였다. 이번에는 다른 아이콘 파일이 다시 써지지 않게 그 부분만 따로 실행했다.
- 넣는 방법: `app/scripts/android.sh`가 dx build 뒤 dx 기본 아이콘(같은 이름의 `.webp`, `drawable-v24/ic_launcher_foreground.xml`)을 지우고 위 파일을 복사한 다음 Gradle을 다시 돌린다.
- 앱 이름: 같은 스크립트가 `res/values/strings.xml`의 `app_name`을 `Duse Live`로 쓴다. 릴리스 APK의 `aapt2 dump badging`에서 `application-label:'Duse Live'` 확인.

## 왜 벡터로 옮겼나

`qlmanage`(Quick Look)로 SVG를 PNG로 그리면 투명 배경이 흰색으로 칠해져서 adaptive icon 전경(투명 배경이어야 함)을 만들 수 없었다. 로고가 경로 세 개뿐이라 VectorDrawable로 옮기는 편이 간단하고, 어느 해상도에서도 선명하다.
**로고를 바꾸면 `ic_launcher_foreground.xml`도 손으로 같이 고쳐야 한다**(파일 맨 위 주석에 적어 둠).

## 막힌 것

- dx가 다시 빌드할 때 `res/`를 비우지 않아서, 지난번에 넣은 `ic_launcher.png`와 dx의 `ic_launcher.webp`가 겹쳐 Gradle이 "Duplicate resources"로 실패했다 → dx build 전에 생성된 `res/`를 지운다.
- dx가 먼저 돌린 Gradle의 증분 리소스 병합이 지운 파일을 기억해 `drawable/ic_launcher_foreground not found`가 났다 → 다시 빌드하기 전에 `./gradlew clean`.

## 못 한 것

- 원스토어 콘솔에 올리는 스토어용 아이콘(512×512 등)은 콘솔에서 규격을 본 뒤 06에서 만든다. `icons/icon-1024.png`를 줄이면 된다.
- 삼성 One UI 런처의 실제 모양은 05(실기기)에서 본다.

## 영상 메모

- 아이콘 하나에 파일이 9개: 밀도별 PNG 5장 + adaptive icon(배경·전경) + 테마 아이콘.
- adaptive icon의 "안전 영역": 108dp 중 가운데 66dp만 어느 런처에서나 보인다. 빨간 점이 잘리지 않게 크기를 맞춘 장면.
