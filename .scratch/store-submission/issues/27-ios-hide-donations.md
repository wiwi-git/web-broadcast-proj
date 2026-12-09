# 27. iOS에서 후원 흔적 숨기기 (App Store 3.1.1) + 후원 목록 과다 요청 버그

Status: resolved (2026-12-09, 브랜치 `ios-hide-donations`, 운영 배포 전)

iOS App Store 체크표(`.scratch/ios-store/app-store-requirements.md`)의 P1·C5 항목이다.

## 왜

- App Store 3.1.1: 콘텐츠 제작자에게 주는 "팁(후원)"은 인앱결제로만 받을 수 있다. 앱은 이미 후원 버튼과 후원 내역을 숨겼다(13).
- 남은 흔적 세 가지가 심사에서 질문거리가 될 수 있었다.
  1. 후원 화면 주소가 살아 있었다. 딥링크 `webbroadcast://donations`, 로그인 뒤 돌아가기(`next=/donations`)로 열렸고, 그 화면에 "테스트 결제" 문구가 있다.
  2. 웹에서 보낸 후원의 **알림**과 댓글 사이의 후원 항목이 앱 방송 화면에 그대로 떴다. 앱에서 후원할 방법이 없는데 후원 알림만 보이면 심사자가 결제 경로를 묻는다.
  3. 앱에서 여는 웹 약관·처리방침에 "테스트 결제"만 있고 앱에는 결제가 없다는 말이 없었다.

## 바꾼 것

### 앱
- `route::safe_next`(딥링크·로그인 뒤 돌아가기가 쓰는 함수)가 `config::SHOW_DONATIONS`가 false면 후원 화면(`Donate`, `Donations`, `DonationSuccess`, `DonationFail`)을 첫 화면으로 바꾼다. `Route::is_donation()` 추가.
- 네 화면 컴포넌트도 맨 앞에서 첫 화면으로 보낸다(`DonationsHidden`). 주소를 직접 넣는 경우까지 막는다.
- `config::SHOW_DONATION_ALERTS = SHOW_DONATIONS || !cfg!(target_os = "ios")`. iOS에서는 `use_broadcast_donations`가 후원 목록을 아예 부르지 않는다. 시청 화면과 방송자 화면 모두 후원 알림과 댓글 사이 후원 항목이 사라진다. **Windows·macOS·Android는 지금처럼 보인다**(이미 스토어 심사를 통과한 상태를 바꾸지 않는다).
- iOS에서는 "방송 삭제" 확인 문구의 "받은 후원 기록은 남습니다"와 탈퇴 안내의 후원 기록 줄도 빼고 보인다.

### 웹 약관·처리방침
- 이용약관 제11조에 "후원은 웹사이트에서만 할 수 있습니다. 모바일·데스크톱 앱에는 후원과 결제 기능이 없습니다." 한 줄 추가.
- 처리방침의 보유 기간 항목에 같은 뜻의 한 문장 추가.
- `legal.ts`의 규칙대로 시행일(`EFFECTIVE_DATE`)과 서버 `UserService.TERMS_VERSION`을 2026-12-09로 바꿨다. **회원에게 불리하지 않은 사실 설명이라 사전 공지 없이 바꿨다. 공지가 필요하다고 보면 배포 전에 시행일을 7일 뒤로 바꾼다.**

## 함께 고친 버그: 앱이 후원 목록을 초당 약 100번 요청

- 발견: 앱 웹 빌드(`dx serve`)로 방송 화면을 열어 두자 서버 로그에 `/api/broadcasts/{id}/donations` 요청이 약 0.01초마다 찍혔다.
- 원인: `components/live.rs`의 `use_broadcast_donations`가 `use_resource` 안에서 `seen()`·`seen.read()`로 신호를 읽었다. Dioxus에서는 이렇게 읽으면 그 신호를 **구독**한다. 바로 아래에서 `seen.set(...)`을 하니 쓸 때마다 resource가 다시 시작되어, 3초 쉬는 루프가 아니라 쉬지 않는 루프가 됐다. 종료된 방송도, 방송 중인 방송도 같다.
- 고침: `seen.peek()`로 읽는다(구독하지 않음).
- 확인: 종료된 방송 화면을 다시 열자 후원 목록 요청이 한 번만 나갔다. 방송 중인 방송은 로컬에 실제 송출이 없어 서버가 곧바로 종료로 바꿔서 직접 보지 못했다(같은 원인을 없앴으므로 3초 간격일 것이다).
- **영향: 이 코드는 2026-11 앱 이식 때부터 있었다. 운영 중인 MS Store 앱(0.1.6)과 Android 앱(0.1.7)도 방송 화면을 열어 둔 동안 같은 요청을 계속 보낸다.** 고친 앱이 배포되기 전까지는 서버가 그 부하를 받는다.

## 테스트·확인

- 앱 `cargo test` 11개 통과(새 `donation_routes_are_hidden_unless_donations_are_shown`, 딥링크 테스트를 숨김 기준으로 고침).
- `cargo check`: desktop, wasm32, **aarch64-apple-ios-sim(mobile)** 통과.
- 웹 `tsc -b` 통과.
- 못 한 것: iOS 시뮬레이터에서 후원 알림이 안 뜨는지 눈으로 보기(device-testing 후반), 방송 중 요청 간격 직접 확인.

## 영상 메모

- "버튼만 숨기면 끝"이 아니었다: 딥링크, 로그인 뒤 돌아가기, 알림, 약관 문구까지 결제 흔적을 찾아 지웠다.
- 심사 준비 중에 운영 앱의 과다 요청 버그를 찾았다. 신호를 "읽기만" 해도 구독이 된다는 Dioxus의 함정.
