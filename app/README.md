# app — Dioxus 클라이언트

Web Broadcast의 화면을 Rust([Dioxus](https://dioxuslabs.com) 0.7)로 다시 만든 클라이언트입니다.
같은 코드로 데스크톱(Windows, macOS), 모바일(Android, iOS), 웹을 빌드합니다.
기존 React 웹(`../web`)과 같은 서버 API를 씁니다.

## 실행

먼저 서버(`../server`)와 MediaMTX를 띄웁니다. 그다음 이 폴더에서 아래 명령을 실행합니다.

```bash
dx serve --platform desktop          # macOS 창으로 실행 (Windows 앱은 Windows에서 빌드)
dx serve --platform web --port 8090  # 브라우저 (8180은 Spring 서버가 쓴다)
dx serve --platform android          # 안드로이드 에뮬레이터 (Android SDK/NDK 필요. 운영 서버로는 scripts/android.sh)
dx serve --platform ios              # iOS 시뮬레이터 (Mac + Xcode 필요)
dx bundle --platform <...> --release # 배포용 패키지 (데스크톱·모바일)
dx bundle --platform web --release --profile web-release # 웹 배포용 패키지 (크기를 줄인 설정, Cargo.toml 참고)
```

아이폰 실기기에 설치하려면 Xcode에서 Bundle Identifier `com.webbroadcast.app`으로 빈 앱을 한 번 실행해
프로비저닝 프로파일을 만든 뒤 아래 스크립트를 씁니다. Mac의 Wi-Fi 주소를 서버 주소로 넣어 빌드하고,
아이콘을 넣어 다시 서명한 뒤 설치·실행합니다 (`.scratch/device-testing/issues/04-ios-app-on-real-iphone.md` 참고).

```bash
scripts/ios-device.sh
```

앱 아이콘은 로고 원본(`icons/logo.svg`)으로 만듭니다. 로고를 바꾸면 `icons/make-icons.sh`를 다시 실행하고, 웹 파비콘(`web/public/favicon.svg`)도 같은 그림으로 맞춥니다.
배포 패키지(`dx bundle`)에서는 macOS·Windows 아이콘이 `Dioxus.toml`의 `[bundle] icon`으로 들어갑니다.
dx(0.7)는 개발 빌드와 iOS 빌드에 아이콘을 넣지 않으므로, 아이폰은 위 스크립트가, 맥 앱은 아래 스크립트가 넣습니다.

```bash
scripts/mac-app.sh   # 맥 앱을 개발 빌드로 만들어 아이콘을 넣고 실행
```
Android도 dx가 앱 이름·versionCode·아이콘을 정하지 못해서, 아래 스크립트가 dx build 뒤에 Gradle 프로젝트를 고쳐 다시 빌드합니다.
뒤로 가기 버튼을 앱 안의 이전 화면으로 보내고 화면 가장자리(상태 표시줄) 여백을 주는 `scripts/android/MainActivity.kt`도 이 스크립트가 넣습니다.
운영 서버(`https://live.duse.dev`)를 넣어 빌드합니다.

```bash
scripts/android.sh           # 디버그 APK를 켜진 에뮬레이터·폰에 설치하고 실행
scripts/android.sh release   # 업로드 키로 서명한 AAB·APK (app/dist/, ANDROID_KEYSTORE 필요)
```

Android 빌드에 필요한 것(2026-12-08 이 맥 기준): Android SDK의 `platforms;android-36`, `build-tools;36.1.0`, `ndk;29.0.14206865`,
`rustup target add aarch64-linux-android`, 릴리스 빌드에는 JDK 21(`brew install openjdk@21`, AGP 8.7의 Lint가 JDK 25에서 실패함).
자세한 기록은 `.scratch/android-store/issues/01-android-build-env.md`에 있습니다.

## 구조

```
app/
├── Cargo.toml        플랫폼별 feature(web/desktop/mobile)와 의존성
├── Dioxus.toml       앱 이름·번들 ID, 웹 개발 서버의 API 프록시
├── assets/
│   ├── main.css          ../web/src/index.css를 복사한 스타일
│   ├── hls.light.min.js  HLS 재생 (hls.js)
│   └── broadcaster.js    방송하기의 카메라와 WHIP 송출 (WebView 안에서 실행)
└── src/
    ├── main.rs       진입점. 로그인 상태 context와 라우터를 띄운다
    ├── route.rs      화면 주소(Route enum). ../web/src/App.tsx와 같은 경로
    ├── config.rs     서버 주소. 서버가 준 상대 경로를 플랫폼에 맞는 절대 주소로 바꾼다
    ├── auth.rs       로그인 상태(Auth)와 RequireLogin
    ├── api/
    │   ├── client.rs 공통 HTTP 처리: 쿠키 세션, CSRF 헤더, ProblemDetail 오류
    │   └── mod.rs    API 함수와 응답 타입 (../web/src/api.ts와 대응)
    ├── components/   여러 화면이 쓰는 컴포넌트 (머리글 Shell 등)
    └── pages/        화면 하나당 컴포넌트 하나. 이름은 Route 항목과 같다
```

## 서버와 통신하는 방식

- **로그인**: 서버의 세션 쿠키 방식(ADR-0003)을 그대로 씁니다. 웹은 브라우저가 쿠키를 관리합니다.
  데스크톱·모바일은 `reqwest`의 쿠키 저장소가 세션 쿠키와 `XSRF-TOKEN`을 들고 있다가,
  상태를 바꾸는 요청에 `X-XSRF-TOKEN` 헤더를 붙입니다. 서버는 바꾸지 않아도 됩니다.
  쿠키는 앱 데이터 폴더에 저장해 앱을 다시 켜도 로그인이 유지됩니다 (서버 세션이 살아 있는 동안).
- **주소**: 앱에는 웹 같은 origin이 없습니다. 그래서 `config::resolve`가 `/api`·`/media`는 Spring(8180)으로,
  `/hls`는 MediaMTX HLS(8888)로, `/whip`은 MediaMTX WHIP(8889)으로 보냅니다.
  안드로이드 에뮬레이터에서는 개발 PC가 `10.0.2.2`로 보입니다. 실제 서버 주소는 빌드할 때
  `API_ORIGIN`, `HLS_ORIGIN`, `WHIP_ORIGIN` 환경 변수로 넣습니다.

## 서버 연동 테스트

서버를 띄운 뒤 아래 명령을 실행하면 데스크톱·모바일 경로를 확인합니다.
테스트는 매번 새 회원으로 가입 → 로그아웃 → 로그인을 거치고, 동영상 업로드도 확인합니다.
업로드 테스트에 쓸 짧은 영상 파일 경로를 `UPLOAD_TEST_FILE`로 넘깁니다 (없으면 업로드 테스트는 건너뜁니다).

```bash
UPLOAD_TEST_FILE=/path/to/short.mp4 cargo test --no-default-features --features desktop -- --ignored
```

## 진행 상황

웹(`../web`)의 화면을 모두 옮겼습니다. 작업 목록과 확인 기록은 `../.scratch/dioxus-app/`에 있습니다.

| 화면 | 확인 |
|---|---|
| 머리글(아이콘), 로그인, 회원가입, 로그아웃 | 웹 빌드, iOS 시뮬레이터 |
| 라이브 목록, 라이브 시청 (재생, 댓글, 후원 알림, 제목 변경·종료) | 웹 빌드 |
| 동영상 목록, 상세 (재생, 화질 선택, 수정·삭제, 댓글) | 웹 빌드, iOS 시뮬레이터 |
| 업로드 (진행률) | 웹 빌드, 데스크톱 경로는 서버 연동 테스트 |
| 방송하기 (카메라 미리보기, WHIP 송출, 종료) | 웹 빌드 (가짜 카메라) |
| 후원하기, 결제 결과, 후원 내역 | 웹 빌드 (토스페이먼츠 테스트 결제창 열기·닫기까지) |

## 플랫폼별로 따로 확인해야 할 것

- **HLS 재생**: `components/hls_player.rs`는 빌드마다 순서가 다릅니다.
  웹 빌드는 웹과 같이 hls.js(`assets/hls.light.min.js`, 1.7.4)를 먼저 씁니다 (화질 선택 가능).
  앱의 라이브(`/hls`)는 hls.js를 씁니다. macOS WKWebView의 자체 재생은 저지연 라이브를 첫 장면에서 멈춘 채
  따라가지 못했고, MediaMTX는 CORS를 허용합니다. 다만 iOS는 송출 소리(Opus)가 든 HLS를 재생하지 못해서,
  Opus를 못 푸는 기기는 라이브를 WebRTC(WHEP)로 받습니다(ADR-0006, 웹도 같음). 앱의 동영상(`/media`)은 `<video>`가 HLS를 바로 재생할 수 있으면
  (macOS·iOS) 그쪽을 씁니다. 서버의 `/media`가 CORS 헤더를 주지 않아 hls.js로는 앱 origin에서 받을 수 없기 때문이고,
  그래서 맥·iOS 앱의 동영상에는 화질 선택이 없습니다. Windows(WebView2)와 Android는 동영상도 hls.js를 쓰게 되므로
  운영 서버는 Caddy가 `/media`에 CORS 헤더를 붙입니다(`deploy/Caddyfile`). Windows 실기기 재생은 아직 확인하지 않았습니다.
- **방송하기(카메라·마이크, WebRTC/WHIP)**: 카메라와 송출은 `assets/broadcaster.js`가 WebView 안에서 합니다.
  권한 선언은 `Dioxus.toml`의 `[permissions]`에 있습니다 (iOS·macOS Info.plist, Android 매니페스트로 바뀝니다).
  데스크톱은 카메라 대신 화면(창·전체 화면)을 골라 송출할 수 있습니다. 소리는 마이크로 보냅니다.
  2026-11-18에 맥 앱에서 카메라 송출과 화면 송출, 아이폰 앱에서 카메라 송출을 확인했습니다. Info.plist에 카메라·마이크
  사용 설명(`NSCameraUsageDescription`, `NSMicrophoneUsageDescription`)이 없으면 WKWebView가 `navigator.mediaDevices`를
  아예 숨겨서 카메라도 화면 공유도 쓸 수 없습니다. `dx bundle`(0.7.10)은 `[permissions]`를 macOS Info.plist에 넣지 않으므로
  `scripts/bundle-desktop.sh`가 직접 넣습니다 (`dx build`는 넣습니다). Android는 실기기에서 확인해야 합니다.
- **업로드**: 데스크톱은 파일 선택 창이 준 경로의 파일을 reqwest로 조금씩 읽어 보냅니다.
  iOS·안드로이드는 Dioxus(0.7)의 파일 입력이 아무 창도 띄우지 않아서(네이티브 파일 창이 데스크톱에만 있음),
  `components/webview_file.rs`가 웹뷰 자체의 선택 창을 띄우고 고른 파일을 임시 파일로 옮겨 같은 방식으로 보냅니다.
  2026-11-18에 아이폰에서 사진 보관함의 영상을 올려 확인했습니다. 안드로이드는 확인하지 않았습니다.
- **후원 결제(토스페이먼츠)**: 웹 빌드는 앱 안에서 결제창을 엽니다. 데스크톱·모바일 앱은 결제창을 앱 안에 띄울 수 없어서
  (Dioxus 앱은 http(s) 이동을 모두 기본 브라우저로 넘깁니다) 기본 브라우저에서 결제합니다(ADR-0005).
  앱이 후원을 만들고 결제 토큰을 받아 웹(`WEB_ORIGIN`, 기본 `localhost:5173`)의 `/checkout?token=…`을 엽니다.
  결제 화면은 로그인 없이 토큰으로 그 후원 하나만 결제하므로 브라우저 로그인과 상관없이 앱 계정으로 후원됩니다.
  결제가 끝나면 웹이 `webbroadcast://live/{방송 id}` 딥링크로 앱을 다시 열고 앱은 후원한 방송 화면으로 갑니다(`src/app_link.rs`).
  방송이 삭제되었거나 결제 정보를 찾지 못하면 `webbroadcast://donations`(후원 내역)로 엽니다.
  iOS·Android의 딥링크 수신은 확인하지 않았습니다.
- **로그인 유지**: 데스크톱·모바일은 API 서버로 보낼 쿠키를 앱 데이터 폴더의 `cookies` 파일에 적어 두고 다시 켤 때 읽습니다.
  서버 세션은 30분 동안 요청이 없으면 끝나므로(`spring.session.timeout`) 그 뒤에는 다시 로그인해야 합니다.
- **웹 빌드의 미디어 주소**: dx의 proxy는 경로 앞부분을 떼어 주지 못하므로 웹 빌드에서도 `/hls`, `/whip`은
  MediaMTX(8888, 8889)로 바로 보냅니다.
