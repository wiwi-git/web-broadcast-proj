# 04. 서명 키와 릴리스 빌드

Status: resolved (2026-12-08, 업로드 키로 서명한 0.1.6 AAB·APK를 만듦)
Blocked by: 01

## 왜

원스토어는 private key로 서명하지 않은 APK를 반려한다. 같은 키로 나중에 Google Play에도 낸다.

## 할 일

- 업로드 키(keystore)를 만든다. **저장소에 넣지 않는다.** 보관 위치와 비밀번호 관리는 사용자와 정한다(키를 잃으면 앱을 업데이트할 수 없다).
- `dx bundle --platform android --release`로 AAB(또는 서명된 APK)를 만들고 서명한다. AAB로 한 번 올리면 원스토어에서 APK로 되돌릴 수 없으니, 무엇으로 낼지 정해 적는다.
- versionCode/versionName을 `app/Cargo.toml` 버전(0.1.6)과 맞추는 방법을 정한다.
- 가능하면 빌드 스크립트(`app/scripts/android-release.sh` 같은 이름)로 묶는다. CI에 넣을지는 나중에 정한다.

## 끝난 기준

- 서명된 릴리스 파일이 나오고, `apksigner verify`(AAB는 `jarsigner -verify`)가 통과한다.
  → 업로드 키로 **통과** (아래 "업로드 키로 만든 0.1.6"). 그 전에 시험용 키(`CN=Test Only`)로 과정을 먼저 확인했다.

## 한 것

### 빌드 스크립트 `app/scripts/android.sh release`

`dx bundle` 대신 `dx build --release`로 Rust 라이브러리와 Gradle 프로젝트를 만들고, 이름·versionCode·아이콘·MainActivity를 고친 뒤
`./gradlew bundleRelease assembleRelease`로 서명 전 AAB와 APK를 만든다. 그다음 업로드 키로 서명한다.

- AAB: `jarsigner` (SHA256withRSA), 끝나면 `jarsigner -verify`로 "jar verified" 확인
- APK: `zipalign -p 4` → `apksigner sign` → `apksigner verify`
- 결과: `app/dist/DuseLive-<버전>.aab`, `app/dist/DuseLive-<버전>.apk` (`app/dist/`는 git 제외)
- 키 정보는 환경 변수로 받는다: `ANDROID_KEYSTORE`(파일 경로, 필수), `ANDROID_KEY_ALIAS`(기본 `upload`), `ANDROID_KEYSTORE_PASS`.
  비밀번호가 없으면 macOS 키체인의 일반 암호 항목 `duse-live-android-upload`를 읽고, 그것도 없으면 터미널에서 묻는다.
  비밀번호는 Gradle 설정이나 `Dioxus.toml`에 적지 않는다(dx의 `[bundle.android]` 서명 설정은 비밀번호를 평문으로 적어야 해서 쓰지 않았다).

### 버전 번호

- versionName = `Cargo.toml`의 `version` (0.1.6)
- versionCode = 주 × 10000 + 부 × 100 + 수 → **0.1.6 = 106**, 0.2.0 = 200, 1.0.0 = 10000. 스토어는 versionCode가 커져야 업데이트로 받는다.
  수(patch)나 부(minor)가 100 이상이 되면 이 규칙이 깨진다.

### 시험용 키로 확인한 것 (2026-12-08)

- `apksigner verify`: v2·v3 서명 통과 (minSdk 24라 v1은 필요 없음)
- `jarsigner -verify` AAB 통과
- `aapt2 dump badging`: `com.webbroadcast.app`(처음 빌드. 지금은 `dev.duse.live.app`, 아래 네 번째 빌드), versionCode 106, versionName 0.1.6, minSdk 24, targetSdk 36, 이름 `Duse Live`, 권한 INTERNET·CAMERA·RECORD_AUDIO, 네이티브 `arm64-v8a`
- `zipalign -c -P 16`: 16KB 정렬 통과. `libmain.so`의 LOAD 정렬 `0x4000`
- 크기: AAB 약 12.5MB, APK 약 12.2MB (디버그 APK는 약 90MB)
- 릴리스 APK(R8 축소 켬)를 API 34·36 에뮬레이터에 설치해 실행, 동영상 재생, 뒤로 가기 확인
- 시험용 키와 그 키로 서명한 파일은 `app/dist/`에서 치웠다(세션 임시 폴더에만 있다)

## 업로드 키 (2026-12-08, 사용자가 정함)

- 키 파일: `~/.android-keys/duse-live-upload.jks` (폴더 권한 700, 파일 600). PKCS12, 별칭 `upload`, RSA 4096, 유효 10000일, `CN=Duse Live`
- 비밀번호: 사용자가 터미널에서 직접 입력했다(에이전트는 모른다). macOS 키체인 일반 암호 항목 `duse-live-android-upload`에 같은 값이 있어 `android.sh release`가 읽는다.
- 인증서 SHA-256 지문: `53:70:94:62:43:ef:40:da:92:99:6d:78:f4:9e:75:dc:d6:7c:e2:ad:d1:72:44:8a:81:c2:de:0a:73:56:31:88`
  (원스토어·Play 콘솔이 지문을 보여 주면 이것과 같은지 본다)
- **백업은 사용자 몫**: 비밀번호 관리자에 비밀번호, 맥 밖 한 곳 이상에 키 파일

## 업로드 키로 만든 0.1.6 (2026-12-08)

```bash
ANDROID_KEYSTORE=~/.android-keys/duse-live-upload.jks app/scripts/android.sh release
```

| 파일 | 크기 | SHA-256 |
|---|---|---|
| `app/dist/DuseLive-0.1.6.apk` | 12.2MB | `c905d20d3ee095563146283153668a5d4c919c2b351be2793018b69e26dc9e10` |
| `app/dist/DuseLive-0.1.6.aab` | 12.5MB | `a14ff447a3edcd1fd49935ec3801f2ca8f7817552defb59d31761e51011d54f5` |

네 번째 빌드: **패키지 이름을 `dev.duse.live.app`으로 바꿨다**(`Dioxus.toml`의 `identifier`). 서비스 주소 live.duse.dev를 뒤집은 것. 원스토어에 올리기 전이라 바꿀 수 있었다. 서명 인증서, versionCode 106, targetSdk 36, 16KB 정렬은 같다. 에뮬레이터에 설치해 실행, 크래시 없음.
- 데스크톱·iOS의 데이터 폴더 이름은 `com.webbroadcast.app` 그대로 둔다(바꾸면 이미 설치한 Windows·Mac 앱의 로그인이 풀린다). Android만 경로가 패키지 이름을 따라 `/data/data/dev.duse.live.app/files`다(`app/src/storage.rs`).
- Windows Store 앱의 패키지 이름은 Partner Center가 정한 `8458D277.DuseLive`라서 상관없다. 딥링크 스킴 `webbroadcast://`도 그대로다.

세 번째 빌드(14:2x, APK `0aa011d7…e4fc`, AAB `5d3ec858…99ee`, 옛 패키지): 액티비티 재생성 크래시를 고친 매니페스트(`configChanges` 확장, `launchMode="singleTask"`, issues/02 "4.")를 넣었다. 서명 인증서는 같다.
두 번째 빌드(12:52, APK `25792ab4…86df`, AAB `a1fc308e…51c2`)는 커밋 `47f0a98`(채팅 안내 문구, 접근권한 안내 화면)로 다시 빌드한 것이다. 원스토어에 올리기 전이라 버전은 0.1.6 그대로 두었다.
`libmain.so`에 새 문구(`permission-notice-v1`, `chat-notice`)가 들어 있는 것을 확인했다. 처음 빌드(12:16, 커밋 `c646437`)의 해시는 APK `c7c800a6…0da`, AAB `0b2ef3e4…83f`였고 그 파일은 덮어썼다.

- `apksigner verify`: v2·v3 통과, 서명자 `CN=Duse Live`. `jarsigner -verify` AAB: jar verified
- versionCode 106, versionName 0.1.6, minSdk 24, targetSdk 36, 이름 Duse Live, arm64-v8a, 16KB 정렬 통과
- API 34 에뮬레이터에 설치해 실행, 동영상 재생, 뒤로 가기(앱이 죽지 않음) 확인
- 운영 서버 주소(`https://live.duse.dev`)로 빌드했다. 원스토어에는 APK를 올린다(아래 2번)

## 정한 것

### 1. 업로드 키 보관 위치와 비밀번호 → 아래 제안대로 정함

키를 잃거나 비밀번호를 잊으면, 원스토어에 내 키로 서명해 올린 앱은 **영영 업데이트할 수 없다**(새 패키지 ID로 다시 내야 함).

제안:
- 키 파일: `~/.android-keys/duse-live-upload.jks` (저장소 밖, 권한 600)
- 비밀번호: macOS 키체인의 `duse-live-android-upload` 항목(스크립트가 바로 읽음) + 비밀번호 관리자에 한 벌
- 백업: 키 파일을 저장소·맥 밖 한 곳 이상(비밀번호 관리자의 첨부 파일, 암호화한 USB 등)에 둔다
- 키 만드는 명령(사용자가 터미널에서 직접 실행, 비밀번호를 두 번 묻는다):

  ```bash
  mkdir -p ~/.android-keys && chmod 700 ~/.android-keys
  keytool -genkeypair -keystore ~/.android-keys/duse-live-upload.jks -storetype PKCS12 -alias upload -keyalg RSA -keysize 4096 -validity 10000 -dname "CN=Duse Live"
  security add-generic-password -s duse-live-android-upload -a "$USER" -w
  ```

  유효 기간 10000일(약 27년). Google Play는 2033년 이후까지 유효한 키를 요구한다.

### 2. 원스토어에 무엇으로 낼지: **서명한 APK를 권한다**

- AAB로 내면 원스토어가 기기별 APK를 만들어 서명해야 하므로 원스토어 앱 서명(원스토어가 만든 키 또는 내 키를 PEPK로 올림)을 써야 한다. 한 번 AAB로 올리면 APK로 되돌릴 수 없다.
- APK로 내면 내가 서명한 그대로 배포된다. 지금은 arm64 하나뿐이라 AAB의 크기 이점(기기별 분할)도 거의 없다.
- Google Play는 새 앱에 AAB만 받는다. 같은 스크립트가 AAB도 만들어 두므로 그때 쓴다. Play App Signing에서 Google이 앱 서명 키를 만들면 원스토어 APK와 서명이 달라져, 한 폰에서 스토어를 바꿔 업데이트할 수는 없다(보통 문제 없음). 같게 하려면 Play에 이 키를 앱 서명 키로 올린다.

## 못 한 것

- CI(GitHub Actions)에서 Android 빌드: 키를 CI 비밀값으로 넣어야 해서 나중에 정한다

## 영상 메모

- MS Store는 Microsoft가 서명해 주지만, 원스토어·Play는 **내 키**가 앱의 신분증이다. 키를 잃으면 업데이트가 막힌다.
- 디버그 APK 90MB → 릴리스 12MB: Rust 디버그 정보와 R8 축소의 차이.
- versionCode를 버전 문자열에서 계산하는 규칙(0.1.6 → 106).
