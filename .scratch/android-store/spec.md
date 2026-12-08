# Android 앱 스토어 출시 (원스토어 먼저)

Status: in-progress (2026-12-08: 01·03 끝, 02는 로그인 필요 항목 남음, 04 끝(업로드 키 `~/.android-keys`, 서명한 0.1.6 APK·AAB), 05~07은 사람 차례)

## 왜

Microsoft Store(Windows, 0.1.6)에 이어 두 번째 스토어로 Android를 고른다.
Google Play는 등록비(US$25, 한 번)보다 **새 개인 계정의 비공개 테스트 조건(테스터 12명 이상, 14일 연속)**이 더 큰 장벽이다.
그래서 무료 스토어에서 Android 빌드를 먼저 다듬고, Play는 같은 빌드로 나중에 낸다.

## 스토어 선택 (2026-12-08 조사)

| 스토어 | 개인 등록 | 비용 | 결론 |
|---|---|---|---|
| **원스토어 (ONEconsole)** | `개인개발자`로 가입 가능, 사업자등록 필요 없음 | 무료 앱은 정산정보 없이 등록 | **먼저 낸다** |
| 갤럭시 스토어 | 무료 앱도 `commercial seller` 승인 필요(D-U-N-S 또는 사업 서류) | 가입비·연회비 없음 | 사업자 서류가 없어 보류 |
| Google Play | 개인 계정 가능 | US$25 한 번 | 비공개 테스트 12명·14일을 마친 뒤 |

### 원스토어 조건 (공식 문서 https://onestore-dev.gitbook.io/dev/)

- 가입: 14세 이상. 개인개발자는 이름, 영문 이름, 휴대폰, 생년월일, 주소를 입력한다. 판매자 이름·이메일·주소는 전자상거래법 때문에 **공개되고 비공개로 바꿀 수 없다**. (`docs/member/sign-up.md`, `help/faq/member.md`)
- 패키지: AAB와 APK 모두 받는다(최대 2GB). AAB는 minSdk 21 이상이고, AAB로 한 번 올리면 APK로 되돌릴 수 없다. (`docs/apps/product/android/binary.md`)
- 서명: 원스토어 앱 서명(원스토어가 키를 만들거나 내 키를 PEPK로 올림) 또는 내가 서명한 APK. **private key로 서명하지 않은 APK와 테스트 목적 앱은 반려**된다. (`docs/review/one-store-review-guideline/undefined-5.md`)
- 바이너리를 올리면 Google Android 개발자 인증 상태를 조회한다. 미인증이어도 등록은 된다.
- 결제: 디지털 콘텐츠 결제는 원스토어 인앱결제나 원스토어 외부결제 API만 쓸 수 있다. 앱은 이미 후원을 숨겼으므로(`app/src/config.rs`의 `SHOW_DONATIONS = false`, store-submission 13편) 해당 없음.
- 개인정보: 수집하는 앱은 개인정보 처리방침을 공개하고 법정 고지·동의 절차를 갖춘다. 이미 있다(store-submission 06편, `https://live.duse.dev`의 약관·방침 페이지).
- 연령등급: IARC 설문을 하거나 다른 스토어의 IARC ID를 넣는다. 비게임 앱은 국내 원스토어 등급도 따로 정한다. (`docs/apps/product/common-info/age-rating.md`)
- 심사: 영업일 최대 5일. 시스템 검증 → 가이드라인 검증. 반려되면 결과서가 메일로 온다.
- 테스트 계정: 의무 조항은 못 찾았다. 검증 요청의 "검증 시 참고사항"에 적는다.

### 확인하지 못한 것

- 원스토어 가입 때 휴대폰 본인인증 여부, 등록비가 정말 0원인지(가입 화면에서 확인)
- 원스토어 targetSdk 최소 기준, 아이콘·스크린샷 규격(문서가 이미지 위주)
- 원스토어의 사용자 생성 콘텐츠(신고·차단) 요구. MS Store용으로 만든 신고·관리·탈퇴가 있으니 막히지 않을 것으로 본다.
- 갤럭시 스토어의 2026년 최신 공지

## 지금 Android 상태 (2026-12-08)

- 코드: Dioxus 0.7.10. 같은 코드로 Android를 빌드할 수 있게 되어 있다(`app/README.md`). 패키지 ID `dev.duse.live.app`(2026-12-08 `com.webbroadcast.app`에서 바꿈. 서비스 주소 live.duse.dev를 뒤집은 것), 버전 0.1.6.
- **한 번도 Android에서 실행해 보지 않았다.** README의 "Android는 확인하지 않았다" 항목:
  - 아이콘이 dx 기본 아이콘이다(dx가 Android 빌드에 아이콘을 넣지 않음).
  - 카메라·마이크 권한(`Dioxus.toml`의 `[permissions]` → 매니페스트)과 방송하기
  - 업로드(`components/webview_file.rs`의 웹뷰 파일 선택)
  - 딥링크(`webbroadcast://`) 수신
  - 동영상(`/media`) hls.js 재생(운영 Caddy가 CORS 헤더를 붙임)
- 이 맥의 빌드 도구: Android SDK는 있지만(`~/Library/Android/sdk`, platforms 28~34) **NDK가 없고**, Rust Android 타깃(`aarch64-linux-android` 등)도 없다. JDK는 openjdk 25.

## 작업 목록

`issues/`에 순서대로 있다. 01~05는 에이전트가 할 수 있고, 06~07은 사람이 해야 하는 단계가 섞여 있다.

1. `01-android-build-env.md` 빌드 도구 설치
2. `02-first-android-run.md` 에뮬레이터에서 첫 실행
3. `03-android-icon.md` 앱 아이콘
4. `04-release-signing.md` 서명 키와 릴리스 빌드
5. `05-real-device-check.md` 실기기 확인
6. `06-onestore-listing.md` 원스토어 가입과 등록 자료
7. `07-onestore-submit.md` 검증 요청과 결과, 다운로드 페이지 링크

## 기록 규칙

- 기능마다 상세 기록(왜, 정한 것, 바꾼 것, 확인한 것과 못 한 것, 영상 메모)을 각 이슈 파일에 남긴다. 영상 시리즈 재료다.
- 사용자에게 보이는 이름은 **Duse Live**, 코드·패키지 이름은 Web Broadcast 그대로 둔다.
- 작업은 main에서 딴 기능 브랜치에서 한다.

## 참고

- 원스토어 개발자 문서: https://onestore-dev.gitbook.io/dev/
- 갤럭시 스토어 배포 조건: https://developer.samsung.com/galaxy-store/how-to-distribute.html , FAQ https://developer.samsung.com/galaxy-store/faq.html
- Google Play 새 개인 계정 테스트 요건: https://support.google.com/googleplay/android-developer/answer/14151465
- Google Play 등록비: https://support.google.com/googleplay/android-developer/answer/6112435
- MS Store 때 기록: `.scratch/store-submission/` (등록 자료는 17편, 약관·방침은 06편)
