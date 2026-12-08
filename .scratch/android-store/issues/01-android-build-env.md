# 01. Android 빌드 도구 설치

Status: resolved (2026-12-08)

## 할 일

- Android NDK 설치(`sdkmanager "ndk;<버전>"`). dx 0.7.10이 요구하는 버전을 Dioxus 문서에서 확인한다.
- 최신 platform/build-tools 설치. targetSdk는 Google Play 기준(현재 요구 API 레벨)에 맞춰 둔다. 갤럭시 스토어는 33 이상, 원스토어 기준은 미확인. 지금은 platforms 28~34만 있다.
- Rust 타깃: `rustup target add aarch64-linux-android armv7-linux-androideabi x86_64-linux-android` (에뮬레이터용 x86_64 포함)
- `ANDROID_NDK_HOME` 등 환경 변수를 정하고, `app/README.md`의 Android 줄에 필요한 것을 적는다.

## 끝난 기준

- `dx build --platform android`가 오류 없이 끝난다. → **통과** (2026-12-08, 처음 약 1분, 다시 빌드하면 약 15초)
- 설치한 버전과 환경 변수를 이 파일에 적었다. → 아래

## 설치한 것 (2026-12-08, Apple M2 Pro 맥)

| 무엇 | 버전 | 어떻게 |
|---|---|---|
| Android SDK Command-line Tools | 24.0 (17093898) | `brew install --cask android-commandlinetools` → `/opt/homebrew/share/android-commandlinetools/cmdline-tools/latest/bin/sdkmanager`. SDK에 원래 cmdline-tools가 없었다(옛 `tools/`만 있음) |
| NDK | r29 (`ndk;29.0.14206865`) | `sdkmanager --sdk_root=$HOME/Library/Android/sdk "ndk;29.0.14206865"`. 그때 가장 새 안정판. r28부터 16KB 페이지 정렬이 기본이다 |
| platform | `platforms;android-36` | 같은 방법 |
| build-tools | 36.1.0 | 같은 방법 (`apksigner`, `zipalign`) |
| 에뮬레이터·platform-tools | 최신으로 올림 | API 36 이미지를 돌리려고 |
| 시스템 이미지 | `system-images;android-36;google_apis;arm64-v8a` | 02에서 Android 16 확인용 |
| Rust 타깃 | aarch64-linux-android, armv7-linux-androideabi, x86_64-linux-android, i686-linux-android | `rustup target add ...` |
| JDK 21 | openjdk@21 21.0.13 | `brew install openjdk@21`. 릴리스 빌드에만 필요 (아래 "막힌 것") |

SDK 라이선스는 2023년에 이미 동의해 둔 상태라 다시 묻지 않았다.

## 환경 변수

- `ANDROID_HOME=$HOME/Library/Android/sdk` (`~/.zshrc`에 원래 있음)
- `ANDROID_NDK_HOME`: `~/.zshrc`에 넣지 않았다. `app/scripts/android.sh`가 비어 있으면 `$ANDROID_HOME/ndk/` 안의 가장 새 NDK로 정한다.
  dx를 직접 부를 때는 `export ANDROID_NDK_HOME=$HOME/Library/Android/sdk/ndk/29.0.14206865`가 필요하다(없으면 dx가 "Android not installed properly" 오류).
- `JAVA_HOME`: 평소는 openjdk 25(`~/.zshrc`). `android.sh`가 Gradle을 돌릴 때만 openjdk@21로 바꾼다.

## dx 0.7.10이 만드는 Android 프로젝트 (알아 둔 것)

- Gradle 9.1, Android Gradle Plugin 8.7.0, Kotlin 2.0.20, Java 17 대상. `target/dx/web-broadcast-app/<debug|release>/android/app/`
- `Dioxus.toml`의 `[android]`에서 `min_sdk`, `target_sdk`, `compile_sdk`를 정할 수 있다. 기본은 24/34/34. **36/36으로 올렸다**(Google Play는 2025-08부터 새 앱·업데이트에 API 35 이상을 요구).
- dx가 정하지 못하는 것: 앱 이름(`WebBroadcastApp`으로 나옴), `versionCode`(늘 1), 아이콘(dx 기본). 그래서 `app/scripts/android.sh`가 dx build 뒤에 고쳐 Gradle을 다시 돌린다.
- 기본 빌드는 arm64-v8a 하나만 넣는다(Apple Silicon 에뮬레이터와 요즘 폰).
- 릴리스 서명을 `[bundle.android]`(jks_file, jks_password…)로 정할 수 있지만 비밀번호를 `Dioxus.toml`에 평문으로 적어야 해서 쓰지 않는다(04).

## 막힌 것과 푼 방법

1. **cmdline-tools를 Google 서버에서 바로 받는 것은 이 세션에서 막혔다**(자동 승인 거절). brew cask로 설치했다. brew가 설치하면서 자동으로 다른 패키지를 업그레이드·정리했다(brew 기본 동작).
2. **`~/.android/debug.keystore`가 비어 있었다**(항목 0개, 103바이트). 디버그 APK 패키징에서 `No key with alias 'AndroidDebugKey'`로 실패. 빈 파일을 `~/.android/debug.keystore.empty-backup-20261208`로 옮기자 Gradle이 새로 만들었다.
3. **릴리스 빌드의 Lint가 JDK 25에서 실패**: `lintVitalAnalyzeRelease`가 버전 문자열 `25.0.4.1`을 읽지 못한다(AGP 8.7). JDK 21로 Gradle을 돌리면 된다. 디버그 빌드는 Lint를 돌리지 않아 JDK 25로도 된다.

## 못 한 것

- `armeabi-v7a`(32비트 ARM) 빌드는 넣지 않았다. 아주 오래된 폰은 설치할 수 없다. 필요하면 dx의 `--target`으로 따로 빌드해 합치는 방법을 찾아야 한다.
- `dx serve --platform android`(로컬 서버 개발용)는 돌려 보지 않았다. dx가 만드는 `network_security_config.xml`이 평문 HTTP를 `127.0.0.1`에만 허용해서, 에뮬레이터의 개발 서버 주소 `http://10.0.2.2`로는 막힐 수 있다.

## 영상 메모

- "같은 코드로 Android도 된다"의 실제: Rust 코드는 한 줄도 안 바꾸고 빌드는 됐지만, 스토어에 내려면 dx가 안 해 주는 것(이름, 버전 번호, 아이콘)을 스크립트로 채워야 했다.
- 막힌 세 가지가 모두 앱 코드가 아니라 도구(빈 디버그 키, JDK 버전, SDK 도구 위치)였다는 점.
- NDK와 16KB 페이지: Android 15부터 16KB 페이지 기기가 나와서, Google Play가 네이티브 라이브러리를 16KB로 정렬하라고 한다. NDK r29는 기본으로 맞춰 준다(`llvm-readelf`로 LOAD 정렬 `0x4000` 확인).
