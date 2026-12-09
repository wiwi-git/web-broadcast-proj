# 33. 첫 TestFlight 빌드 (iOS 0.1.6 빌드 1)

Status: in-progress

## 무엇을 했나 (2026-12-09)

### 1. 남은 PR 머지와 운영 배포

- #24(iOS 후원 숨김), #25(금칙어), #26(릴리스 스크립트)을 squash로 머지했다.
- #27(탭 바·공유·PiP)은 main과 충돌한 3개 파일을 풀고 머지했다.
  - 파일: `main.css`, `live.rs`, `videos.rs`.
  - 공유 버튼과 차단 버튼을 함께 둔다.
- 머지 전 확인:
  - 앱 `cargo check`: wasm, iOS, iOS 시뮬레이터, Android 통과.
  - 앱 테스트 11개, 서버 테스트 전체, 웹 `tsc` 통과.
- 운영 배포:
  - `deploy/k3s/deploy.sh`로 server·worker를 다시 띄웠다.
  - 웹 빌드 `index-CKU42ns7.js`를 올렸다.
  - 마이그레이션은 없었다. 금칙어 필터가 운영에 들어갔다.

### 2. 서명한 릴리스 빌드

```bash
DIST_IDENTITY="Apple Distribution: DAEYEON WI (Q77G9L4656)" \
DIST_PROFILE="$HOME/.duse-secrets/DuseLive_AppStore.mobileprovision" \
BUILD_NUMBER=1 app/scripts/ios-release.sh
```

- 결과 파일: `app/dist/ios/DuseLive-0.1.6-1.ipa` (3.9MB).
- 확인한 것:
  - Apple Distribution으로 서명되어 있다.
  - 권한에 `aps-environment: production`과 `beta-reports-active`가 있다.
  - Info.plist: `UIBackgroundModes = [audio]`, 최소 iOS 16.0.
  - 실행 파일이 UserNotifications와 AVFoundation 프레임워크를 링크한다.

### 3. App Store Connect API 키

- "API를 팀 내부 개발·테스트·보고에만 쓴다"는 액세스 요청 약관에 사용자 승인을 받고 동의했다.
- 팀 키 "Duse Live CI"를 만들었다.
  - 권한: 앱 관리(App Manager).
  - 키 ID: `7LN39NKUHT`.
  - Issuer ID: `672807e7-bbc6-40d6-a183-fc0b3511f379`.
- .p8은 사용자가 자기 브라우저에서 받아 `~/.duse-secrets/AuthKey_7LN39NKUHT.p8`에 두었다(권한 600, 저장소 밖).
  - APNs 키(`AuthKey_26MZPPN7BD.p8`)와는 다른 키다. APNs 키는 서버가 알림을 보낼 때 쓰고, 이 키는 업로드할 때 쓴다.

### 4. 업로드

```bash
API_PRIVATE_KEYS_DIR=$HOME/.duse-secrets xcrun altool --upload-app -t ios \
  -f app/dist/ios/DuseLive-0.1.6-1.ipa --apiKey 7LN39NKUHT --apiIssuer 672807e7-bbc6-40d6-a183-fc0b3511f379
```

- `--validate-app`: 오류 없음. 경고 1개가 있었다.
- `--upload-app`: `UPLOAD SUCCEEDED`, Delivery UUID `4d207cfb-fda5-4b9f-8b02-2060ac8cb615`.
- 경고 90725: 2027년 4월부터는 iOS 27 SDK(Xcode 27) 이상으로 빌드해야 올릴 수 있다. 지금 빌드는 iOS 26.2 SDK다.

## 다음 빌드

- 같은 버전을 다시 올리려면 `BUILD_NUMBER`를 키운다(2, 3, …).
- 버전을 바꾸려면 `app/Cargo.toml`의 `version`을 바꾼다.
- App Store에 제출할 때는 App Store Connect의 버전 이름(지금은 1.0)을 빌드 버전(0.1.6)과 맞춘다.

## 남은 것

- [x] TestFlight 처리가 끝났다. 업로드 2분 뒤 API의 `processingState`가 `VALID`가 되었다. 만료는 90일 뒤다. 수출 규정은 따로 묻지 않았다.
  - 처리 상태는 App Store Connect API로 확인했다. 키로 ES256 JWT를 만들어 `GET /v1/builds?filter[app]=6845016458`를 보낸다.
- [x] 내부 테스트 그룹 "내부 테스터"를 만들었다(2026-12-09).
  - 자동 배포를 켜 두어서, 새 빌드는 처리가 끝나면 이 그룹에 바로 들어간다. 빌드 0.1.6(1)도 연결되어 있다.
  - 팀 계정(계정 소유자) 하나를 테스터로 넣었다. 상태는 "초대됨"이다. Apple이 그 계정 메일로 초대를 보낸다.
- [ ] iPhone에 TestFlight 앱을 설치한다. 같은 Apple 계정으로 로그인하고, 초대 메일의 링크나 TestFlight 앱에서 Duse Live를 설치한다.
- [ ] 기기에서 확인할 것: 30번(탭 바·공유·PiP·백그라운드 소리) 목록, 32번(알림 권한·토큰·알림 수신·알림을 눌러 방송 열기) 목록.
