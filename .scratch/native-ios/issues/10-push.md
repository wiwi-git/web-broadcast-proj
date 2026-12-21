# 10 푸시 알림

Status: ready-for-human
Blocked by: 03

- APNs 토큰을 /api/push/devices에 등록·해제. 알림을 누르면 해당 방송을 연다.

## Comments

### 2026-12-19 구현

- Domain `PushRepository`, Data `RemotePushRepository`(PUT·DELETE /api/push/devices, platform IOS).
- Controllers `PushController`: 지금 앱 push.rs와 같은 흐름. 앱을 켤 때 이미 허용했으면 토큰을 다시 받고, 로그인한 회원으로 등록하고
  (회원·토큰이 바뀌면 다시), 로그아웃하기 전에 지운다(`SessionController.beforeLogOut`). 처음 팔로우할 때 권한을 묻는다.
  내 정보의 "알림"에서 끄면 등록을 지우고 기억한다. 키 `pushNotificationsDisabled`는 지금 앱과 같아서 업데이트해도 설정이 이어진다.
  `AppLink.liveBroadcastID`가 webbroadcast://live/{id}만 받는다(지금 앱 route.rs 테스트와 같은 경우).
- 앱: `AppModel`(앱에 하나), `AppDelegate`(기기 토큰, 앱을 보고 있을 때도 배너, 알림을 누르면 userInfo의 broadcastId),
  `AppRouter`(라이브 탭으로 바꾸고 그 방송을 연다), `onOpenURL`, `NotificationSystem`(UserNotifications).
- 설정: `Config/app.entitlements`의 aps-environment(배포 서명 때 production으로 바뀐다), Info.plist의 webbroadcast URL 스킴.

### 확인

- `swift test`: 106개 통과(PushController 7개, AppLink 1개). Release 빌드 경고 없음.

### 아직 확인하지 못한 것 (ready-for-human, 실제 기기)

- 시뮬레이터는 APNs 토큰을 받지 못한다. 실제 기기에서: 처음 팔로우할 때 권한 묻기 → 팔로우한 채널이 방송을 시작하면 알림 →
  누르면 그 방송이 열리는지(앱이 꺼져 있을 때도), 로그아웃한 계정의 알림이 오지 않는지, 내 정보에서 끄고 켜기,
  iOS 설정에서 꺼 두었을 때 "iOS 설정 열기". 자동 서명이 App ID의 Push Notifications를 쓰는지도 본다.
