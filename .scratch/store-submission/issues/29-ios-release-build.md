# 29. iOS 릴리스 빌드: 운영 서버, 아이콘 에셋 카탈로그, 개인정보 매니페스트

Status: resolved for unsigned build (2026-12-09, 브랜치 `ios-release-build`). 배포 서명·업로드는 Apple Developer Program 가입 뒤

iOS App Store 체크표의 다음 항목을 다룬다.
- B2 릴리스 빌드
- B4 아이콘
- R5 개인정보 매니페스트
- R6 수출 규정
- C9 아이폰 전용
- B3(배포 서명) 중 스크립트 쪽

## 만든 것

- `app/scripts/ios-release.sh`: 운영 서버(`https://live.duse.dev`)를 보는 iOS 릴리스 앱을 `app/dist/ios/Duse Live.app`에 만든다.
  - `DIST_IDENTITY`(Apple Distribution 인증서)와 `DIST_PROFILE`(App Store 프로비저닝 프로파일)을 주면 서명해 `.ipa`까지 만든다.
  - 프로파일의 앱 ID가 `dev.duse.live.app`이 아니면 멈춘다.
- `app/ios/PrivacyInfo.xcprivacy`: 개인정보 매니페스트.
  - 추적은 없다.
  - 모으는 데이터: 이메일, 회원 id, 사진·동영상, 소리, 그 밖의 사용자 콘텐츠. 모두 계정에 연결되고 앱 기능에만 쓴다.
  - 필수 사유 API: 파일 시각(stat 등), 사유 C617.1.

## dx(0.7.10)가 만든 iOS 앱에서 고친 것

| 문제 | 고침 |
|---|---|
| 홈 화면 이름이 `WebBroadcastApp` | `CFBundleDisplayName`과 `CFBundleName`을 `Duse Live`로 |
| 아이콘이 PNG 몇 장과 `CFBundleIconFiles`뿐 (업로드 검증에서 거절될 수 있음) | `actool`로 `icons/icon-1024.png`(알파 없음)에서 `Assets.car`를 만들고 `CFBundleIconName = AppIcon` |
| 없는 `LaunchScreen` 스토리보드를 가리킴 | `UILaunchScreen`(빈 dict) |
| Info.plist에 `MinimumOSVersion`이 없고, 실행 파일의 최소 버전은 10.0 | `IPHONEOS_DEPLOYMENT_TARGET=16.0`으로 빌드하고 plist에도 16.0을 넣음. 둘이 다르면 스크립트가 멈춤 |
| 아이폰·아이패드 유니버설, 가로 화면 허용 | 아이폰만(`UIDeviceFamily = [1]`), 세로만. 아이패드 스크린샷과 아이패드 심사를 피한다 |
| 업로드가 보는 빌드 정보(DT*)가 없음 | Xcode와 SDK 버전에서 `DTXcode`, `DTSDKName`, `DTPlatformVersion` 등을 채움 |
| 수출 규정을 업로드마다 물음 | `ITSAppUsesNonExemptEncryption = false` (HTTPS, WebRTC 표준 암호화만 쓴다) |
| `dx bundle`이 서명 전 앱으로 .ipa를 만들려다 실패함 | `dx build`로 `.app`만 만들고 서명과 .ipa는 스크립트가 한다 |

## 확인

- `scripts/ios-release.sh`를 실행하면 exit 0으로 끝나고 `dist/ios/Duse Live.app`이 생긴다.
- Info.plist가 위 표와 같다.
- 실행 파일: arm64, platform IOS, minos 16.0.
- 운영 주소 `https://live.duse.dev`, `/hls`, `/whip`이 들어 있고 `localhost`나 LAN 주소는 없다.
- `PrivacyInfo.xcprivacy`가 `plutil -lint`를 통과한다.
- 못 한 것:
  - 서명(인증서와 프로파일이 아직 없다).
  - App Store Connect 업로드 검증.
  - 실기기 실행(device-testing 후반).
  - 이 빌드는 기기용(arm64-apple-ios)이라 시뮬레이터에서는 열리지 않는다.

## 남은 일 (사용자)

1. Apple Developer Program 가입.
2. App Store Connect에 앱 등록(번들 ID `dev.duse.live.app`).
3. Apple Distribution 인증서와 App Store 프로비저닝 프로파일을 만든다.
4. 아래처럼 실행한다.
   `DIST_IDENTITY="Apple Distribution: … (TEAMID)" DIST_PROFILE=~/Downloads/DuseLive_AppStore.mobileprovision BUILD_NUMBER=1 app/scripts/ios-release.sh`
5. Transporter로 업로드한다.
6. App Store Connect의 개인정보 라벨을 `PrivacyInfo.xcprivacy` 목록과 같게 적는다.

## 영상 메모

- "Rust로 만든 앱을 Xcode 프로젝트 없이 App Store에 올리기": Xcode가 대신해 주던 것(아이콘 카탈로그, 빌드 정보, 최소 OS)을 하나씩 손으로 채웠다.
