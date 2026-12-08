# 02. 에뮬레이터에서 첫 실행

Status: needs-info (로그인이 필요한 항목과 라이브 시청이 남았다. 2026-12-08)
Blocked by: 01

## 할 일

`dx serve --platform android`로 에뮬레이터에서 앱을 띄우고, 운영 서버(`https://live.duse.dev`)에 붙여 확인한다.
운영 서버는 평소 live-off로 꺼 두므로, 확인 전에 켜야 하는지 사용자에게 묻는다.

→ `dx serve` 대신 `app/scripts/android.sh`로 운영 서버 주소를 넣은 디버그 APK를 만들어 설치했다.
2026-12-08에 운영 API는 응답했다(방송·동영상 목록이 나옴). 진행 중인 방송은 없었다. 서버는 켜거나 끄지 않았다.

- [x] 첫 화면, 첫 실행 안내(store-submission 18편): 안내가 뜨고, "확인하고 시작" 뒤 앱을 완전히 껐다 켜도 다시 뜨지 않는다(`files/content-notice-v1`)
- [ ] 회원가입·로그인, 앱을 껐다 켜도 로그인 유지(쿠키 파일): 로그인 화면이 열리고 키보드 입력은 된다. 운영 서버에 계정을 만들거나 데모 계정으로 로그인하는 것은 사용자 몫으로 남겼다. 쿠키 파일(`files/cookies`)은 로그인 없이도 써진다
- [ ] 라이브 시청(hls.js, Opus 소리 재생 여부): 진행 중인 방송이 없어서 못 봤다. 데모 방송을 켜야 한다
- [x] 동영상 재생(`/media`, hls.js): 목록·썸네일이 나오고 "demo vod 1"이 재생된다(5초 지점 확인). **화질 선택은 보이지 않았다**: 앱은 화질이 2개 이상일 때만 보여 주는데(`hls_player.rs`) 데모 동영상이 1개 화질인 것으로 본다(확인 안 함)
- [x] 오류·다시 시도 화면: Wi-Fi·데이터를 끄고 켜면 "서버에 연결하지 못했습니다… 다시 시도"가 뜨고, 네트워크를 켜고 "다시 시도"를 누르면 목록이 나온다
- [x] 후원 버튼이 숨겨져 있음: 머리글, 방송 목록, 동영상 화면 어디에도 없다
- [ ] 신고, 내 계정, 탈퇴 화면이 열림: 로그인 전에 "신고"를 누르면 로그인 화면으로 간다(설계대로). 로그인 뒤 신고 창, 내 계정, 탈퇴는 못 봤다

## 확인에 쓴 에뮬레이터

| 이름 | Android | 비고 |
|---|---|---|
| Pixel_7_Pro_API_34 (원래 있던 것) | 14 (API 34) | 위 체크 항목 대부분 |
| Duse_API_36 (새로 만듦, `~/.android/avd/`) | 16 (API 36) | targetSdk 36의 화면 가장자리, 뒤로 가기, 릴리스 빌드 |

avdmanager가 brew의 cmdline-tools 위치에서 SDK를 찾지 못해, Duse_API_36은 기존 AVD의 `config.ini`를 복사해 이미지 경로만 바꿔 만들었다.

## 찾아서 고친 것

### 1. 뒤로 가기 버튼이 어느 화면에서든 앱을 닫고, 닫힐 때 앱이 죽었다

- dx의 `WryActivity`는 웹뷰 자체의 방문 기록(`canGoBack`)만 보고 뒤로 간다. 앱 화면 이동은 Dioxus 라우터가 하므로 그 기록이 늘 비어 있다.
  그래서 동영상 화면에서 뒤로 가기를 눌러도 목록으로 가지 않고 앱이 닫혔다.
- 앱이 닫히면(액티비티 종료) 렌더 스레드가 `FORTIFY: pthread_mutex_lock called on a destroyed mutex`로 SIGABRT. 다시 열면 처음부터 뜬다. API 36 릴리스 빌드에서 매번 재현됐다. Play Console 같은 곳에서는 비정상 종료로 집계될 수 있다.
- 고친 것:
  - `app/scripts/android/MainActivity.kt`: dx가 만드는 MainActivity를 덮어쓴다. 뒤로 가기를 `OnBackPressedDispatcher`로 받아(Android 13 이상의 새 뒤로 가기 방식과도 맞음) 웹 쪽 `window.__duseBack()`에 묻고, 돌아갈 화면이 없으면 액티비티를 끝내지 않고 `moveTaskToBack(true)`로 앱을 뒤로 보낸다.
  - `app/src/components/android_back.rs`(Android에서만 컴파일): 라우터에 돌아갈 화면이 있는지(`can_go_back`)를 화면이 바뀔 때마다 웹뷰에 알려 주고, `__duseBack()`이 불리면 `go_back()` 한다. `components/shell.rs`에서 모든 화면에 붙였다.
- 확인(API 36): 동영상 보기 → 뒤로 → 동영상 목록 → 뒤로 → 라이브 → 뒤로 → 홈 화면, 프로세스는 살아 있고 다시 열면 그 화면 그대로다. 비정상 종료 로그 없음.

### 2. Android 15 이상에서 가로 화면의 머리글이 상태 표시줄과 겹쳤다

- targetSdk 35 이상이면 Android 15부터 앱이 상태 표시줄·내비게이션 바 아래까지 그려진다(edge-to-edge 강제).
- CSS는 iOS용으로 `env(safe-area-inset-top)`을 쓰는데, Android 웹뷰는 카메라 구멍(display cutout) 영역만 알려 준다. 세로에서는 카메라 구멍이 위에 있어 우연히 맞았고, 가로에서는 0이 되어 시계·배터리가 "Duse Live" 로고와 "로그인" 버튼 위에 겹쳤다.
- 고친 것: `MainActivity.kt`에서 웹뷰를 담은 화면에 시스템 바·카메라 구멍·키보드만큼 안쪽 여백을 주고, 웹뷰에는 여백을 넘기지 않는다(CSS 여백과 이중으로 들어가지 않게). 여백 부분은 앱 배경색 `#141517`.
- 확인: API 36 세로·가로, API 34 세로·가로에서 겹침과 이중 여백이 없다. API 36에서 비밀번호 칸을 누르면 키보드 위로 입력칸과 로그인 버튼이 보인다.

### 3. 앱 이름이 WebBroadcastApp이었다

- 03(아이콘)과 같이 `android.sh`가 `strings.xml`의 `app_name`을 Duse Live로 바꾼다.

## 릴리스 0.1.6 통합 테스트 (2026-12-08 오후, 커밋 `ec05e7e`의 서명한 APK)

`app/dist/DuseLive-0.1.6.apk`(SHA-256 `25792ab4…86df`)를 Pixel_7_Pro_API_34(Android 14)에 새로 설치해 운영 서버(`live.duse.dev`)로 확인했다. 로그인 없이 할 수 있는 것만 했다.

| 항목 | 결과 |
|---|---|
| 설치: versionCode 106, targetSdk 36, 서명 v3 | ✅ |
| 첫 실행 안내 → "확인하고 시작" → 앱을 완전히 껐다 켜도 다시 안 뜸 | ✅ |
| 라이브 목록(진행 중 0개, 종료된 방송 8개) | ✅ |
| 종료된 방송 화면: 채팅방 안내 문구(U1)가 댓글 제목 아래에 보임 | ✅ |
| 로그인 전 "신고" → 로그인 화면 | ✅ |
| 동영상 목록 → demo vod 1 재생(영상 5초 지점, 오디오 출력 started) | ✅ `shots/18·19` |
| 로그인 전 "방송하기" → 로그인 화면(권한 안내는 로그인 뒤라 못 봄) | ✅ |
| 뒤로 가기: 라우터 기록대로 돌아가고, 기록이 끝나면 앱이 뒤로 감(프로세스 유지) | ✅ |
| 홈 버튼 → 런처 아이콘으로 다시 열기: 같은 프로세스, 그 화면 그대로 | ✅ |
| 네트워크 끊기 → "서버에 연결하지 못했습니다" → 켜고 "다시 시도" → 목록 | ✅ |
| 가로 회전, 다크 모드 전환 | ✅ 앱 유지 |
| **글자 크기(font_scale) 변경** | ❌ **앱이 죽음** (아래 4) → 고친 뒤 ✅ |
| **`am start -n`(명시적 인텐트)으로 연 뒤 뒤로 → 런처 아이콘** | ❌ **앱이 죽음** (아래 4) → 고친 뒤 ✅ |

### 4. 화면(액티비티)이 다시 만들어지면 앱이 죽었다

- 글자 크기를 바꾸면 Android가 액티비티를 없애고 다시 만든다. 없애는 순간 1번과 같은 `FORTIFY: pthread_mutex_lock called on a destroyed mutex`로 SIGABRT.
- 앱이 명시적 인텐트로 열린 상태에서 런처 아이콘을 누르면 같은 프로세스에 액티비티가 하나 더 생긴다. 이때 dx/wry의 `WryActivity.create`가 Rust 쪽 Android 컨텍스트를 두 번 등록하려다 `ndk-context-0.1.1/src/lib.rs:87 assertion failed: previous.is_none()`으로 abort.
- 둘 다 이번 변경(채팅 안내, 권한 안내) 전부터 있던 dx 템플릿의 한계다. 생성된 매니페스트의 `configChanges`가 `orientation|screenLayout|screenSize|keyboardHidden`뿐이고 `launchMode`가 없다.
- 보통 쓰는 흐름(런처 아이콘, 홈, 뒤로, 회전, 다크 모드)에서는 재현되지 않았다. 사용자가 앱을 켜 둔 채 설정에서 글자 크기·표시 크기·언어를 바꾸고 돌아오면 죽는다.
- 고친 것: `app/scripts/android.sh`가 dx가 만든 매니페스트를 고친다.
  - `configChanges`를 `orientation|screenLayout|screenSize|smallestScreenSize|keyboardHidden|keyboard|navigation|touchscreen|fontScale|fontWeightAdjustment|density|uiMode|locale|layoutDirection|colorMode|mcc|mnc|grammaticalGender`로 넓혀, 설정이 바뀌어도 액티비티를 다시 만들지 않고 웹뷰가 그대로 받는다.
  - `launchMode="singleTask"`: 아이콘, 딥링크, 다른 앱 어디서 열어도 액티비티는 하나다.
- 확인(디버그, 그다음 서명한 릴리스, Android 14): 명시적 인텐트로 연 뒤 아이콘, 글자 크기 1.3, 표시 크기(`wm density 400`), 다크 모드, 실행 중 딥링크(`webbroadcast://live/…`), 딥링크로 시작한 뒤 아이콘, 홈 → 아이콘 모두 **같은 프로세스 유지, 크래시 로그 0**. 표시 크기를 바꾸면 화면이 다시 배치되고 되돌리면 원래대로 돌아온다. 이어서 첫 실행 안내, 채팅 안내 문구, 동영상 재생(오디오), 뒤로 가기 끝까지(런처로 돌아감)도 다시 통과.
- 남은 것:
  - 시스템이 메모리 때문에 액티비티만 없애는 경우, 개발자 옵션 "활동 유지 안함"에서는 여전히 죽을 수 있다(dx/wry 한계).
  - 글자 크기를 바꿔도 이미 열린 웹뷰의 글자 크기는 바로 따라가지 않는다(앱을 다시 켜면 반영되는지는 확인하지 않았다).
  - 딥링크는 앱을 열기만 하고 그 주소의 화면으로 가는지는 확인하지 않았다. Android에서 딥링크를 쓰는 곳(후원 결제 뒤 돌아오기)은 앱에서 숨겨져 있다.

## 확인하지 못한 것 (다음에)

- 로그인·회원가입, 로그인 유지, 채팅·댓글, 신고 창, 내 계정·탈퇴: 운영 계정이 필요하다. 에뮬레이터 창에서 사용자가 데모 계정(`demo@duse.dev`)으로 직접 로그인하면 이어서 볼 수 있다.
- 라이브 시청과 Opus 소리: 데모 방송(store-submission 22편)을 켜야 한다.
- 방송하기(카메라·마이크 권한, 송출), 업로드(웹뷰 파일 선택), 딥링크: 05(실기기)에서.
- 화질 선택: 여러 화질이 있는 동영상으로 다시 본다.

## 스크린샷

`.scratch/android-store/shots/` (git 제외 여부는 커밋할 때 정한다)

- `18-release-vod-before-play.png`, `19-release-vod-playing.png` 릴리스 0.1.6 통합 테스트의 동영상 재생
- `01-launch.png` 첫 실행 안내, `03-videos.png` 동영상 목록, `05-vod-play.png` 동영상 재생, `07-offline.png` 오류·다시 시도, `11-drawer.png` 앱 서랍의 아이콘(03), `12-api36-landscape.png` 고친 뒤 API 36 가로 화면, `13-api36-keyboard.png` 고친 뒤 키보드

## 영상 메모

- "같은 코드"의 함정 두 가지: 뒤로 가기(웹 라우터와 안드로이드 버튼 사이에 다리가 필요)와 화면 가장자리(iOS용 CSS가 안드로이드에서는 반만 맞음).
- 에뮬레이터 두 대로 본 이유: Android 14와 16은 화면 가장자리 규칙이 다르다. targetSdk를 올리면 새 규칙이 켜진다.
- 비행기 모드처럼 네트워크를 끊어 오류 화면을 보는 장면은 짧게 넣기 좋다.
