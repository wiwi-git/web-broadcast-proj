# 25. Microsoft Store 업데이트 제출: 0.1.6 (2026-12-06)

Status: resolved (2026-12-06 심사 끝)

## 한 줄 요약

`desktop-v0.1.6` 빌드의 MSIX를 Partner Center에 **새 제출(업데이트)** 으로 올린다. 바뀐 것은 **새 Duse Live 아이콘**과 **이메일 인증을 마친 회원만 방송하기**다. 앞선 기록: 21(로고), 23(인증한 회원만 방송), 24(0.1.6).

## 빌드에 들어간 것 (확인함)

- 태그 `desktop-v0.1.6` = main `8b9ccf4`. 새 로고(#16, `392b4a1`)와 인증한 회원만 방송(#18, `9bed1b6`)이 모두 이 태그의 조상이다(`git merge-base --is-ancestor`).
- 태그의 `app/src/pages/live.rs`: `RequireLogin { VerifiedOnly { action: "방송할", Broadcaster {} } }`
- `app/icons/*`, `app/msix/Assets/*`는 #16 뒤로 바뀌지 않았다. 패키지 아이콘이 새 로고다.
- 앱 버전 0.1.6 → MSIX 매니페스트 버전 `0.1.6.0` (Store는 이전 제출보다 높은 버전만 받는다. 0.1.5.0보다 높다).

## Partner Center에서 바꿀 것

업데이트 제출은 앱 개요 → **업데이트 시작**(또는 새 제출 만들기). 이전 제출의 내용이 복사되므로 아래만 바꾼다.

| 단계 | 할 일 |
|---|---|
| 패키지 | 0.1.5 패키지를 지우고 `package/DuseLive-windows-x64.msix`(0.1.6.0)를 올린다. 검사 통과를 확인한다 |
| Store 등록 정보 (한국어) → 이 버전의 새로운 기능 | 아래 "새로운 기능" 붙여 넣기 |
| Store 등록 정보 → Store 로고 | 아직 안 넣었다면 `app/icons/store/`의 포스터·박스·타일(21번 표)을 넣는다 |
| Store 등록 정보 → 스크린샷 | 앱 화면 안의 로고가 바뀐 것은 아니라서 그대로 써도 된다. 방송하기 화면을 다시 찍을 때는 인증한 데모 계정으로 찍는다 |
| 제출 옵션 → 심사 참고 사항 | 아래 "심사 참고 사항(0.1.6)"으로 바꾼다. `<password>`는 직접 채운다 |
| 가격, 속성, 연령 등급 | 바꿀 것 없음 |

### 이 버전의 새로운 기능 (붙여 넣기용, 최대 1500자)

```text
- 앱 아이콘이 새 Duse Live 로고로 바뀌었습니다.
- 방송하기는 이메일 인증을 마친 회원만 할 수 있습니다. 인증 전에는 카메라를 켜기 전에 안내가 보이고, 내 계정에서 인증 메일을 다시 받을 수 있습니다.
```

### 심사 참고 사항 (0.1.6)

17번의 글에서 "Broadcasting" 줄과 맨 앞에 변경 안내만 더했다.

```text
What's new in 0.1.6: a new app icon, and broadcasting now requires a verified email address (unverified members see a notice instead of the camera). The demo account below is already verified.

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
3. Broadcasting: sign in, click "방송하기", allow camera and microphone, enter a title and start. Click "방송 종료" to stop. Only members with a verified email can broadcast; the demo account is verified.
4. Reporting (user-generated content policy 11.12): on a broadcast, video or comment, click "신고" (report) and choose a reason. Reports are reviewed by the operator on the web admin page, who can hide content and suspend accounts.
5. Account deletion: "내 계정" > "회원 탈퇴". Please do not delete the demo account.

Terms of use and community guidelines: https://live.duse.dev/terms (also linked at the bottom of every screen in the app)
Privacy policy: https://live.duse.dev/privacy

Donations (third-party payment) are hidden in this Windows app. The app has no in-app purchases.
The YouTube simulcast option only works if the user enters their own YouTube stream key; it is optional.

Contact: contact@duse.dev
```

## 제출 전 체크리스트

- [ ] Windows에서 0.1.6 MSIX의 압축을 풀어 exe 실행(19번의 방법 5): 작업 표시줄 아이콘이 새 로고인지, 인증 전 계정으로 방송하기를 누르면 안내가 뜨는지
- [ ] 데모 계정 `demo@duse.dev`가 여전히 인증 상태인지 (인증 안 됐으면 심사자가 방송을 못 한다)
- [ ] 운영 서버 `live-on`, 데모 방송 켜 두기 (22번 데모 반복 방송). 심사 기간 내내 유지
- [ ] 다운로드 페이지(`deploy/download/`) 운영 배포: Windows 버튼이 Store로 간다(24번)

## 진행 기록

- 2026-12-06: 사용자가 Partner Center에 업데이트 심사를 넣었다. 데모 방송 "Demo Live - 7"을 다시 켰다(22).
- 2026-12-06: `desktop-v0.1.6` 태그를 올렸다. GitHub Actions desktop 실행 47615536167, 약 3분 만에 성공(Windows, macOS 모두).
- 결과물 `DuseLive-windows-x64.msix`(약 3.9MB)를 `package/`와 `app/dist/`에 받았다(둘 다 git 제외). 매니페스트 `Version="0.1.6.0"`, 패키지 안 `Images/*.png`가 `app/msix/Assets/`의 새 로고와 바이트까지 같다(`cmp`).
- GitHub Release `desktop-v0.1.6`에도 .msi, .dmg가 붙는다. 다운로드 페이지의 macOS 버튼은 최신 릴리스로 가므로 0.1.6을 받게 된다.
- 2026-12-06: 다운로드 페이지를 운영에 배포했다(Windows 버튼 → Store). 이전 페이지는 서버 `/var/backups/live-download-index.html.bak-20261206`.
- 2026-12-06: 심사가 끝났다. 사용자가 데모 방송을 껐다(22).
