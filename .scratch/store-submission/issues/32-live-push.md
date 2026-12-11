# 32. 방송 시작 알림 (iOS 푸시) (2026-12-09)

Status: 코드 끝. 실제 발송은 Apple Developer 가입 뒤 APNs 키를 넣어야 시험할 수 있다

## 한 줄 요약

팔로우한 Channel(31번)이 방송을 시작하면 iOS 앱에 **"{채널 이름} 방송 시작"** 알림이 간다. 알림을 누르면 그 방송 화면이 열린다. App Store 4.2(최소 기능)에 대한 가장 흔한 답이 "웹에는 없는 푸시 알림"이라서 만들었다(30번 참고).

## 흐름

```text
앱: 처음 팔로우 → iOS 알림 권한 묻기 → 허용하면 기기 토큰 받기
앱: 로그인한 회원으로 PUT /api/push/devices {token, platform: IOS}
서버: BroadcastSync가 Broadcast를 PENDING → LIVE로 저장
      → BroadcastWentLive 이벤트
      → PushService: 팔로워들의 기기 토큰 → ApnsSender (HTTP/2, JWT ES256)
앱: 알림을 누름 → webbroadcast://live/{id} 와 같은 길(app_link)로 방송 화면
앱: 로그아웃 → DELETE /api/push/devices (이 기기로 앞 회원 알림이 오지 않게)
```

## 서버

| 무엇 | 어디 |
|---|---|
| 기기 토큰 테이블. 토큰 하나는 마지막 로그인 회원에게만 묶인다. 탈퇴하면 함께 지워진다 | `V17__create_device_token.sql`, `push/DeviceToken` |
| 등록·해제 API (로그인 필요) | `web/push/PushController` |
| 방송 시작 이벤트 | `broadcast/BroadcastWentLive`, `BroadcastSync` |
| 팔로워에게 보내기. Channel마다 5분 안에는 한 번만 보낸다(2026-12-09에 10분에서 줄임)(송출이 끊겼다 다시 시작할 때 알림이 쏟아지지 않게). 방송 동기화를 붙잡지 않도록 가상 스레드에서 보낸다 | `push/PushService` |
| APNs 발송. 410 또는 BadDeviceToken·Unregistered 응답이 오면 토큰을 지운다. 알림은 1시간이 지나면 버려진다(apns-expiration) | `push/ApnsSender` |
| 설정: `APNS_TEAM_ID`, `APNS_KEY_ID`, `APNS_PRIVATE_KEY`(.p8 내용), `APNS_TOPIC`(기본 dev.duse.live.app), `APNS_PRODUCTION`(기본 true). 키가 없으면 보내지 않는다 | `application.properties`, `ApnsProperties` |
| 운영 비밀 값 `apns` (선택). VM의 `.env`에 `APNS_TEAM_ID`, `APNS_KEY_ID`, `APNS_P8_FILE`(.p8 경로)를 넣고 `deploy/k3s/secrets.sh` | `k8s/base/server.yaml`, `deploy/env.example` |

알림 내용: 제목 `{채널 이름} 방송 시작`, 본문 `{방송 제목}`, 소리 기본. 데이터 `broadcastId`.

## 앱 (iOS만)

| 무엇 | 어디 |
|---|---|
| tao가 만든 `AppDelegate` 클래스에 알림 콜백 4개를 런타임으로 붙인다: 토큰 받음, 토큰 실패, 앱을 보고 있을 때 알림 띄우기, 알림 누름 | `app/src/push.rs` `install` (`app_link.rs`의 창 이벤트 처리기에서 처음 한 번) |
| 이미 알림을 허용한 기기는 앱을 켤 때마다 토큰을 다시 받는다 | `install` → getNotificationSettings |
| 권한 묻기: 처음 팔로우할 때 | `pages/channel.rs` `FollowButton` → `request_permission` |
| 로그인한 회원으로 토큰 등록. 회원이나 토큰이 바뀌면 다시 등록한다 | `use_push_registration` (Shell) |
| 로그아웃 전에 등록 해제 | `auth.rs` `log_out` |

안드로이드(FCM)와 데스크톱은 아직 알림이 없다. 팔로우는 모든 플랫폼에서 된다.

## 개인정보

- `web/src/pages/PrivacyPage.tsx`에 넣은 것:
  - 1항: "팔로우·방송 시작 알림"(팔로우 기록, 알림용 기기 토큰).
  - 5항: Apple 푸시 알림 서비스(미국)와 국외 이전 문단.
- 시행일은 #24가 바꾼 날짜를 따른다. 따로 바꾸지 않았다.
- App Store Connect의 앱 개인정보 응답에 할 일은 없다. 기기 토큰은 Apple이 말하는 "기기 ID"(광고 식별자 등)가 아니다. 팔로우 기록은 이미 응답에 넣은 "기타 사용자 콘텐츠"에 들어간다고 본다.

## 머지 순서와 주의

- 이 브랜치는 `follow`(31번) 위에서 만들었다. 팔로우 PR을 먼저 머지한다.
- 마이그레이션은 V15(차단, #23) → V16(팔로우) → V17(이 PR) 순서로 운영에 들어가야 한다.
- 앱 `Cargo.toml`의 iOS 의존성 줄은 `ios-app-feel`(30번)과 똑같이 넣어서, 그 부분은 충돌 없이 합쳐진다.
  - `Cargo.lock`은 충돌할 수 있다. 그러면 `cargo update -w`로 다시 만든다.
- 서명:
  - App ID(dev.duse.live.app)에 **Push Notifications** 기능을 켜고 프로비저닝 프로필을 다시 받아야 한다.
  - 그래야 프로필 권한에 `aps-environment`가 들어간다. `ios-release.sh`(#26)는 프로필의 권한으로 서명한다.
- 서버의 `APNS_PRODUCTION`:
  - 스토어·TestFlight 빌드는 true.
  - Xcode로 직접 설치한 개발 빌드의 토큰은 sandbox용이라 false여야 한다.

## 확인한 것

- 서버 테스트:
  - `PushTest` 5개:
    - 로그인과 토큰 형식 확인.
    - 팔로워 기기에만 보내고, 내용이 맞다.
    - 5분 안에는 다시 보내지 않는다(처음엔 10분).
    - 죽은 토큰을 지운다.
    - 기기가 마지막 회원에게 옮겨 가고, 앞 회원의 로그아웃이 지금 주인의 토큰을 지우지 않는다.
    - 알림 JSON 내용.
  - `ApnsSenderTest` 2개: 만든 EC 키(.p8과 같은 PKCS#8 PEM)로 JWT를 만들고 공개키로 검증한다. 키가 없으면 보내지 않는다.
  - 전체 테스트 `BUILD SUCCESSFUL`.
- 앱: `cargo check` iOS 기기·시뮬레이터, 웹, 데스크톱, 안드로이드 통과. 테스트 10개 통과.
- **확인하지 못한 것**: 실제 APNs 발송, 권한 창, 토큰 수신, 알림을 눌러 방송 화면이 열리는지. Apple Developer 가입과 기기가 필요하다.

## 기기에서 확인할 것

- [ ] 처음 팔로우하면 알림 권한 창이 뜬다. 두 번째부터는 뜨지 않는다
- [ ] 허용 뒤 서버 `device_token`에 토큰이 생긴다 (로그인한 회원으로)
- [ ] 다른 기기·웹에서 그 채널로 방송을 시작하면 2~4초 안에 알림이 온다 (BroadcastSync 주기 2초)
- [ ] 앱을 보고 있을 때도 배너가 뜬다
- [ ] 알림을 누르면 그 방송 화면이 열린다: 앱이 켜져 있을 때, 백그라운드일 때, 완전히 꺼져 있을 때
- [ ] 로그아웃하면 토큰이 지워지고 알림이 오지 않는다
- [x] 송출을 껐다 제한 시간 안에 다시 켜면 알림이 다시 오지 않는다 (2026-12-09 TestFlight, 10분 제한일 때 22:45~22:46 재시작 3번 모두 보내지 않음)

## Apple 계정 설정 (2026-12-09, Apple Developer 멤버십 갱신한 날)

계정(Team ID Q77G9L4656)을 살펴본 상태:

- App Store Connect에 앱이 하나도 없었다.
- 인증서는 Apple Development 하나뿐이었다(2027-08-24 만료). Apple Distribution은 없다.
- APNs 키 `FCMTutorial`(7H7CN44R6Q)이 있다. 팀 전체용이고 Sandbox와 Production을 모두 쓸 수 있다. 하지만 .p8 파일은 다시 받을 수 없다.

사용자가 승인한 것만 했다:

- [x] App ID 등록: `dev.duse.live.app`, 이름 Duse Live, Explicit, **Push Notifications 켬**. In-App Purchase는 기본으로 켜져 있다.

이어서 사용자가 "전부다"로 승인해서 같은 날 모두 만들었다:

- [x] **Apple Distribution 인증서**: 만료 2027-12-09, 인증서 ID 449VH32THK.
  - 이 맥에서 `openssl`로 RSA 2048 키와 CSR을 만들었다(`~/.duse-secrets/dist.key`, `dist.csr`).
  - 받은 인증서는 `~/.duse-secrets/distribution.cer`. 공개키 모듈러스가 개인키와 같은지 확인했다.
  - 키와 인증서를 로그인 키체인에 넣었다. 키는 `-T /usr/bin/codesign`으로 codesign에 접근을 허용했다.
  - `security find-identity -v -p codesigning`에 `Apple Distribution: DAEYEON WI (Q77G9L4656)`가 나온다.
- [x] **App Store 프로비저닝 프로필** "Duse Live App Store": UUID 37da2772-f358-4095-9330-02c7780abb54, 만료 2027-12-09.
  - 권한: `aps-environment: production`, `application-identifier: Q77G9L4656.dev.duse.live.app`.
  - 저장 위치:
    - `~/.duse-secrets/DuseLive_AppStore.mobileprovision`
    - `~/Library/MobileDevice/Provisioning Profiles/<UUID>.mobileprovision`
  - 패널 브라우저의 다운로드가 디스크에 남지 않았다. 그래서 페이지에서 fetch로 받은 base64를 파일로 옮겼다. 원본과 SHA-256이 같은지 확인했다.
- [x] **APNs 키** "Duse Live APNs": Key ID **26MZPPN7BD**, Sandbox & Production, Team Scoped.
  - 키는 만들었지만 .p8은 **아직 받지 않았다**. .p8은 한 번만 받을 수 있는데, 패널 브라우저 다운로드는 디스크에 남지 않는다. 그래서 사용자가 자기 브라우저에서 받는다.
  - 받는 곳: developer.apple.com → Keys → Duse Live APNs → Download.
  - 받은 파일은 `~/.duse-secrets/AuthKey_26MZPPN7BD.p8`에 둔다(저장소 밖, 커밋 금지).
  - 운영 서버 설정: `APNS_TEAM_ID=Q77G9L4656`, `APNS_KEY_ID=26MZPPN7BD`, `APNS_P8_FILE=~/.duse-secrets/AuthKey_26MZPPN7BD.p8`로 `deploy/k3s/secrets.sh`를 실행한다.
- [x] **App Store Connect 앱**: Duse Live, iOS, 기본 언어 한국어, 번들 ID dev.duse.live.app, SKU duse-live-ios, 사용자 액세스 전체.
  - Apple ID **6845016458**. 상태는 "iOS 1.0 제출 준비 중"이다.

릴리스 빌드에서 서명하려면 (PR #26 `app/scripts/ios-release.sh`):

```bash
DIST_IDENTITY="Apple Distribution: DAEYEON WI (Q77G9L4656)" \
DIST_PROFILE="$HOME/.duse-secrets/DuseLive_AppStore.mobileprovision" \
app/scripts/ios-release.sh
```

- 스크립트는 프로필의 Entitlements로 서명하므로 `aps-environment`가 들어간다.
- 처음 codesign하면 macOS가 키체인 접근을 묻는다. "항상 허용"을 눌러야 다음부터 묻지 않는다.

남은 것:

- [x] .p8을 받아 운영 `apns` 비밀 값에 넣었다(2026-12-09, 사용자가 직접).
  - 사용자가 자기 브라우저에서 .p8을 받아 `~/.duse-secrets/`에 두었다.
  - VM의 `/opt/web-broadcast/AuthKey_26MZPPN7BD.p8`로 scp하고 권한을 600으로 했다.
  - 맥의 `secrets.sh`를 `ssh … bash -s`로 실행했다. 결과는 `secret/apns created`(DATA 3)이고, 나머지 Secret은 unchanged였다.
  - 알림을 보내는 코드는 #28을 배포해야 운영에 들어간다.
- [ ] App Store Connect 앱 정보를 채운다: 설명, 키워드, 스크린샷, 개인정보 URL, 연령 등급, 심사용 계정.
- [ ] #23 → #28 머지와 배포가 끝난 뒤, 서명한 .ipa를 올린다. 올리기는 Transporter 또는 `xcrun altool`로 한다.

## 머지와 운영 배포 (2026-12-09)

- #23(차단)을 squash로 머지했다(81d34c1).
- live-push에 main을 병합하면서 충돌 8개 파일을 풀었다:
  - 파일: ChannelController, ChannelResponse, ApiExceptionHandler, WithdrawalService, web api.ts·ChannelPage, app api·channel.
  - 차단과 팔로우를 함께 살렸다. 차단한 채널에는 "차단 해제"만 보이고, 아니면 팔로우와 차단 버튼이 함께 보인다.
  - 규칙 하나를 더했다: **차단하면 그 채널 팔로우가 끊긴다**(`BlockService.block` → `FollowService.unfollow`). 차단한 채널의 방송 시작 알림도 더는 오지 않는다. `FollowTest.blockingAChannelUnfollowsIt`로 확인했다.
  - 확인한 것: 서버 테스트 전체 통과, 웹 `tsc` 통과, 앱 `cargo check`(wasm, iOS) 통과.
- #28을 squash로 머지했다(6f84727).
- 배포 전에 운영 DB를 백업했다: VM의 `/opt/web-broadcast/backup-before-v17-20261209-1227.sql.gz`(권한 600).
- `deploy/k3s/deploy.sh`로 서버 이미지를 배포했다.
  - server와 worker만 다시 띄웠고, MediaMTX는 다시 띄우지 않았다.
  - Flyway V15·V16·V17이 성공했다.
  - server 파드에 `APNS_*` 환경 변수 3개가 들어갔다.
- 웹 빌드 `index-DDM4SS8C.js`를 `/var/www/live.duse.dev/`에 rsync했다.
- 운영에서 확인한 것:
  - health는 UP이다.
  - `/api/channels/{닉네임}` 응답에 followerCount·following·blocked가 있다.
  - `/api/follows`는 로그인하지 않으면 401이다.
- **확인하지 못함**: 실제 iPhone으로 알림을 받는 것. 서명한 빌드를 설치하고 팔로우한 채널이 방송을 시작해야 확인할 수 있다.

## 알림 제한 5분 (2026-12-09)

- PR #30을 머지하고 `deploy/k3s/deploy.sh`로 배포했다.
  - 새 server 파드 2개가 22:58~22:59 KST에 떴다.
  - health는 UP이고, apns secret은 그대로 있다.
- 기기 확인(TestFlight 0.1.6(2), 사용자 iPhone):
  - 앱이 백그라운드에 있을 때 알림이 오고, 누르면 방송 화면이 열린다.
  - **앱을 완전히 종료한 상태에서도** 알림이 온다.
  - Firebase 없이 서버가 APNs로 직접 보낸다.
