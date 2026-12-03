# 15. 제품 이름 Duse Live와 MSIX 패키지

Status: in-progress (2026-11-30, 브랜치 `email-account`). MSIX 빌드는 성공했고, Partner Center 업로드 검사가 남았다.

스토어 체크리스트 C-9와 D-10이다.

## 한 줄 요약

Partner Center에 **Duse Live**라는 이름을 예약했다. 사용자에게 보이는 이름을 모두 Duse Live로 바꾸고, Microsoft Store에 올릴 **MSIX 패키지**를 GitHub Actions의 Windows 러너에서 만들게 했다.

## 이름

- 사용자 결정(2026-11-30): "Web Broadcast"보다 제품다운 이름. 서비스 주소 `live.duse.dev`와 이어지는 **Duse Live**
- Partner Center 제품 ID (공개 값이다. 설치된 앱과 Store 페이지에서도 보인다)

| 항목 | 값 |
|---|---|
| Package/Identity/Name | `8458D277.DuseLive` |
| Package/Identity/Publisher | `CN=7E33DDC8-AA0A-4B42-88C0-A2391FD550E0` |
| PublisherDisplayName | 위대연 |

### 바꾼 곳 (보이는 이름만)

- 앱: 머리글 로고, 바닥글 ©, 창 제목(`app_link.rs`), `Dioxus.toml`의 웹 제목과 publisher, macOS DMG 볼륨 이름
- 웹: `<title>`, Open Graph, 머리글, 바닥글, 이용약관·개인정보처리방침의 서비스 이름과 운영자 이름(`legal.ts`)
- 서버 메일: 보내는 사람 기본값(`MAIL_FROM`), 인증·재설정 메일 제목과 본문
- 배포: 다운로드 페이지, duse.dev 랜딩의 서비스 목록(`services.json`), `env.example`, `secrets.sh`

### 그대로 둔 것

- 코드 식별자: 저장소 이름, 패키지(`com.webbroadcast`), 실행 파일 `web-broadcast-app.exe`, 번들 ID `com.webbroadcast.app`, 딥링크 `webbroadcast://`, k8s 네임스페이스
- 다운로드 파일 이름 `WebBroadcast-*.msi/.dmg` (다운로드 페이지와 릴리스가 이 이름을 가리킨다)
- 개발 문서, 발표 자료, 주석. 프로젝트 이름으로는 계속 "Web Broadcast"를 쓴다
- **운영 서버의 `.env`에 `MAIL_FROM`을 직접 적었다면** 그 값은 직접 바꿔야 한다

## MSIX

### 왜 MSIX인가

- MSIX로 내면 **Microsoft가 서명**해서 인증서를 살 필요가 없다. `.msi`로 내려면 신뢰할 수 있는 인증서 서명과 무음 설치 등이 필요하다(정책 10.2.9).
- 그래서 패키지는 **서명하지 않은 채** 올린다. 대신 이 파일은 PC에 바로 설치되지 않는다. 올리기 전에 시험하는 방법은 19번 문서.

### 파일

- `app/msix/AppxManifest.xml`
  - Identity와 PublisherDisplayName은 위 표의 값이다.
  - 버전은 `scripts/msix.sh`가 `Cargo.toml`에서 넣는다: `0.1.0` → `0.1.0.0`. Store는 마지막 자리를 0으로 요구한다.
  - `Windows.FullTrustApplication`, `runFullTrust`: 일반 Win32 앱(Dioxus + WebView2)으로 실행한다.
  - `internetClient`, `webcam`, `microphone`
  - `Microsoft.VCLibs.140.00.UWPDesktop` 의존성: Rust(MSVC) 실행 파일이 쓰는 Visual C++ 런타임을 Store가 함께 설치한다.
  - 언어는 `ko-KR`, 최소 Windows 10 1809(10.0.17763)
- `app/msix/Assets/`: Square44x44, Square150x150, Wide310x150, StoreLogo(50). `icons/make-icons.sh`가 `icon-1024.png`로 만든다.
- `app/scripts/msix.sh` (Windows Git Bash)
  - `bundle-desktop.sh`가 만든 릴리스 빌드 폴더를 통째로 담는다(`.pdb` 제외).
  - Windows SDK의 `makeappx.exe pack`으로 `app/dist/DuseLive-windows-x64.msix`를 만든다.
- `.github/workflows/desktop.yml`: Windows 러너가 MSI 다음에 MSIX를 만들어 결과물(artifact)로 남긴다. 서명하지 않은 패키지라 릴리스에는 붙이지 않는다.

### 넣지 않은 것: `webbroadcast://` 프로토콜

- 체크리스트에는 있었지만 넣지 않았다.
- 딥링크는 후원 결제가 끝난 뒤 앱으로 돌아오는 데만 쓰는데, 앱에서 후원을 숨겼다(13).
- Windows 앱은 딥링크로 받은 주소를 처리하는 코드가 없다. 지금 코드는 macOS·iOS의 창 이벤트만 받는다.
- 후원을 다시 켤 때 Windows 처리 코드와 함께 `uap:Protocol`을 넣는다.

### 확인한 점

- WebView2 데이터 폴더: MSIX 앱은 설치 폴더에 쓸 수 없다. Dioxus 0.7.10은 이 폴더를 `%LOCALAPPDATA%\<실행 파일 이름>`에 두고, MSIX가 그 경로를 패키지 전용 폴더로 돌려준다.
- 로그인 쿠키 파일(`%APPDATA%\com.webbroadcast.app\cookies`)도 마찬가지다.

## 확인한 것 (2026-11-30, 맥)

- `xmllint`로 매니페스트 XML이 올바른지 확인했다. 워크플로 YAML도 읽힌다.
- 아이콘 네 개의 크기를 확인했다.
- 앱 clippy(데스크톱·wasm), 웹 lint와 빌드, 서버 컴파일이 모두 통과했다.

**아직 확인하지 못한 것**
- MSIX 빌드(2026-11-30, Actions run 46363658362)는 성공했고, `DuseLive-windows-x64.msix`(약 4MB)가 결과물로 남았다.
  - 첫 실행(46362779478)은 실패했다. dx 빌드 폴더의 `assets`와 아이콘 폴더 `Assets`가 대소문자를 가리지 않는 Windows에서 겹쳐 아이콘이 `assets\Assets\`에 들어갔다. 패키지 안 아이콘 폴더를 `Images`로 바꿔 고쳤다.
- 그 다음에 할 일
  1. Partner Center에 올려 패키지 검사를 통과하는지 본다.
  2. 실제 Windows에서 카메라·마이크 권한과 로그인 유지를 확인한다.

## 영상 시나리오 메모

1. 이름 짓기: 도메인, 서비스 주소, 앱 이름을 하나로
2. "서명 = 돈"이 아닌 길: MSIX를 Store에 내면 Microsoft가 서명한다
3. 매니페스트 한 장에 담긴 것: 신원, 권한, 아이콘, 런타임 의존성

## 다시 빌드 (2026-12-01, main 41d911f)

- Actions run 46587965773에서 MSI, DMG, MSIX가 모두 성공했다.
- 결과물 `DuseLive-windows-x64.msix`(3.8MB)를 `.scratch/store-submission/package/`에 내려받았다. 이 폴더는 git에 넣지 않는다.
- 패키지 안을 열어 확인했다.
  - Identity: `8458D277.DuseLive`, Publisher `CN=7E33DDC8-…`, 버전 `0.1.0.0`, PublisherDisplayName `위대연`
  - 실행 파일에 `https://live.duse.dev`가 들어 있고 `localhost:8180`은 없다(운영 서버로 접속한다).
  - 문의 주소 `contact@duse.dev`가 들어 있다.
