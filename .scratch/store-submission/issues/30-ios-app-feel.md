# 30. 앱이 웹사이트처럼 보이지 않게: 하단 탭 바, 공유, 백그라운드 소리·PiP (2026-12-09)

Status: 코드 끝, 기기 확인 남음

## 한 줄 요약

App Store 심사 기준 **4.2(최소 기능)**, 그중 4.2.2 "웹사이트를 포장한 앱" 반려를 피하려고 iOS·안드로이드 앱에서 웹 화면 티를 지우고 휴대폰 기능을 더했다. 체크표 `.scratch/ios-store/app-store-requirements.md`의 D1.

## 왜

- 앱 화면은 WKWebView 안의 Dioxus UI이고 기능이 `live.duse.dev`와 거의 같다. iOS는 후원까지 숨겨서(27번) 웹보다 기능이 적다.
- 4.2는 "웹과 같은가"가 아니라 "앱으로서 쓸모가 있나"를 본다. 심사자가 웹사이트라고 느끼는 신호는 이런 것들이다:
  - 위쪽 메뉴
  - 모든 화면 아래의 바닥글
  - 길게 누르면 뜨는 링크 미리보기(주소가 `dioxus://`로 보인다)
  - 글자가 선택되는 버튼
  - 누를 때 생기는 회색 상자

## 바꾼 것

| 무엇 | 어디 | 플랫폼 |
|---|---|---|
| 하단 탭 바: 라이브 · 동영상 · 방송하기 · 내 정보(로그인 전에는 로그인) | `app/src/components/shell.rs` `TabBar` | iOS·안드로이드 |
| 머리글은 앱 이름만 가운데에 둔다. 메뉴는 탭 바로 옮겼다 | `app/assets/mobile.css` | iOS·안드로이드 |
| 바닥글(이용약관·개인정보처리방침·문의)은 로그인·회원가입·내 계정 화면에만 둔다. 내 정보 패널 아래에도 넣었다 | `shell.rs` `SiteFooter`, `AccountMenu` | iOS·안드로이드 |
| 글자 선택·길게 누르기 메뉴·누를 때 회색 상자를 막는다. 입력칸, 댓글, 동영상 설명은 선택할 수 있다. 버튼은 누르는 동안 흐려진다 | `mobile.css` | iOS·안드로이드 |
| 방송·동영상 **공유** 버튼 | `app/src/components/share.rs` | 모두 |
| iOS 공유 시트(UIActivityViewController) | `app/src/ios.rs` `share` | iOS |
| 공유 창(navigator.share)이 있으면 그것을, 없으면 주소 복사 | `share.rs` | iOS 밖 |
| 오디오 세션을 재생용으로 둔다. 앱을 내려도 소리가 이어지고, 영상 컨트롤에 PiP 버튼이 나온다. 무음 스위치를 켜도 소리가 난다 | `ios.rs` `use_playback_audio_session`, `Dioxus.toml` `UIBackgroundModes = ["audio"]` | iOS |

이미 되어 있어서 손대지 않은 것:

- 입력칸을 누르면 화면이 확대되는 문제: 입력칸 글자 16px 이상(`main.css`).
- 오프라인일 때: 하얀 화면 대신 "서버에 연결하지 못했습니다… 다시 시도" 안내(`LoadError`).
- 화면을 끌었을 때 고무줄처럼 튕기기: wry가 꺼 둔다.
- 영상을 화면 안에서 재생하기(inline)와 PiP 허용: wry가 켜 둔다.
- 노치·홈 인디케이터 여백: `env(safe-area-inset-*)`.

공유하는 주소는 웹 화면(`https://live.duse.dev/live/{id}`, `/videos/{id}`)이다. 앱이 없는 사람도 열 수 있다. 유니버설 링크(주소를 누르면 앱으로 여는 것)는 아직 없다.

## 구현 메모

- **iOS 네이티브 호출**:
  - `objc2`로 Objective-C 메시지를 직접 보낸다. tao·wry가 이미 쓰는 판(0.6)이라 새로 받는 크레이트는 없다.
  - Dioxus 모바일은 화면을 UIKit 메인 스레드에서 돌린다. 그래서 컴포넌트와 클릭 처리기에서 바로 부를 수 있다.
  - AVAudioSession을 쓰려고 `AVFoundation` 프레임워크를 링크한다.
- **탭 바에 흐림 효과(backdrop-filter)를 쓰지 않는 이유**:
  - 처음에는 흐림 효과를 줬는데, 그러자 내 정보 패널이 화면 전체가 아니라 탭 바 안에 그려졌다.
  - `backdrop-filter`가 `position: fixed`인 자식의 기준 상자를 바꾸기 때문이다.
  - 그래서 탭 바 배경을 단색으로 바꿨다.
- **웹 빌드로 미리 보기**:
  - 탭 바와 모바일 CSS는 iOS·안드로이드 빌드에만 들어간다.
  - 확인할 때만 `MOBILE`을 잠시 `true`로 바꾸고 웹 빌드(375×812)로 봤다. 확인한 뒤 원래대로 돌렸다.

## 확인한 것

- `cargo check`: 웹(wasm32), 데스크톱, iOS 시뮬레이터(aarch64-apple-ios-sim), 안드로이드(aarch64-linux-android) 모두 통과.
- 앱 테스트: `cargo test --features desktop` 10개 통과.
- 웹 빌드에서 `MOBILE`을 켜고 본 것:
  - 탭 바 4칸.
  - 로그인 화면의 바닥글.
  - 내 정보 패널과 그 아래 문서 링크.
  - 공유 버튼: 브라우저 창에는 navigator.share가 없어서 주소 복사로 동작했다.
  - 글자 선택: 본문은 `none`, 댓글은 `text`.
- 원래 웹 빌드: 위쪽 메뉴 그대로, 탭 바 없음, 공유 버튼만 늘었다.

## 기기에서 확인할 것 (시뮬레이터·실기기 테스트 때)

- [ ] 탭 바가 홈 인디케이터 위에 붙고, 내 정보 패널이 화면 전체를 덮는다
- [ ] 버튼·카드를 길게 눌러도 링크 미리보기와 글자 선택이 뜨지 않는다. 댓글은 길게 눌러 복사할 수 있다
- [ ] 공유 → iOS 공유 시트가 뜨고 메시지·복사가 된다
- [x] 동영상 재생 중 PiP 버튼이 보이고, PiP로 바꾼 뒤 홈으로 나가도 계속 재생된다 (2026-12-09 TestFlight 0.1.6(1), 사용자 iPhone)
- [ ] **실패**: PiP 없이 재생하다 앱을 내리면(홈으로 가면) 재생이 멈춘다. 소리도 이어지지 않는다 (2026-12-09 TestFlight 0.1.6(1)).
  - `UIBackgroundModes = audio`와 AVAudioSession playback만으로는 부족했다.
  - WKWebView가 백그라운드로 가면 `<video>`를 멈추는 것으로 보인다.
  - 사용자 결정(2026-12-09): 영상 사이트이므로 소리만 나오는 백그라운드 재생은 하지 않는다. 재생 중일 때만 자동 PiP로 넘기고 싶다.
  - 조사 결과(2026-12-09, Apple 개발자 포럼):
    - 인라인 재생 중인 WKWebView `<video>`는 앱을 내려도 자동 PiP가 되지 않는다. `autopictureinpicture` 속성은 인라인에서 무시된다.
    - 자동 PiP를 켜는 AVKit의 `canStartPictureInPictureAutomaticallyFromInline`은 WebKit 내부 컨트롤러에 있어서 앱이 설정할 수 없다.
    - **전체 화면으로 재생하다 홈으로 가면** iOS가 자동으로 PiP로 넘긴다고 보고되어 있다. 우리 앱에서는 아직 확인하지 않았다.
    - 인라인에서도 자동 PiP를 하려면 영상을 네이티브 AVPlayer로 재생해야 한다. 작업이 크다.
  - `UIBackgroundModes = audio`는 그대로 둔다. 앱을 내린 뒤에도 PiP가 계속 재생되려면 이 설정이 필요하다.
  - 출처:
    - https://developer.apple.com/forums/thread/819235
    - https://developer.apple.com/forums/thread/849984
    - https://code.videolan.org/videolan/vlc/-/merge_requests/7183
- [x] 전체 화면으로 재생하다 홈으로 가면 자동으로 PiP가 된다 (2026-12-09 TestFlight 0.1.6(1), 사용자 iPhone). 인라인 재생은 자동 PiP가 되지 않는다. 그래도 PiP 버튼은 있으니 그대로 둔다
- [ ] 라이브(iOS는 WebRTC로 본다)도 PiP가 되는지
- [ ] 라이브를 보다 앱을 내려도 소리가 이어진다
- [ ] 방송하기(카메라·마이크)를 켰다 끈 뒤에도 시청 소리가 정상이다 (오디오 세션이 재생용으로 돌아오는지)
- [ ] 안드로이드: 탭 바와 길게 누르기 막기
