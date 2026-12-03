# 17. Store 등록 정보와 심사 참고 사항 (Partner Center에 붙여 넣을 글)

Status: 준비함 (2026-12-01). Partner Center 입력은 사용자가 직접 한다.

## 한 줄 요약

Partner Center의 **Store 등록 정보**와 **심사 참고 사항(Notes for certification)** 에 그대로 붙여 넣을 글을 준비했다. 정책 10.2.4에 따라 설명 첫 줄에 "서버에 접속해야 동작한다"를 밝혔다.

## Partner Center에서 어디에 무엇을

| 단계 (제출 화면) | 넣을 것 |
|---|---|
| 가격 및 사용 가능 여부 | 무료. 시장은 **대한민국만**으로 시작하는 것을 권한다(앱이 한국어뿐이고, 약관이 한국 법 기준) |
| 속성 | 범주: **소셜**(대안: 엔터테인먼트). 개인정보처리방침 URL, 웹 사이트, 지원 연락처는 아래 |
| 연령 등급 | IARC 설문. 아래 "연령 등급 설문" |
| 패키지 | `DuseLive-windows-x64.msix` (GitHub Actions desktop 실행의 결과물) |
| Store 등록 정보 (한국어) | 아래 "설명", "기능", "검색어", "스크린샷" |
| 제출 옵션 → 심사 참고 사항 | 아래 "심사 참고 사항" (영어). 데모 계정을 적는다 |

## 속성

- 개인정보처리방침 URL: `https://live.duse.dev/privacy`
- 웹 사이트: `https://live.duse.dev`
- 지원 연락처: `contact@duse.dev`
- 범주: 소셜
- 제3자 결제: 앱에서는 후원을 숨겼다(13). 웹에서만 토스 테스트 결제를 쓴다. 앱에 결제가 없으므로 "앱 내 구매 없음"으로 둔다.

## 설명 (한국어, 붙여 넣기용)

```text
Duse Live는 인터넷에 연결된 상태에서 Duse Live 서버(live.duse.dev)에 접속해야 사용할 수 있습니다. 방송 보기, 방송하기, 동영상 올리기와 같은 모든 기능은 서버를 통해 동작합니다.

Duse Live는 카메라와 마이크로 바로 방송하고, 다른 사람의 방송을 실시간으로 보며 채팅하는 라이브 방송 앱입니다.

■ 방송 보기
- 지금 진행 중인 방송을 목록에서 골라 바로 봅니다.
- 로그인하면 채팅으로 방송에 참여할 수 있습니다.

■ 방송하기
- 별도 프로그램 없이 PC의 카메라와 마이크로 방송을 시작합니다.
- 원하면 YouTube 라이브에도 함께 송출할 수 있습니다.

■ 동영상
- 동영상을 올리고, 다른 회원의 동영상을 보고 댓글을 남깁니다.

■ 채널
- 회원마다 채널이 있습니다. 채널에서 그 회원의 방송과 동영상을 모아 봅니다.
- 내 채널의 이름을 원하는 대로 바꿀 수 있습니다.

■ 안전한 이용
- 방송, 동영상, 댓글이 이용약관이나 커뮤니티 가이드라인을 어기면 바로 신고할 수 있습니다. 운영자가 신고를 확인하고 콘텐츠를 내리거나 계정을 정지합니다.
- 방송하기, 동영상 올리기, 채팅과 댓글은 이메일 인증을 마친 회원만 할 수 있습니다.
- 앱의 "내 계정"에서 언제든 탈퇴하고 데이터를 지울 수 있습니다.

이용약관: https://live.duse.dev/terms
개인정보처리방침: https://live.duse.dev/privacy
문의: contact@duse.dev
```

## 기능 (Product features, 한 줄씩)

```text
PC 카메라와 마이크로 바로 라이브 방송
진행 중인 방송을 실시간으로 보고 채팅
YouTube 라이브 동시 송출
동영상 올리기와 댓글
회원마다 방송과 동영상을 모아 보는 채널
방송·동영상·댓글 신고와 운영자 검토
앱 안에서 회원 탈퇴와 데이터 삭제
```

## 검색어 (최대 7개)

```text
라이브 방송, 실시간 방송, 개인 방송, 방송하기, 채팅, 동영상, 스트리밍
```

## 저작권 표기

```text
© 2026 Duse Live
```

## 스크린샷

- 데스크톱 스크린샷은 최소 1장, 최대 10장이다. PNG, 1366×768 이상을 권한다.
- 실제 Windows에서 MSIX를 설치한 뒤 찍는 것이 가장 정확하다. 찍을 화면:
  1. 방송 목록 (진행 중인 방송이 하나 이상 있는 상태)
  2. 방송 보기 + 채팅
  3. 방송하기 (카메라 미리 보기)
  4. 동영상 목록 또는 동영상 보기
  5. 신고 창
- 스크린샷에 다른 사람의 얼굴, 실제 이메일, 실제 닉네임이 나오지 않게 한다(데모 계정과 가짜 카메라를 쓴다).
- 등록 정보의 콘텐츠는 PEGI 12 / ESRB E10+ 이하여야 한다(정책 11.1).

## 연령 등급 설문 (IARC)

- 범주: 앱(게임이 아님)으로 고른다.
- 사용자끼리 소통한다: **예** (채팅, 댓글)
- 사용자가 만든 콘텐츠를 공유한다: **예** (방송, 동영상)
- 사용자의 위치를 공유한다: 아니요
- 디지털 상품 구매: 아니요 (앱에서 후원을 숨겼다)
- 폭력, 성적 콘텐츠, 약물 등 앱이 직접 담은 콘텐츠: 모두 **아니요** (앱 자체에는 그런 콘텐츠가 없다. 회원이 올린 것은 UGC 항목으로 답한다)

## 심사 참고 사항 (Notes for certification, 영어로 적는다)

심사자가 한국어를 모를 수 있어 영어로 쓴다. 데모 계정은 `demo@duse.dev`(닉네임 demo, 2026-12-01 가입·인증 확인, 일반 회원)이다. `<password>`는 사용자가 Partner Center에서 직접 채운다. 비밀번호는 문서와 git에 남기지 않는다.

```text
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
3. Broadcasting: sign in, click "방송하기", allow camera and microphone, enter a title and start. Click "방송 종료" to stop.
4. Reporting (user-generated content policy 11.12): on a broadcast, video or comment, click "신고" (report) and choose a reason. Reports are reviewed by the operator on the web admin page, who can hide content and suspend accounts.
5. Account deletion: "내 계정" > "회원 탈퇴". Please do not delete the demo account.

Terms of use and community guidelines: https://live.duse.dev/terms (also linked at the bottom of every screen in the app)
Privacy policy: https://live.duse.dev/privacy

Donations (third-party payment) are hidden in this Windows app. The app has no in-app purchases.
The YouTube simulcast option only works if the user enters their own YouTube stream key; it is optional.

Contact: contact@duse.dev
```

## 제한된 기능(runFullTrust) 사용 이유

매니페스트에 `rescap:runFullTrust`가 있어서 제출할 때 사용 이유를 묻는다. 아래를 붙여 넣는다.

```text
Duse Live is a Win32 desktop app (Rust with Microsoft Edge WebView2) packaged as MSIX. runFullTrust is required to run the packaged desktop executable. The app does not request administrator rights, does not install drivers or services, and only uses the internet, the camera and the microphone (for broadcasting) declared in the manifest.
```

## 올리기 전 체크리스트 (2026-12-03, main `2945251` 빌드 기준)

업로드할 파일: `.scratch/store-submission/package/DuseLive-windows-x64.msix` (Actions run 47012362431, 버전 0.1.0.0)

### 1. Windows에서 확인 (사용자)
- [ ] `live-on`으로 운영 서버를 켠다
- [ ] `.msix` → `.zip`으로 바꿔 풀고 `web-broadcast-app.exe` 실행 (19번 문서 방법 5)
- [ ] 첫 실행 안내가 뜨고, 확인 후 다시 켜면 안 뜬다
- [ ] 방송 목록, 동영상, 채널 화면, "내 채널", 이름 바꾸기
- [ ] 데모 계정으로 로그인 → 방송하기(카메라·마이크 권한) → 채팅 → 방송 종료
- [ ] 신고 창이 열린다
- [ ] 앱을 껐다 켜도 로그인이 유지된다

### 2. 스크린샷 (사용자, 1번과 함께)
- [ ] 1366×768 이상 PNG 1~10장: 방송 목록, 방송 보기+채팅, 방송하기, 동영상 또는 채널, 신고 창
- [ ] 데모 계정과 가짜 카메라로 찍는다. 실제 얼굴·이메일이 나오지 않게 한다

### 3. 운영 서버 준비
- [ ] 데모 계정 채널에 데모 동영상을 하나 올려 둔다(심사자가 동영상·채널을 빈 화면으로 보지 않게)
- [ ] 데모 계정 비밀번호를 Partner Center 심사 참고 사항에만 적는다

### 4. Partner Center 입력 (사용자)
- [ ] 가격 및 사용 가능 여부: 무료, 시장 대한민국
- [ ] 속성: 범주 소셜, 개인정보처리방침 URL, 지원 연락처, 시스템 요구 사항 → **저장**
- [ ] 연령 등급(IARC): 사용자 소통 예, 사용자 콘텐츠 공유 예, 채팅 조정 아니요, 디지털 구매 아니요
- [ ] 패키지: MSIX 업로드 → 검사 통과 확인 (Identity·Publisher가 맞지 않으면 여기서 걸린다)
- [ ] Store 등록 정보(한국어): 설명, 기능, 검색어, 저작권, 스크린샷
- [ ] 제출 옵션: 심사 참고 사항(영어, 데모 계정 포함), runFullTrust 사용 이유
- [ ] 개인정보: 앱이 개인정보를 수집한다(계정 이메일 등)고 답하고 개인정보처리방침 URL을 넣는다

### 5. 제출과 심사 기간
- [ ] 제출 직전 `live-on`. 결과가 나올 때까지 `live-off` 하지 않는다(정책 10.3.2)
- [ ] 가능하면 데모 방송을 틀어 둔다. 계속 틀기 어려우면 데모 동영상과 채널로 대신하고, 심사 참고 사항의 "a demo broadcast will be live" 문장을 "may be live"로 고친다
- [ ] 심사 결과(통과·반려 사유)를 19번 문서에 적는다

## 심사 기간에 할 일 (사용자)

- **운영 서버를 켜 둔다.** 평소처럼 `live-off`로 끄면 심사가 떨어진다(정책 10.3.2). 제출할 때 `live-on`을 하고 결과가 나올 때까지 끄지 않는다.
- **데모 방송을 틀어 둔다.** 심사자가 "방송 보기"를 바로 확인할 수 있게 한다. 가짜 카메라로 방송하는 방법은 메모리 [[demo-broadcast-fake-camera]] 참고.
- 데모 계정은 지우거나 비밀번호를 바꾸지 않는다.

## 위험하다고 본 점

- 정책 11.11.3: 등급이 높을 수 있는 사용자 콘텐츠는 로그인 등으로 사용자가 직접 골라서 보게 하라고 한다. 로그인하지 않아도 방송과 동영상을 볼 수 있어서, 첫 실행 때 안내하고 확인을 받도록 했다(18).
- 앱이 한국어뿐이다. 영어 심사 참고 사항으로 메뉴 이름을 풀어 두었다.

## 영상 시나리오 메모

1. 설명 첫 줄의 의미: "서버가 꺼지면 앱도 안 된다"를 먼저 말하라는 정책
2. 심사자를 위한 안내문: 데모 계정, 데모 방송, 영어 메뉴 이름
