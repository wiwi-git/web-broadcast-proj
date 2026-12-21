# 12 App Store 0.2.0 등록 (네이티브 iOS 앱 업데이트)

Status: 심사 중 (2026-12-21 제출)

App Store에 나간 0.1.6(Tauri, 12-11 게시)을 네이티브(SwiftUI) 0.2.0으로 바꾼다. 새 앱이 아니라 **같은 앱의 새 버전**이다.
앱 정보(카테고리, 연령 등급, 개인정보 라벨, 가격, 판매 국가)는 0.1.6 때 넣은 것이 그대로 이어진다.
기준 문서: `.scratch/ios-store/app-store-requirements.md`(0.1.6 때 체크표), `.scratch/store-submission/issues/37-app-review-notes.md`(0.1.6 심사 메모).

## 준비 상태 (2026-12-21)

| 할 일 | 상태 | 누가 |
|---|---|---|
| 빌드: TestFlight 0.2.0 (2), Distribution 서명, push production | ✅ 업로드됨 | Claude |
| 실기기 확인(`.scratch/device-testing/issues/07`) | ✅ 넘긴 2개 제외 | 사용자·Claude |
| App Store Connect에서 새 버전 0.2.0 만들기, 빌드 2 고르기 | ✅ 버전은 사용자, 빌드 2 저장은 Claude | 사용자·Claude |
| 이번 버전의 새로운 기능(아래 초안) | ✅ 넣고 저장 | Claude |
| 스크린샷 다시 찍기(화면이 모두 바뀌었다) | ✅ 필수 6.3형 4장(iPhone 18 Pro, 1206×2622), Duo 7장. 대형 칸 옛 4장 지움 | Claude |
| 심사 메모 고치기(아래 초안) | ✅ 넣고 저장 | Claude |
| 개인정보 라벨 다시 보기 | ✅ 바꿀 것 없음 | 아래 |
| 심사 동안 운영 켜 두기, 24시간 소개 방송 켜기 | ✅ 소개 방송 켬(12-21 11:53, 서비스 영상 반복). 심사 끝까지 켜 둔다 | Claude |
| 제출 | ✅ 2026-12-21 심사에 넣음 | 사용자 |

## 0.1.6에서 달라진 것 (심사에 걸리는 것만)

- 4.2(웹 포장 앱) 걱정이 줄었다: 화면을 모두 SwiftUI로 새로 만들었고, 라이브는 WebRTC로 재생·송출한다. 0.1.6 메모의 "UI는 Rust, WKWebView" 문단을 바꾼다.
- 최소 iOS 16.0 → **17.0**. iOS 16 기기는 0.1.6에 남는다(사용자 결정).
- 메뉴 이름: "내 계정"이 없어지고 **"내 정보"** 하나. 신고·차단은 방송·동영상·채널 화면의 **더보기(⋯) 메뉴**, 댓글은 댓글 옆 ⋯.
- 업로드는 "동영상" 탭 위의 "업로드".
- 라이브도 PiP가 된다. 동영상 업로드는 앱을 나가도 이어진다(백그라운드 URLSession, UIBackgroundModes 필요 없음).
- 개인정보 라벨: 새로 모으는 것이 없다(이메일, 닉네임, 사용자 콘텐츠, 기기 푸시 토큰은 0.1.6과 같다). `PrivacyInfo.xcprivacy`에 UserDefaults 사유(CA92.1)만 더했다. 라벨은 그대로 둔다.

## 이번 버전의 새로운 기능 (한국어, 붙여 넣기용)

```text
앱을 처음부터 새로 만들었습니다.
- 더 빠르고 부드러운 라이브 시청과 방송
- 라이브도 화면 속 화면(PiP)으로 볼 수 있습니다
- 동영상을 올리는 중에 다른 앱으로 나가도 업로드가 이어집니다
- 내 정보에서 내 동영상(변환 중 포함)과 팔로우한 채널을 볼 수 있습니다
- 차단하면 목록과 댓글에서 바로 사라집니다
- 방송 시작 알림을 누르면 그 방송으로 바로 갑니다
```

"베타", "시범", "테스트" 같은 말은 쓰지 않는다(체크표 C1).

## 심사 메모 (영어, 붙여 넣기용, 0.1.6 메모를 고친 것)

```text
Version 0.2.0 is a full rewrite of the app in native SwiftUI. Live streams play and broadcast over WebRTC. The features are the same as 0.1.6; the screens are new.

Duse Live is a live broadcasting app: users watch live streams, chat, broadcast from the iPhone camera and microphone, and upload videos. All features need an internet connection to our server (https://live.duse.dev). The server stays up during the whole review.

So you can always check live viewing, our official channel runs a 24-hour intro broadcast ("Duse Live 24시간 소개 방송") at all times. It is regular content of the service, not a demo version of the app.

The app UI is in Korean. Main labels:
- Tabs: "라이브" = live, "동영상" = videos, "방송하기" = go live, "내 정보" = my account, "로그인" = sign in
- "신고" = report, "차단" = block, "팔로우" = follow, "업로드" = upload, "공유" = share

Sign-in: use the account in the Sign-In Information fields (email verified, can broadcast, upload and comment). Watching does not need an account.

How to test:
1. First launch shows a one-time notice that the app contains user-generated broadcasts, videos and chat. Tap "확인하고 시작" (confirm and start).
2. Watch: open "라이브" and tap the running broadcast. Videos are under "동영상".
3. Chat / comment: sign in, open a broadcast or video and post a message.
4. Broadcast: tap "방송하기", allow camera and microphone, enter a title and start. Tap "방송 종료" to stop.
5. Upload: in "동영상", tap "업로드" at the top and pick a video (system picker, no photo library permission). The upload continues if you leave the app.
6. Report: open the "⋯" menu on a broadcast, video or channel (or the "⋯" next to a comment) and choose "신고".
7. Block: in the same "⋯" menu choose "차단". The user's broadcasts, videos and comments disappear for you right away, and they can no longer comment on your content. Unblock in "내 정보" > "차단한 회원".
8. Follow + push notification: tap "팔로우" on a channel. When that channel goes live, the device gets a notification; tapping it opens the broadcast. It can be turned off in "내 정보" > "방송 시작 알림 받기".
9. Account deletion: "내 정보" > "계정" > "회원 탈퇴". Please do not delete the review account.

User-generated content (Guideline 1.2):
- A server-side word filter blocks offensive words in comments, titles, descriptions, nicknames and channel names.
- Users can report content and block users in the app.
- The operator reviews reports within 24 hours on the admin page, removes content and suspends accounts.
- Contact: contact@duse.dev. Terms and community rules: https://live.duse.dev/terms

Background audio (UIBackgroundModes audio): it is used only for Picture in Picture. Play a video or a live stream and go to the Home Screen: it continues in Picture in Picture.

Native features (Guideline 4.2): the whole UI is native SwiftUI. The app talks to our server only through an API and never loads our website. It uses the camera and microphone to broadcast live over WebRTC, the system photo picker and background upload for videos, push notifications for followed channels, Picture in Picture for videos and live streams, the iOS share sheet, and deep links.

Payments: the app has no in-app purchases and no donation features. The app has no links to outside payment.

Privacy policy: https://live.duse.dev/privacy
```

## 제출 전에 다시 볼 것

- [ ] 메모의 버튼 위치가 0.2.0 (2) 화면과 맞는지(특히 "계정" > "회원 탈퇴", "동영상" 위 "업로드")
- [ ] 24시간 소개 방송이 아직 켜져 있다(12-21 11:53에 켬. `live-off`나 MediaMTX 재시작이면 꺼진다). 운영 `live-on`
- [ ] 심사 계정 `demo@duse.dev` 로그인 확인. 시뮬레이터 확인 때 "방송 시작 알림 받기"를 켜 두었다(상관없음)
- [ ] 심사 계정의 차단 목록이 비어 있다(12-21 확인 뒤 풀어 둠)
- [ ] C8 IPv6: 네이티브 WebRTC(stasel)도 IPv6 전용 망에서 되는지. 0.1.6은 통과했다
- [x] 스크린샷에 "데모", "테스트" 글자가 보이지 않는다(12-21 올린 11장 확인. 시험 방송·영상은 숨김)

## 2026-12-21 한 일

- App Store Connect 0.2.0에 빌드 **0.2.0 (2)** 를 골라 저장했다(Claude, 내장 브라우저).
- 스크린샷 칸: **필수는 "Dynamic Island iPhone 중형 디스플레이"(1206×2622 또는 1179×2556)**. 0.1.6 스크린샷 4장이 "기존 자산 사용"으로 들어 있다. 6.9형(대형)과 **iPhone Duo는 선택**이고 Duo 칸이 이미 있다.
- 시험 콘텐츠 숨김(운영자 내림 `hidden_at`, 되돌릴 수 있다): duse_viewer·duse_viewer2의 종료된 방송 22개, 색 막대 시험 동영상 "ㅎㅇ"(`124492bf-…`).
  - 남긴 동영상: duse_viewer2의 "웹 브로드케스트 서비스 영상", "스터디 신청 알림…", duselive의 cs 쇼츠 3개.
- 24시간 소개 방송 다시 켬(store-submission 22·35 방식):
  - MediaMTX 파드가 5일 전 재시작해 `/tmp` 영상이 없었다. 파드 안에서 "cs: cookie 란?"(d991e6b7) HLS를 받아 `/tmp/shorts-live-loop.mp4`로 다시 인코딩(Constrained Baseline 1080×1920 30fps GOP 60, Opus 128k, 150초).
  - duselive 계정에 PENDING 방송 `08c891a9-c63f-4c76-855c-8d016baf8014` "Duse Live 24시간 소개 방송"을 넣고(Stream Key는 새로 만들어 해시만 저장) `ffmpeg -nostats -loglevel warning -re -stream_loop -1 … -c copy -f rtsp`로 송출. 11:48:43 KST LIVE.
  - 앱(시뮬레이터 Release)에서 라이브 목록에 보이고 시청 화면에서 재생된다.
  - 끄기: `kubectl -n webbroadcast exec deploy/mediamtx -- pkill -f shorts-live-loop`. 심사가 끝날 때까지 켜 둔다. `live-off`·MediaMTX 재시작 때 꺼진다.
- 같은 날 소개 방송 영상을 사용자 요청으로 **"웹 브로드케스트 서비스 영상"**(`3835a55f-…`, 1920×1080, 6분 36초)으로 바꿨다.
  - 파드 안 `/tmp/service-live-loop.mp4`(같은 인코딩 설정). 앞 방송 `08c891a9-…`은 송출을 끊어 ENDED, 새 PENDING 방송 **`6ae519e6-55ac-430f-b655-823cacc3f4b7`** 로 11:53:07 KST LIVE(몇 초 끊김).
  - 끄기: `kubectl -n webbroadcast exec deploy/mediamtx -- pkill -f service-live-loop`.
  - 방송이 새로 LIVE가 될 때마다 duselive 팔로워에게 방송 시작 알림이 간다(5분 제한 밖이면).
- 스크린샷 올림(미디어 관리, 한국어). 원본은 `.scratch/ios-store/shots-0.2.0/`, 로그아웃 상태, 상태 표시줄 9:41.
  - **필수 Dynamic Island 중형(1206×2622, iPhone 18 Pro 시뮬레이터)** 4장: 라이브 시청 → 라이브 목록 → 동영상 목록 → 동영상 상세(`63-0*.png`).
  - **iPhone Duo** 7장: 안쪽 화면 가로 2853×2007 3장(라이브 시청 2단, 동영상 3열, 상세), 바깥 화면 1398×2034 4장(`duo-in-*`, `duo-out-*`). `simctl io … screenshot --display=<포트 UUID>`로 화면을 골라 찍었다(바깥 E7FB97CD…, 안쪽 C6D249D0…). 크기가 섞여도 받아 준다.
  - Dynamic Island 대형 칸의 0.1.6 스크린샷 4장은 지웠다(자산 보관함에는 남아 있다). 6.9형 기기는 중형 스크린샷을 쓴다.
  - 동영상 상세의 채널 이름이 "Hi🥕"(duse_viewer2)로 보이고 댓글 "안녕하세요"가 있다.
- "이 버전에서 업그레이드된 사항"과 앱 심사 정보 "메모"를 위 두 초안 그대로 넣고 저장했다(메모 3,252자, 4,000자 제한). 로그인 정보는 이전 것(demo 계정) 그대로. 심사에 추가는 아직 안 했다.
- 사용자가 0.2.0 (2)를 심사에 넣었다(12-21). 결과가 나오면 여기에 적고, 통과하면 소개 방송을 끈다(`pkill -f service-live-loop`).
