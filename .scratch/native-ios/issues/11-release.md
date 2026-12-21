# 11 배포

Status: ready-for-human
Blocked by: 01–10

- 아이콘(app/icons/icon-1024.png), PrivacyInfo.xcprivacy(app/ios에서 옮김), ITSAppUsesNonExemptEncryption = NO.
- 버전은 지금 App Store판보다 높게. 심사 메모와 스크린샷(.scratch/ios-store/app-store-requirements.md).

## Comments

### 2026-12-19 준비한 것

- 아이콘: `app/icons/icon-1024.png`(알파 없음)를 AppIcon 한 장으로. 어둡게·색조 변형은 두지 않았다(지금 앱과 같다).
- `app/PrivacyInfo.xcprivacy`: 지금 앱 것에 UserDefaults 사유 CA92.1을 더했다(첫 실행 안내, 알림 설정에 쓴다).
- Info.plist: `ITSAppUsesNonExemptEncryption = NO`, 카메라·마이크 문구, webbroadcast URL 스킴, 배경 소리(audio). 아이폰 전용, 세로만.
- 버전 **0.2.0 (1)**. App Store판은 0.1.6(3)이다. 네이티브로 다시 만든 판이라 0.2로 올렸다.
- 최소 iOS **17.0**. App Store판(0.1.6)은 16.0이다. iOS 16 기기는 이 업데이트를 받지 못하고 0.1.6에 남는다(사용자 결정, spec).
- 푸시 권한 파일 `Config/app.entitlements`(aps-environment). 배포 서명 때 production으로 바뀐다.
- `scripts/release.sh`: archive와 App Store용 .ipa를 `build/release/`에 만든다. 올리기는 사람이 한다.

### 심사 메모 바꿀 곳 (초안)

- 4.2(D1): "웹뷰로 사이트를 띄우는 앱"이라는 걱정이 없어졌다. 화면을 모두 SwiftUI로 새로 만들었고, 라이브는 WebRTC로 재생·송출한다.
  메모에 "이번 버전은 네이티브(SwiftUI)로 다시 만든 판"이라고 적는다.
- 후원(3.1.1): 지금처럼 앱에는 후원 버튼·내역·알림이 없다(08 wontfix).
- 신고·차단·첫 실행 안내(1.2): 09에서 같은 기능을 다시 만들었다. 데모 계정과 반복 송출 방송 제목은 그대로.

### 아직 사람이 할 것 (ready-for-human)

- 실제 기기에서 01~10의 확인 목록(각 이슈의 "아직 확인하지 못한 것")을 몰아서 본다.
- `scripts/release.sh` 첫 실행(자동 서명이 배포 프로필과 Push를 가져오는지), TestFlight, 6.9형 스크린샷 새로 찍기(네이티브 화면이 달라졌다),
  App Store Connect의 새 버전 0.2.0과 심사 메모.

### 2026-12-21 TestFlight 첫 업로드

- **0.2.0 (1)** 을 App Store Connect에 올렸다(`BUILD_NUMBER=1 scripts/release.sh`로 archive·.ipa, 이어서 `destination=upload`로 exportArchive, Xcode 계정).
  - .ipa 확인: Apple Distribution 서명, `aps-environment = production`, `get-task-allow = false`.
  - 경고만 있었다: WebRTC.framework의 dSYM이 없어 심볼 업로드 실패(stasel 바이너리에 dSYM이 없다). 크래시 로그에서 WebRTC 안쪽 줄만 기호가 안 보인다.
  - 회원가입 다음 칸 이동 수정(12-21)까지 들어간 빌드다.
- 다음에 올릴 때는 같은 0.2.0이면 `BUILD_NUMBER=2`.
- 남은 것: 처리 끝나면 TestFlight로 설치해 방송 시작 알림 확인, 6.9형 스크린샷, 새 버전 0.2.0과 심사 메모.

### 2026-12-21 TestFlight 0.2.0 (2): 알림 누르기 크래시 수정

- 0.2.0 (1)에서 방송 시작 알림은 왔지만(사용자 확인), 알림을 누르자 크래시(폰 로그 app-2026-12-21-111842.ips).
  - 원인: `userNotificationCenter(_:didReceive:) async`. async 판은 끝난 뒤 시스템 completionHandler가 백그라운드 스레드에서 불려
    UIKit의 메인 스레드 검사(`_performBlockAfterCATransactionCommitSynchronizes`)에 걸린다.
  - 고침: willPresent·didReceive 모두 completionHandler 판으로, 메인 스레드에서 방송을 열고 completionHandler를 부른다.
  - 시뮬레이터 확인(`simctl push`, 같은 payload): 백그라운드에서 누르기, 앱을 끈 뒤 누르기 모두 그 계정의 라이브 화면이 열린다. 앱을 켠 상태에서 배너가 뜬다.
- **0.2.0 (2)** 업로드(11:28). Distribution 서명, aps-environment production.
- 사용자 확인(0.2.0(2), 폰): 알림 배너가 뜨고, 누르면 방송 화면으로 바로 간다.
- 헷갈린 것: Xcode 개발판도 0.2.0 (1)이라 TestFlight판과 겉으로 구분이 안 됐다. 개발판 sandbox 토큰은 운영 서버가 BadDeviceToken으로 지운다.
