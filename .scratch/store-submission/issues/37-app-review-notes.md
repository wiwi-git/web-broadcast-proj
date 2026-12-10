# 37. App Store 심사 메모 (App Review Information)

Status: draft ready (2026-12-10). App Store Connect에 붙여 넣는 일은 사용자가 한다.

## App Store Connect에서 어디에 무엇을

앱 > iOS 앱 버전 > **앱 심사 정보 (App Review Information)**

| 칸 | 넣을 것 |
|---|---|
| 로그인 필요 (Sign-in required) | 켠다 |
| 사용자 이름 (User name) | `demo@duse.dev` (닉네임 duse_viewer, 인증 완료) |
| 암호 (Password) | 사용자가 직접 넣는다. 문서와 git에는 남기지 않는다 |
| 연락처 (이름·전화·이메일) | 사용자 본인 정보 |
| 메모 (Notes) | 아래 영어 글 전체 (4,000자 제한 안쪽) |

## 메모 (영어, 붙여 넣기용)

반려 위험 대응을 담았다.
- 2.5.4 백그라운드 오디오: 왜 필요한지 설명한다.
- 4.2 웹 포장 앱: 네이티브 기능을 나열한다.
- 1.2 사용자 콘텐츠: 필터, 신고, 차단, 처리 시간을 적는다.
- 2.1 상시 방송: 데모판이 아님을 밝힌다.
- 3.1.1 후원: iOS에서 숨겼다고 적는다.

```text
Duse Live is a live broadcasting app: users watch live streams, chat, broadcast from the iPhone camera and microphone, and upload videos. All features need an internet connection to our server (https://live.duse.dev). The server stays up during the whole review.

So you can always check live viewing, our official channel "DuseLive 공식" runs a 24-hour intro broadcast at all times. It is regular content of the service, not a demo version of the app.

The app UI is in Korean. Main labels:
- "라이브" = live list, "동영상" = videos, "방송하기" = go live, "내 정보" / "내 계정" = my account
- "로그인" = sign in, "신고" = report, "차단" = block, "팔로우" = follow, "업로드" = upload

Sign-in: use the account in the Sign-In Information fields (email verified, can broadcast, upload and comment). Watching does not need an account.

How to test:
1. First launch shows a one-time notice that the app contains user-generated broadcasts, videos and chat. Tap "확인하고 시작" (confirm and start).
2. Watch: open "라이브" and tap the running broadcast. Videos are under "동영상".
3. Chat / comment: sign in, open a broadcast or video and post a message.
4. Broadcast: tap "방송하기", allow camera and microphone, enter a title and start. Tap "방송 종료" to stop.
5. Upload: in your channel or under "동영상", tap "업로드" and pick a video from the photo library (system picker, no photo library permission).
6. Report: tap "신고" on a broadcast, video or comment and choose a reason.
7. Block: open a user's channel and tap "차단". Their broadcasts, videos and comments disappear for you right away, and they can no longer comment on your content. Unblock in "내 계정" > "차단한 회원".
8. Follow + push notification: tap "팔로우" on a channel. When that channel goes live, the device gets a notification. It can be turned off in "내 계정" > "방송 시작 알림 받기".
9. Account deletion: "내 계정" > "회원 탈퇴". Please do not delete the review account.

User-generated content (Guideline 1.2):
- A server-side word filter blocks offensive words in comments, titles, descriptions, nicknames and channel names.
- Users can report content and block users in the app.
- The operator reviews reports within 24 hours on the admin page, removes content and suspends accounts.
- Contact: contact@duse.dev. Terms and community rules: https://live.duse.dev/terms

Background audio (UIBackgroundModes audio): it is used only for Picture in Picture. Play a video, switch it to full screen, then go to the Home Screen: the video continues in Picture in Picture.

Native features (Guideline 4.2): the app's UI is written in Rust and bundled inside the app, and it talks to our server only through an API. It does not load our website. It uses the camera and microphone to broadcast live from the phone, the system photo picker for uploads, push notifications for followed channels, Picture in Picture, the iOS share sheet, and deep links.

Payments: the app has no in-app purchases. Donations exist only on the website and are hidden in the iOS app. The app has no links to outside payment.

Privacy policy: https://live.duse.dev/privacy
```

## 사실 확인 근거

- 버튼 문구: `app/src`의 "라이브", "동영상", "방송하기", "내 정보", "내 계정", "신고", "차단", "팔로우", "업로드", "확인하고 시작", "방송 종료", "회원 탈퇴", "차단한 회원", "방송 시작 알림 받기".
- 금칙어 필터: store-submission 28.
- 신고·운영자 처리: 01·02·05·16.
- 차단: 26.
- 탈퇴: 07.
- 후원 숨김: 27.
- 알림과 알림 설정: 32·34.
- PiP: 30 (전체화면 → 홈이면 PiP가 됨, 사용자 기기에서 확인).
- 계정 이름: 36.

## 제출 전에 다시 볼 것

- 4.2 문단은 사실대로 썼다. 화면은 앱에 들어 있는 Dioxus UI(WKWebView)이고, 웹사이트를 불러오지 않고 API만 부른다.
- 소개 방송이 실제로 켜져 있는지 확인한다. MediaMTX가 재시작되면 꺼진다(35번).
- 심사 계정 `demo@duse.dev`가 인증 상태이고 로그인되는지 확인한다.
- 심사 기간 내내 `live-off` 하지 않는다.
