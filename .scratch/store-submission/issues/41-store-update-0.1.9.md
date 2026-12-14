# 41. Microsoft Store 업데이트 제출: 0.1.9 (2026-12-12)

Status: resolved (2026-12-14 심사 통과)

## 한 줄 요약

0.1.6(`desktop-v0.1.6`, 2026-12-06) 뒤에 iOS·원스토어 심사를 거치며 공용 앱 코드에 들어간 기능과 버그 수정을 Windows 앱에도 담아 **0.1.9** MSIX를 만든다. 앞선 기록: 25(0.1.6 제출).

## 버전: 0.1.7·0.1.8을 건너뛰고 0.1.9

- 앱 버전은 `app/Cargo.toml` 하나를 모든 플랫폼이 같이 쓴다. Android가 0.1.7~0.1.9로 올리며 main은 이미 **0.1.9**다.
- 그래서 Windows도 같은 코드인 0.1.9로 낸다. MSIX 매니페스트 버전은 `0.1.9.0`(`scripts/msix.sh`)이고, Store는 이전 제출(0.1.6.0)보다 높기만 하면 받는다.
- 0.1.7·0.1.8 Windows 빌드는 없다. 버전 번호만 건너뛴다.

## Windows 앱에 들어가는 변경 (0.1.6 → 0.1.9)

`git log desktop-v0.1.6..main -- app/`에서 Windows에도 해당하는 것만 골랐다. `#[cfg(target_os = "ios")]`, 모바일 전용(`MOBILE`) 코드는 뺐다.

### 새 기능

| 변경 | PR·커밋 | Windows 화면에서 |
|---|---|---|
| 사용자 차단 | #23 `81d34c1` | 방송·동영상·댓글에 "차단" 버튼. 차단한 회원의 방송·동영상·댓글이 안 보이고, 그 회원은 내 방송·동영상에 댓글을 못 쓴다. 내 계정에 "차단한 회원" 목록과 차단 해제 |
| 채널 팔로우 | #28 `6f84727` | 채널 화면에 팔로워 수와 팔로우/팔로잉 버튼. 방송 시작 **알림은 iOS에만** 간다 |
| 공유 | #27 `836cc1c` | 방송·동영상 화면에 "공유" 버튼. 웹뷰가 공유 창을 지원하면 공유 창, 아니면 웹 주소를 클립보드에 복사("주소를 복사했습니다") |
| 채팅방 안내 문구 | #22 `bc7c984` | 라이브 댓글 위에 불법행위·개인정보 주의 안내 (원스토어 대한민국 정책, 웹과 같은 문구) |
| 방송 전 접근권한 안내 | #22 `bc7c984` | 방송하기를 처음 누르면 카메라·마이크(선택)를 왜 쓰는지 알리고, "다음"을 눌러야 카메라를 연다. 한 번 확인하면 다시 묻지 않는다 |

### 버그 수정

| 변경 | PR·커밋 | 증상 |
|---|---|---|
| 로그아웃 뒤 다시 로그인하면 403 | #31 `d9f6944` | 로그아웃하면 서버가 CSRF 쿠키를 지우는데 새 토큰을 안 받아 "요청이 거부되었습니다"가 떴다. 로그아웃 직후 새 토큰을 받는다 |
| 로그아웃 뒤 화면 | #31 `d9f6944` | 로그아웃해도 화면이 그대로라 됐는지 알기 어려웠다. 로그인 화면으로 보낸다. 로그아웃 작업이 메뉴와 함께 취소되던 문제도 막았다 |
| 방송 중 내 소리가 들림 | #31 `d9f6944` | 미리보기 영상의 `muted`가 HTML 속성으로만 붙어 방송자가 자기 소리를 들었다(울림). `video.muted = true`로 고쳤다 |
| 후원 목록 요청이 쉬지 않고 나감 | #24 `4b1d037` | 방송 화면의 후원 목록 조회가 자기 상태를 구독해 끝없이 다시 시작했다. `peek`으로 고쳤다 |
| 후원 화면 주소로 들어오면 | #24 `4b1d037` | 앱은 후원을 숨기는데 딥링크·로그인 뒤 돌아가기로 후원 화면에 갈 수 있었다. 첫 화면으로 보낸다 |
| 권한 안내의 설정 위치 (이번 브랜치) | 이 문서와 같은 커밋 | 권한 안내 맨 아래 문구가 Android 메뉴("설정 > 애플리케이션 > … > 권한")였다. Windows는 "Windows 설정 > 개인 정보 및 보안 > 카메라·마이크", macOS는 "시스템 설정 > 개인정보 보호 및 보안"으로 바꿨다. iOS·Android 문구는 그대로다 |

### 서버 쪽 (앱 업데이트 없이 이미 적용됨)

- 금칙어 필터(#25): 댓글·제목·설명·닉네임·채널 이름에 금칙어가 있으면 거절한다. 0.1.6 앱에도 이미 적용된다. 0.1.9 앱은 같은 오류 문구를 보여 준다.

### Windows에는 해당 없음

- 하단 탭 바, 바닥글 빼기, 길게 누르기 막기(모바일 전용 `mobile.css`), 짧은 화면 탭 바 버그(#32)
- 방송 시작 알림·알림 설정(#28, #29, #30), 백그라운드 소리·PiP, iOS 공유 시트
- iOS에서 후원 알림 숨기기(`SHOW_DONATION_ALERTS`). Windows는 웹에서 보낸 후원 알림이 그대로 보인다
- Android 매니페스트 권한, Android 뒤로 가기 버튼, 패키지 이름. 데스크톱 데이터 폴더(`com.webbroadcast.app`)는 그대로라 기존 로그인과 첫 실행 안내 확인이 유지된다

## Partner Center에서 바꿀 것

앱 개요 → **업데이트 시작**. 25번과 같고, 아래만 바꾼다.

| 단계 | 할 일 |
|---|---|
| 패키지 | 0.1.6 패키지를 지우고 `.scratch/store-submission/package/DuseLive-windows-x64.msix`(0.1.9.0)를 올린다 |
| Store 등록 정보 (한국어) → 이 버전의 새로운 기능 | 아래 붙여 넣기 |
| 제출 옵션 → 심사 참고 사항 | 아래 "심사 참고 사항(0.1.9)"으로 바꾼다. `<password>`는 직접 채운다 |
| 스크린샷, 가격, 속성, 연령 등급 | 바꿀 것 없음 |

### 이 버전의 새로운 기능 (붙여 넣기용, 최대 1500자)

```text
- 회원 차단: 방송·동영상·댓글에서 회원을 차단하면 그 회원의 콘텐츠가 보이지 않고, 내 방송과 동영상에 댓글을 쓸 수 없습니다. 내 계정에서 차단을 해제할 수 있습니다.
- 채널 팔로우: 채널 화면에서 팔로우하고 팔로워 수를 볼 수 있습니다.
- 방송·동영상 공유: 공유 버튼으로 웹 주소를 복사해 앱이 없는 사람에게도 보낼 수 있습니다.
- 방송하기 전에 카메라·마이크를 어디에 쓰는지 안내합니다.
- 라이브 채팅에 이용 주의 안내를 보여 줍니다.
- 로그아웃한 뒤 다시 로그인하면 "요청이 거부되었습니다"가 뜨던 문제를 고쳤습니다.
- 로그아웃하면 로그인 화면으로 이동합니다.
- 방송 중 내 목소리가 내게 다시 들리던 문제를 고쳤습니다.
```

### 심사 참고 사항 (0.1.9)

25번 글에서 맨 앞의 변경 안내를 바꾸고, "How to test"에 차단(6)을 더했다.

```text
What's new in 0.1.9: blocking users, following channels, a share button, a camera/microphone notice before broadcasting, a safety notice in live chat, and bug fixes (signing in again after signing out, the broadcaster hearing their own voice).

Duse Live is a live broadcasting app. All features require an internet connection to our server (https://live.duse.dev). The server will be kept running for the whole certification period, and a demo broadcast will be live so you can test viewing.

The app UI is in Korean. Key menu labels:
- "라이브" = live broadcasts list, "방송하기" = start broadcasting, "동영상" = videos, "로그인" = sign in, "내 계정" = my account

Demo account (email verified, can broadcast, upload and comment):
- Email: demo@duse.dev
- Password: <password>

On first launch the app shows a one-time notice that it displays user-generated broadcasts, videos and chat, and asks the user to confirm ("확인하고 시작" = confirm and start).

How to test:
1. Watching: open the app. The "라이브" list shows the running demo broadcast. Click it to watch. No sign-in needed.
2. Chat: sign in with the demo account, open a broadcast and send a message.
3. Broadcasting: sign in, click "방송하기". A one-time notice explains the camera and microphone use; click "다음" (next), allow camera and microphone, enter a title and start. Click "방송 종료" to stop. Only members with a verified email can broadcast; the demo account is verified.
4. Reporting (user-generated content policy 11.12): on a broadcast, video or comment, click "신고" (report) and choose a reason. Reports are reviewed by the operator on the web admin page, who can hide content and suspend accounts.
5. Account deletion: "내 계정" > "회원 탈퇴". Please do not delete the demo account.
6. Blocking: on a broadcast, video or comment, click "차단" (block). The member's content is hidden and they cannot comment on your content. Unblock in "내 계정" > "차단한 회원". Please do not block the demo broadcast's channel, or unblock it afterwards.

Terms of use and community guidelines: https://live.duse.dev/terms (also linked at the bottom of every screen in the app)
Privacy policy: https://live.duse.dev/privacy

Donations (third-party payment) are hidden in this Windows app. The app has no in-app purchases.
The YouTube simulcast option only works if the user enters their own YouTube stream key; it is optional.

Contact: contact@duse.dev
```

## 제출 전 체크리스트

- [ ] Windows에서 0.1.9 MSIX의 압축을 풀어 exe 실행(19번의 방법 5): 차단·공유·팔로우 버튼, 방송하기 접근권한 안내(Windows 설정 문구), 로그아웃 → 재로그인
- [ ] 데모 계정 `demo@duse.dev`가 인증 상태이고, 소개 방송 채널을 차단하지 않았는지
- [x] 운영 서버 `live-on`, 심사용 반복 방송 "Duse Live 24시간 소개 방송" 켜 두기(22). 심사 기간 내내 유지
- [x] PR 머지 뒤 main에 `desktop-v0.1.9` 태그(릴리스·macOS .dmg)

## 진행 기록

- 2026-12-12: main(`cc498a5`, 버전 0.1.9)에서 `store-update-0.1.9` 브랜치를 만들고 권한 안내의 설정 위치 문구를 운영체제별로 나눴다. `cargo check --features desktop` 통과(macOS에서. Windows 문구는 Actions 빌드로 확인).
- 2026-12-12: 브랜치에서 desktop 워크플로를 수동 실행했다(run 48936830853, 태그·릴리스 없음). Windows·macOS 모두 성공.
- 결과물 `DuseLive-windows-x64.msix`(약 3.8MB)를 `.scratch/store-submission/package/`에 받았다(git 제외). 이전 0.1.6 파일은 `DuseLive-windows-x64-0.1.6.msix`로 이름을 바꿔 남겼다.
- 확인: 매니페스트 `Version="0.1.9.0"`. exe 안에 "Windows 설정 > 개인 정보 및 보안", "차단한 회원", "주소를 복사했습니다", 채팅 안내 문구, "방송하려면 접근권한이 필요합니다", "팔로잉" 문자열이 들어 있다. Windows에서 실제로 실행해 보지는 않았다.
- 2026-12-12: PR #36 머지(`4b17bbc`) 뒤 `desktop-v0.1.9` 태그를 올렸다. 릴리스 빌드(run 48938261687) 성공, 릴리스에 .msi·.dmg가 붙고 Latest가 됐다.
- 2026-12-14: 사용자가 0.1.9 MSIX를 Partner Center에 올렸다. 운영은 이미 켜져 있었다(server 2, 나머지 1). 예전 소개 방송 `097c6d14-…`은 12-11에 ENDED였고 파드의 ffmpeg는 좀비만 남아 있었다. admin 계정으로 PENDING 방송 `e3ceb725-5c65-46d4-8148-9f15a635ad13` "Duse Live 24시간 소개 방송"을 넣고(Stream Key는 새로 만들어 해시만 저장) `/tmp/shorts-live-loop.mp4`를 `-nostats -loglevel warning`으로 반복 송출했다. 00:14 UTC에 LIVE가 됐다. `/api/broadcasts` live 목록에 있고 HLS 재생 목록은 200이다.
- 끄기: `ssh duse "kubectl -n webbroadcast exec deploy/mediamtx -- pkill -f shorts-live-loop"`
- 2026-12-14: 사용자가 심사를 통과했다고 알려 와 `pkill -f shorts-live-loop`로 송출을 껐다. 방송 `e3ceb725-…`은 00:39 UTC에 ENDED가 됐고, 남은 PENDING·LIVE 방송은 없다.
