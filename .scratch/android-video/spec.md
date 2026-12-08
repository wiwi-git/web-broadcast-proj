# 설명 영상 자료: Android 앱을 원스토어에 올리기

Status: 자료 모으는 중 (2026-12-08 시작). **원스토어 검증 승인(배포)까지 계속 갱신한다.** 영상 제작은 그 뒤에 새 세션에서 한다.

Web Broadcast 시리즈의 다음 편(⑨ 예정)이다. ⑧(Microsoft Store 편, `.scratch/store-video/spec.md`, `presentation/store/`)의 뒤를 잇는다.
이 문서는 영상을 만드는 새 세션이 **이것만 읽고 시작할 수 있게** 작업을 모은 것이다. 자세한 내용은 각 항목의 원본 문서를 본다.

## 갱신 규칙

- 작업이 하나 끝날 때마다 "시간 순서"에 한 줄, 새로 확인한 사실은 "사실 확인"에, 찍은 화면은 "캡처 목록"에 더한다.
- 원스토어 요구 조건의 상태가 바뀌면 `.scratch/android-store/onestore-requirements.md`(체크표)를 먼저 고치고, 여기 "요구 조건 요약"을 맞춘다.
- 확인하지 않은 것은 "확인하지 못한 것"에 두고 영상에서 "된다"고 말하지 않는다.
- 맨 아래 "바뀐 기록"에 날짜와 한 줄.

## 시리즈 규칙 (⑧과 같다)

- 시리즈와 서비스 이름은 **Web Broadcast**, 보이는 제품 이름은 **Duse Live**. 다른 회사 스트리밍 서비스 이름을 대본·화면·문서·커밋 어디에도 쓰지 않는다.
- 만드는 방식: Edge TTS `ko-KR-SunHiNeural` 나레이션, 하단 자막, 배경음악 없음. 장면은 HyperFrames HTML, macOS Apple SD Gothic Neo로 렌더. 도구는 `presentation/tools/`, 참고 프로젝트는 `presentation/store/`(⑧).
- 영상 프로젝트는 `presentation/<이름>/`에 둔다. mp4, 음성, 캡처 원본은 git에 넣지 않는다.
- 개인정보: 원스토어 판매자 정보(이름·주소 등)는 스토어에 공개되지만 영상에서는 가린다(⑧에서 게시자 실명을 가린 것처럼). 업로드 키 비밀번호, 키 파일 내용은 절대 화면에 나오지 않게 한다.

## 한 줄 줄거리 (초안, 배포 결과에 따라 고친다)

> Windows는 Microsoft가 서명해 Store에 올려 줬다. 다음은 Android. Google Play는 테스터 12명과 14일이 필요하고 갤럭시 스토어는 사업자 서류가 필요해서, 개인이 무료로 낼 수 있는 원스토어를 골랐다. "같은 코드로 Android도 된다"던 Dioxus 앱은 처음 실행해 보니 뒤로 가기 한 번에 죽었고, 이번에는 **내가 만든 키**가 앱의 신분증이 됐다. 원스토어의 요구 조건을 표로 대조해 보니, 한국 법 때문에 채팅방 안내 문구와 권한 고지가 더 필요했다.

## 시간 순서 (사실 기록)

| 날짜 | 한 일 | 원본 |
|---|---|---|
| 12-08 | 두 번째 스토어 조사. 원스토어(개인 무료), 갤럭시 스토어(무료 앱도 사업자 검증 → 보류), Google Play(US$25 + 새 개인 계정은 테스터 12명·14일 비공개 테스트 → 나중) | `.scratch/android-store/spec.md` "스토어 선택" |
| 12-08 | 빌드 도구 설치: NDK r29, platform 36, Rust Android 타깃, JDK 21. 막힌 것 셋(SDK 도구 위치, 빈 debug.keystore, JDK 25에서 Lint 실패) | issues/01 |
| 12-08 | dx가 앱 이름(WebBroadcastApp)·versionCode(늘 1)·아이콘을 못 정해서 `app/scripts/android.sh`로 빌드 뒤 고침. targetSdk 36 | issues/01, 03, 04 |
| 12-08 | 에뮬레이터 첫 실행(Android 14·16): 첫 실행 안내, 동영상 재생, 오류·다시 시도, 후원 숨김 확인 | issues/02 |
| 12-08 | 버그 ①: 뒤로 가기가 어느 화면에서든 앱을 닫고, 닫힐 때 앱이 죽음(SIGABRT) → 라우터와 Android 뒤로 가기를 잇는 다리(`android_back.rs` + `MainActivity.kt`) | issues/02 "찾아서 고친 것 1" |
| 12-08 | 버그 ②: Android 15+ 가로 화면에서 상태 표시줄이 머리글과 겹침(edge-to-edge 강제, 웹뷰 safe-area가 카메라 구멍만 알려 줌) → MainActivity에서 여백 | issues/02 "찾아서 고친 것 2" |
| 12-08 | Android 아이콘: adaptive icon(벡터로 옮김) + 밀도별 PNG | issues/03 |
| 12-08 | 업로드 키 생성(`~/.android-keys`, 비밀번호는 사용자만 앎, 키체인), 서명한 0.1.6 APK 12.2MB·AAB 12.5MB. 원스토어엔 APK로 내기로 | issues/04 |
| 12-08 | 커밋 `c646437` (android-store 브랜치) | git |
| 12-08 | 원스토어 개발자 문서를 읽고 요구 조건 체크표 작성. ⚠️ 채팅방 안내 문구, 권한 사전 고지 / 🔶 가입 화면 법정 고지, Google 개발자 인증 | `.scratch/android-store/onestore-requirements.md` |
| 12-08 | ⚠️ 두 개 고침: 채팅방 주의·제재 안내 문구(앱·웹 같은 문구), 방송하기 전 카메라·마이크 접근권한 안내 화면("다음"을 눌러야 Android 권한 창). 에뮬레이터에서 거부해도 앱이 살아 있는 것까지 확인 | onestore-requirements.md U1, R4 |
| 12-08 | 고친 코드로 서명한 0.1.6을 다시 빌드(같은 키, versionCode 106). 올리기 전이라 버전은 그대로 | issues/04 |
| 12-08 | 릴리스 0.1.6 통합 테스트(에뮬레이터, 로그인 없이): 대부분 통과. **글자 크기를 바꾸거나 다른 경로로 연 뒤 아이콘을 누르면 앱이 죽는 문제**를 찾음(dx 템플릿 한계) | issues/02 "릴리스 0.1.6 통합 테스트", "4." |
| 12-08 | 매니페스트를 고쳐(`configChanges` 확장, `singleTask`) 재생성 크래시 해결, 서명한 0.1.6 세 번째 빌드로 다시 통합 확인 | issues/02 "4.", issues/04 |
| 12-08 | 원스토어엔 테스터 배포가 없어 Firebase App Distribution으로: 프로젝트 `duse-live` 만들고 서명한 0.1.6을 올려 본인에게 초대. 원스토어엔 Apple의 "기능 부족" 같은 심사 항목이 없다(앱기능 > 완성도만) | issues/05 |
| 12-08 | 패키지 이름을 `com.webbroadcast.app` → `dev.duse.live.app`(주소 live.duse.dev를 뒤집음). 스토어에 올리면 못 바꾸므로 지금. Windows는 Partner Center가 정한 `8458D277.DuseLive`라 상관없음. 다시 빌드해 Firebase에 새 앱으로 올림 | issues/04, 05 |
| (예정) | 실기기 확인(05) → 원스토어 가입·등록(06) → 검증 요청·결과(07) → 다운로드 페이지 | issues/05~07 |

## 요구 조건 요약 (체크표에서 옮김, 2026-12-08)

원본: `.scratch/android-store/onestore-requirements.md` (항목 번호 B1, U1 등은 그 표와 같다)

| 분야 | 원스토어가 요구한 것 | 우리 앱 |
|---|---|---|
| 서명 | 디버그 키 말고 **내 private key**로 서명, 업데이트마다 versionCode 증가 | ✅ 업로드 키, 0.1.6 → 106 |
| 메타데이터 | 테스트 목적 앱 금지, 모든 연령에 맞는 설명·이미지 | ✅ |
| 결제 | 디지털 결제는 원스토어 결제·외부결제 API만 | ✅ 앱에서 후원 숨김 |
| 채팅 | **앱 안 채팅이 있으면 채팅방에 주의·제재 안내 문구** (대한민국) | ⚠️ 없었음 → ✅ 추가 |
| 접근권한 | **동의 전에 필수/선택, 항목과 이유를 고지** (대한민국) | ⚠️ 안드로이드 권한 창만 떴음 → ✅ 안내 화면 추가 |
| 개인정보 | 처리방침 공개, 법정 고지(항목·목적·보유기간·거부권) + 명시적 동의 | ✅ 방침 / 🔶 가입 화면엔 체크 하나 |
| UGC | 불법촬영물 등 디지털 성범죄에 쓰일 수 있는 상품 금지 | ✅ 약관·신고·운영자 조치 |
| 기능 | 주요 기능 정상, **다른 앱마켓 유도 금지** | ✅ (뒤로 가기 버그 고친 뒤), 다운로드 버튼은 웹에만 |
| 등급 | IARC 필수 + 비게임은 원스토어 등급 따로 | ⏳ MS Store IARC ID 재사용 |
| 바이너리 | Google Android 개발자 인증 상태 조회(미인증도 등록 가능) | 🔶 조사 필요 |

영상 포인트: MS Store(⑧)는 UGC 신고·운영·약관을 요구했고 이미 만들었다. 원스토어는 그것들은 그대로 통과하고, **한국 법에서 오는 요구**(채팅 안내, 권한 고지, 개인정보 법정 고지)가 새로 나왔다. "스토어마다 다른 체크리스트"를 ⑧의 표와 나란히 보여 주면 좋다.

## 장면 후보 (제안. 영상 만들 때 사용자와 정한다)

| # | 장면 | 내용 | 원본 / 화면 소스 |
|---|---|---|---|
| 0 | 인트로 | 원스토어의 Duse Live 페이지(승인 뒤) → "Android에서 한 번도 켜 본 적 없던 앱" | 원스토어 상세 페이지 캡처 (승인 뒤) |
| 1 | 왜 원스토어인가 | 세 스토어 비교표: 등록비, 개인 가능 여부, 테스트 조건. 갤럭시 스토어 보류 이유, Play의 12명·14일 | spec.md "스토어 선택" |
| 2 | 같은 코드의 실제 | `dx build --platform android` 통과까지: NDK, 16KB 페이지, 막힌 셋(빈 디버그 키, JDK 25 Lint, SDK 도구). dx가 못 해 주는 것(이름·versionCode·아이콘) → 스크립트 | issues/01 |
| 3 | 첫 실행 | 에뮬레이터 두 대(Android 14, 16). 첫 실행 안내 → 동영상 재생 → 비행기 모드 오류 화면 | issues/02, `shots/01·05·07` |
| 4 | 반전 ① 뒤로 가기 | 동영상 화면에서 뒤로 → 앱이 꺼짐, 로그의 SIGABRT. 웹 라우터 기록 vs 웹뷰 기록. 다리(`__duseBack`) 그림 | issues/02 "고친 것 1" |
| 5 | 반전 ② 화면 가장자리 | 가로 화면 겹침 전/후. iOS용 safe-area CSS가 Android에선 반만 맞는 이유(카메라 구멍) | issues/02 "고친 것 2", `shots/12` |
| 5b | 반전 ③ 글자 크기 | 통합 테스트에서 발견: 설정에서 글자 크기를 바꾸면 앱이 꺼짐. 웹 앱에는 없는 "설정이 바뀌면 액티비티를 다시 만든다"는 Android 규칙과, 다시 만들 수 없는 Rust 웹뷰. 매니페스트 두 줄(`configChanges`, `singleTask`)로 "다시 만들지 말고 그대로 받아라". 표시 크기를 바꾸면 화면만 다시 배치되는 장면 | issues/02 "4." |
| 6 | 아이콘 | adaptive icon 안전 영역(108dp 중 66dp), 파일 9개 | issues/03, `shots/11` |
| 7 | 키가 신분증 | MS Store(Microsoft 서명) vs 원스토어(내 키). 키를 잃으면 업데이트 불가, 보관 방법, 비밀번호를 에이전트가 모르게 터미널에서 직접 입력. 디버그 90MB → 릴리스 12MB. APK vs AAB 선택 | issues/04 |
| 8 | 원스토어 체크표 | 요구 조건 표 → 우리 앱 대조 → ⚠️ 두 줄. 한국 법(채팅 안내, 접근권한 고지) | onestore-requirements.md |
| 9 | 고치기 | 채팅 안내 문구(댓글 제목 바로 아래, 늘 보임), 권한 안내 → Android 권한 창 두 개 → 거부해도 "허용해 주세요"만 뜨고 앱은 그대로. ⚠️ 두 줄이 ✅로 바뀌는 표 | `shots/14~17`, onestore-requirements.md U1·R4 |
| 10 | 실기기·가입·제출 | 폰에서 방송하기, ONEconsole 가입(판매자 정보 공개 주의), 등록 정보, 검증 참고사항 | issues/05~07 (예정) |
| 11 | 결과 | 검증 승인 또는 반려 결과서 → 고친 것. 다운로드 페이지에 Android 추가 | issues/07 (예정) |
| 7b | 패키지 이름 | 스토어마다 "앱의 이름표"가 다르다: Windows는 Store가 정해 줌(`8458D277.DuseLive`), Android는 내가 정하고 한 번 올리면 영원(`dev.duse.live.app` = 주소 뒤집기). 올리기 직전에 바꾼 이야기 | issues/04 "네 번째 빌드" |
| 10a | 테스터에게 먼저 | iOS TestFlight와 비교: 원스토어엔 없음 → Firebase App Distribution. 같은 서명 APK를 그대로 올림 | issues/05 |
| 12 | 다음 | 같은 키·빌드로 Google Play 비공개 테스트, Firebase로 푸시 알림 | spec.md |

## 캡처 목록

이미 있는 것 (`.scratch/android-store/shots/`, git 제외, 1440×3120 에뮬레이터 화면):

| 파일 | 장면 | 내용 |
|---|---|---|
| `01-launch.png` | 3 | 첫 실행 안내 (Android 14) |
| `03-videos.png` | 3 | 동영상 목록 |
| `05-vod-play.png` | 3 | 동영상 재생 중 |
| `07-offline.png` | 3 | 네트워크를 끊었을 때 오류·다시 시도 |
| `11-drawer.png` | 6 | 앱 서랍의 Duse Live 아이콘 |
| `12-api36-landscape.png` | 5 | 고친 뒤 Android 16 가로 화면 |
| `13-api36-keyboard.png` | 5 | 고친 뒤 키보드와 입력칸 |
| `14-chat-notice.png` | 9 | 종료된 방송 화면의 채팅 안내 문구 (Android 14) |
| `15-permission-notice.png` | 9 | 방송하기 전 접근권한 안내 |
| `16-permission-dialog.png` | 9 | "다음" 뒤 Android 카메라 권한 창 |
| `17-permission-denied.png` | 9 | 권한을 거부한 뒤 방송 화면 |

다시 찍어야 하는 것 (전/후 비교용. 고치기 전 상태는 `git stash` 없이 이전 커밋으로 빌드해야 한다):

- [ ] 고치기 전 가로 화면 겹침 (Android 16) — 이번 세션 임시 폴더에만 있었다. 커밋 `494fd39`(고치기 전) 코드로 다시 빌드해 찍는다
- [ ] 뒤로 가기에 앱이 꺼지는 장면 (화면 녹화) — 같은 방법
- [ ] 글자 크기를 바꾸면 앱이 꺼지는 장면과 고친 뒤 (화면 녹화) — 커밋 `0fa7b48` 이전 코드 vs 이후
- [ ] 터미널: `dx build --platform android` 성공, `apksigner verify` 결과
- [ ] 원스토어 개발자 문서의 가이드라인 페이지(채팅 안내 조항)
- [ ] Firebase 콘솔 App Distribution 릴리스 화면, 폰의 초대 메일·App Tester 설치 화면
- [ ] 실기기: 방송하기 권한 창, 송출 (05)
- [ ] ONEconsole: 등록 화면, 바이너리 업로드 결과(서명·Android 개발자 인증), 검증 요청, 결과 (06·07). 판매자 실명·주소는 가린다
- [ ] 원스토어 앱/웹의 Duse Live 상세 페이지 (승인 뒤)

## 사실 확인

| 장면 | 말할 내용 | 근거 |
|---|---|---|
| 1 | 원스토어 개인개발자 가입 가능, 무료 앱은 정산정보 없이 | spec.md (원스토어 문서 `docs/member/sign-up.md`, `help/faq/member.md`) |
| 1 | 갤럭시 스토어 무료 앱도 commercial seller 승인 필요 | spec.md (삼성 문서 링크) |
| 1 | Play 새 개인 계정은 테스터 12명 이상·14일 연속 비공개 테스트 | spec.md (Play 고객센터 14151465) |
| 2 | dx 0.7.10 템플릿: Gradle 9.1, AGP 8.7.0, Kotlin 2.0.20, versionCode 고정 1, 기본 min 24·target 34 | issues/01 (dx 바이너리의 템플릿 문자열) |
| 2 | 빈 debug.keystore(항목 0개) 때문에 디버그 패키징 실패 | issues/01 "막힌 것 2" |
| 2 | AGP 8.7 Lint가 JDK 25 버전 문자열을 못 읽음, JDK 21로 해결 | issues/01 "막힌 것 3" |
| 2 | NDK r29 빌드의 `libmain.so` LOAD 정렬 0x4000(16KB), `zipalign -P 16` 통과 | issues/01, 04 |
| 4 | 뒤로 가기 → 액티비티 종료 → `FORTIFY: pthread_mutex_lock called on a destroyed mutex` SIGABRT, Android 16 릴리스에서 매번 | issues/02 |
| 4 | dx의 WryActivity는 웹뷰 `canGoBack()`만 본다 | 생성된 `WryActivity.kt` (issues/02) |
| 5 | targetSdk 35+는 Android 15부터 edge-to-edge 강제, 웹뷰 safe-area-inset은 카메라 구멍만 | issues/02 (에뮬레이터에서 세로는 맞고 가로는 0) |
| 6 | 108dp 캔버스, 안전 영역 지름 66dp, 로고를 68dp로 | issues/03 |
| 7 | 업로드 키: PKCS12, RSA 4096, 10000일, `CN=Duse Live`, 인증서 SHA-256 `53:70:94:62:…:31:88` | issues/04 |
| 5b | 글자 크기 변경 → `destroyed mutex` SIGABRT, 명시적 인텐트 뒤 아이콘 → `ndk-context` `previous.is_none()` abort. 고친 뒤 7가지 경우 크래시 로그 0 | issues/02 "4." (에뮬레이터 Android 14) |
| 7 | APK 12.2MB, AAB 12.5MB, 디버그 APK 약 90MB, versionCode 106 | issues/04 |
| 7 | 원스토어: AAB로 올리면 APK로 못 돌아감, AAB는 원스토어 앱 서명 필요 | issues/04, 원스토어 문서 바이너리 |
| 10a | 원스토어 심사의 앱 기능 요구는 "완성도"(주요 기능 정상, 불편 없음, 다른 마켓 유도 금지)와 광고뿐. 베타게임존은 게임만 | 원스토어 가이드라인 앱기능, 베타·인디게임존 FAQ |
| 8 | 원스토어 요구 조건 각 줄 | onestore-requirements.md "출처" 열 |
| 9 | Android 매니페스트의 위험 권한은 CAMERA, RECORD_AUDIO 둘뿐(INTERNET은 일반 권한) | 생성된 AndroidManifest.xml |
| 9 | 권한 안내 → "다음" → 카메라·마이크 권한 창 차례로, 거부해도 앱 유지 | 에뮬레이터(Android 14), shots/15~17. 로그인 검사를 잠시 뺀 빌드로 찍었다 |

## 확인하지 못한 것 (영상에서 단정하지 않는다)

- 원스토어 가입 때 휴대폰 본인인증 여부, 등록비 0원 여부(가입 화면에서 확인)
- 원스토어 이미지 규격 숫자, 카테고리 이름
- 채팅 안내 문구의 원스토어 공지 원문 요구 수준
- Google Android 개발자 인증과 원스토어 설치의 관계
- 실기기(삼성 폰 등)에서 방송하기·업로드·딥링크
- 로그인 뒤 기능(채팅, 신고 창, 탈퇴)을 Android에서. 로그인한 상태로 권한 안내 → 방송하기까지 이어지는지
- 채팅 안내 문구가 원스토어 공지 원문의 요구에 맞는지

## 정할 것 (영상 만들 때)

- 한 편으로 할지(⑧은 약 10분), 빌드 편과 스토어 편으로 나눌지
- 보는 사람(⑧처럼 강사·동료 개발자)
- 반려가 나오면 그 이야기를 중심에 둘지

## 바뀐 기록

- 2026-12-08: 처음 작성. issues/01~04 작업, 원스토어 요구 조건 체크표, 캡처 7장
- 2026-12-08: U1 채팅 안내 문구, R4 접근권한 안내 고침. 캡처 14~17 추가
- 2026-12-08: 고친 코드로 릴리스 0.1.6 다시 빌드
- 2026-12-08: 릴리스 통합 테스트 결과, 액티비티 재생성 크래시 발견
- 2026-12-08: 재생성 크래시 고침, 릴리스 세 번째 빌드
- 2026-12-08: Firebase App Distribution으로 0.1.6 테스터 배포, 원스토어 기능 요구 확인
- 2026-12-08: 패키지 이름 dev.duse.live.app으로 변경
