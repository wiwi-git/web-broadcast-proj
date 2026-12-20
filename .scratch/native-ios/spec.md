# iOS 앱을 SwiftUI 네이티브로 다시 만든다

Status: ready-for-agent

## 왜

- 지금 iOS 앱은 Dioxus(Rust)가 WKWebView를 띄운 앱이다(`app/`). Xcode 27.3(iOS 27.3 SDK)으로 빌드하면 켜자마자 꺼진다.
  로그: `Application failed to launch: UIScene life cycle is required for apps built with this SDK`.
  dioxus-desktop 0.7.x가 scene을 모르는 tao 0.34를 쓰기 때문이다. Dioxus 0.7.12(2026-12-10, 최신 안정판)도 같다.
  고치는 PR(DioxusLabs/dioxus#5893)은 아직 머지되지 않았다.
- 임시로 고칠 수는 있다. 2026-12-19에 시험한 브랜치 `ios-sdk-27`에서 dioxus-desktop 사본이 iOS에서만 tao 0.37을 쓰게 하고 scene 매니페스트를 넣었다.
  그러자 iPhone Duo 시뮬레이터(iOS 27.3)에서 접힘·반쯤 열림·펼침 모두 화면을 꽉 채워 동작했다.
  다만 프레임워크가 iOS를 따라오기를 계속 기다려야 하는 문제는 남는다.
  사용자는 이 임시 수정을 쓰지 않기로 했다(2026-12-19). 네이티브 앱이 다음 iOS 업데이트다. 브랜치와 워크트리는 지웠다.
- 그래서 iOS 앱은 SwiftUI로 다시 만든다. 데스크톱·Android·웹은 지금처럼 `app/`(Dioxus)와 `web/`(React)를 쓴다.

## 목표

- App Store에 있는 Duse Live를 같은 번들 ID(`dev.duse.live.app`)의 업데이트로 바꾼다. 앱 이름은 Duse Live다.
- 지금 iOS 앱이 하는 일을 모두 한다(아래 기능 목록).
- iOS 27 SDK 요구(UIScene 수명주기)를 처음부터 지킨다. iPhone Duo처럼 화면 크기가 바뀌어도 화면이 맞춰진다.
- 서버(Spring, MediaMTX)는 바꾸지 않는다. 지금 앱과 같은 API(`/api`, `/hls`, `/whip`, `/media`)를 쓴다.

## 구조: SwiftUI 위의 MVC + 가벼운 클린 아키텍처

의존은 안쪽으로만 간다: `Presentation → Domain ← Data`. Domain은 SwiftUI·URLSession을 import하지 않는다.

```
xcode-proj/app/app/
├── App/           DuseLiveApp(@main), AppDependencies(조립), 탭 구성
├── Domain/        Entity(값 타입 struct), Repository 프로토콜, 로직이 있는 곳만 UseCase
├── Data/          APIClient(URLSession, 쿠키·XSRF), DTO, DTO→Entity 변환, Repository 구현
└── Presentation/  화면마다 폴더 하나: Controller + View
```

SwiftUI에서 MVC를 이렇게 나눈다.

| 역할 | 무엇 | 규칙 |
|------|------|------|
| Model | Domain의 Entity와 Repository | UI를 모른다. 값 타입 |
| View | SwiftUI `View` struct | 그리기만 한다. 네트워크·저장을 부르지 않는다. 필요한 값만 받는다 |
| Controller | 화면마다 `@MainActor @Observable final class …Controller` | 화면 상태를 갖고, 사용자 동작을 받아 Repository·UseCase를 부르고, 결과를 상태에 담는다 |

- 화면의 View가 `@State private var controller`로 Controller를 갖는다. Controller는 생성자로 Repository 프로토콜을 받는다(테스트에서 가짜를 넣는다).
- SwiftUI에는 UIKit의 ViewController가 없으므로 Controller는 생김새가 MVVM의 ViewModel과 비슷하다. 이 프로젝트에서는 MVC 이름을 쓴다.
- UseCase는 실제 로직이 있는 곳에만 둔다. 방송하기(권한·WHIP 연결 상태), 라이브 시청(HLS 또는 WHEP 고르기, ADR-0006), 로그인 세션 만료, 업로드 제한, 후원(브라우저 결제와 딥링크, ADR-0005)이 해당한다.
  목록·상세처럼 값을 받아 보여 주기만 하는 화면은 Controller가 Repository를 바로 부른다.

## 기능 목록 (지금 iOS 앱과 같게)

| 기능 | 이슈 |
|------|------|
| 프로젝트 뼈대, 탭, 라이브 목록 | 01 |
| API 클라이언트: 세션 쿠키 유지, XSRF, 오류 | 02 |
| 로그인·회원가입·로그아웃·비밀번호 변경·탈퇴 | 03 |
| 동영상 목록·상세(AVPlayer HLS, 화질), 댓글 | 04 |
| 라이브 시청(WHEP), 방송 댓글, 후원 알림, 제목 변경·종료 | 05 |
| 방송하기(카메라·마이크, WHIP 송출), 유튜브 동시 송출 | 06 |
| 동영상 업로드(사진 보관함, 진행률) | 07 |
| 후원하기(브라우저 결제, `webbroadcast://` 딥링크), 후원 내역 | 08 |
| 채널·팔로우, 신고·차단, 시작 전 콘텐츠 안내, 공유 | 09 |
| 푸시 알림(APNs) | 10 |
| 배포: 아이콘, PrivacyInfo, 수출 규정, 버전, 심사 | 11 |

## 동작 기준

실기기로 확인하며 정한 동작(라이브 주소, 멈춤 안내, 내 동영상, 키보드, 신고·차단 위치, 공유 주소 등)은 [app-behavior.md](app-behavior.md)에 플랫폼과 상관없이 모았다.
Android 등 다른 앱을 만들 때 기능 명세로 쓴다.

## 정해진 것

- UI: SwiftUI (2026-12-19 사용자 결정). 기본은 MVC.
- 번들 ID `dev.duse.live.app`, 팀 `Q77G9L4656`. 시작점은 `xcode-proj/app`의 Xcode 프로젝트다(11-18에 만든 템플릿).
- 최소 iOS 17.0 (2026-12-19 사용자 결정). `@Observable`을 쓰려면 17이 필요하다.
  참고: 지금 Dioxus 앱의 배포 스크립트(`app/scripts/ios-release.sh`)와 store-submission 29·33 기록은 16.0으로 빌드했다고 되어 있다.
  사용자는 지금 앱도 17로 알고 있다. App Store Connect에서 실제 값을 확인하고, 다르면 기록을 고친다.
- iPhone 전용. 세로 방향을 기본으로 하되, 듀오처럼 창 크기가 바뀌면 size class와 가용 폭으로 배치를 바꾼다.

## 열린 질문

- WebRTC(WHEP 시청, WHIP 송출)를 어떤 라이브러리로 할 것인가. 후보는 Google WebRTC 빌드(stasel/WebRTC SPM)와 LiveKit의 WebRTC 빌드다. 05·06 전에 정한다
  - 2026-12-19 결정: **stasel/WebRTC**(사용자 결정). 버전은 05를 시작할 때 최신 태그로 고정한다. 아래는 그때의 비교:
    - stasel/WebRTC: Google libwebrtc를 그대로 빌드한 SPM 바이너리. Chromium 릴리스를 바로 따라간다(11월 158.0.0). `RTC…` API라 자료가 가장 많다. 개인 한 명이 관리한다.
    - LiveKit webrtc-xcframework: LiveKit이 고친 libwebrtc(`LK` 접두사, 오디오 세션 처리 패치). 회사가 관리하지만 LiveKit SDK 일정을 따라 늦다(안정판 144, 150은 베타).
    - HaishinKit RTCHaishinKit: libdatachannel 위에 WHIP/WHEP가 들어 있어 코드가 가장 적다. 아직 alpha이고 WHEP 재생에 프레임이 안 나오는 문제가 보고돼 있다.
    - WHIP/WHEP 클라이언트는 앞의 두 바이너리 어느 쪽이든 직접 짠다(SDP offer를 POST하고 answer를 받는 정도). Domain에 `LivePlayer`·`LivePublisher` 프로토콜을 두어 라이브러리를 Data 뒤에 숨긴다.
    - 추천: stasel/WebRTC. 웹 송출자(Chrome)와 같은 libwebrtc 판이고, 바꾸고 싶어지면 Data 구현만 갈면 된다.

## 확인 기록

- 2026-12-19: Dioxus 앱(tao 0.34.8)을 iOS 27.3 SDK로 빌드하면 iPhone Duo 시뮬레이터에서 켜지자마자 종료됐다(위 로그).
  tao 0.37.3과 `UIApplicationSceneManifest`(UIApplicationSupportsMultipleScenes = false)를 쓰면 켜졌고, 접힘(905×1316)·반쯤 열림·펼침(1314×924)에서 웹뷰가 화면을 꽉 채웠다.
  App Store판 설정(세로 전용, 아이폰 전용)이어도 펼친 화면을 레터박스 없이 꽉 채웠다. 공유 시트(keyWindow 사용)도 동작했다.
  펼친 화면에서는 동영상 플레이어(16:9, 폭 가득)의 아래가 하단 탭 바에 가렸다. 네이티브 앱에서는 플레이어 높이를 가용 높이로 제한한다.
- 2026-12-19: 펼친 iPhone Duo의 화면은 1314×924pt지만 앱 레이아웃이 받는 크기는 약 867×611pt다. 화면을 나눌 때 고정 폭보다 가로·세로 비율을 본다 (issues/05).
