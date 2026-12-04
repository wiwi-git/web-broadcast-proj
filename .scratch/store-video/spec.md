# 설명 영상 자료: Microsoft Store에 Duse Live 올리기

Status: in-progress (2026-12-04). 첫 렌더 완료, 사용자 캡처 4장과 "아직 비어 있는 사실"이 남았다. 영상 프로젝트는 `presentation/store/`

정한 것 (2026-12-04, 사용자):
1. 한 편으로 만든다(목표 8~10분, 결과 약 10분 10초). 3~6장면은 압축했다.
2. 보는 사람은 이전 편처럼 강사·동료 개발자.
3. 아직 비어 있는 사실은 교체 가능한 자리로 둔다(`presentation/store/README.md` "나중에 넣을 화면").
4. Partner Center 캡처는 2장(제한된 기능 사유, 제출 단계) + Windows 2장, 나머지는 도식.
5. AI의 틀린 안내는 반전 ①에서 한 줄로.

Web Broadcast 시리즈의 다음 편(⑧ 예정)이다. 서비스를 **Microsoft Store에 올리려고 한 일**을 설명 영상 한 편으로 만든다.
이 문서는 영상을 만드는 새 세션이 **이것만 읽고 시작할 수 있게** 2026-11-27~12-04의 작업을 모은 것이다. 자세한 내용은 각 항목에 단 원본 문서를 본다.

## 시리즈 규칙 (지켜야 할 것)

- 시리즈와 서비스 이름은 **Web Broadcast**다. 보이는 제품 이름은 **Duse Live**다. 다른 회사 스트리밍 서비스 이름("치○○" 등)을 대본, 화면, 문서, 커밋 어디에도 쓰지 않는다.
- 만드는 방식은 이전 편과 같다. Edge TTS `ko-KR-SunHiNeural` 나레이션과 하단 자막을 쓰고 배경음악은 넣지 않는다. 장면은 HyperFrames HTML로 만들고 macOS에서 Apple SD Gothic Neo로 렌더한다. 도구는 `presentation/tools/`(build_narration.py, build_composition.py, capture/)에 있다.
  - 참고 프로젝트: `presentation/k3s/`(⑦, 가장 최근), `presentation/oci-deploy/`(⑥, 실제 사이트·콘솔 캡처를 쓴 편). 스펙 형식은 `.scratch/oci-video/spec.md`를 본다.
- 확인하지 않은 것은 "된다"고 말하지 않는다. 결과가 아직 없는 장면은 교체 가능한 자리로 만든다.
- 영상 프로젝트는 `presentation/store/`(가칭)에 둔다. mp4, 음성, 캡처 원본은 git에 넣지 않는다.

## 한 줄 줄거리

> 개인 개발자가 무료로 "서명된 안전한 Windows 앱"을 내놓으려고 Microsoft Store를 골랐다. 그런데 Store는 "누구나 방송하고 글을 쓰는 앱(UGC)"에 신고, 운영, 약관, 탈퇴를 요구했다. 그것들을 일주일 동안 만들어 넣고, MSIX로 포장하고, 심사자를 위해 데모 계정과 데모 방송까지 준비해서 2026-12-03에 제출했다. 다음 날 Store에 올라갔다.

## 시간 순서 (사실 기록)

| 날짜 | 한 일 | 원본 |
|---|---|---|
| 11-27 | Store 정책 7.20을 읽고 할 일 목록(스펙)을 만들었다. 왜 MSIX인가: MSI/EXE는 유료 인증서 서명이 필요하고, MSIX를 Store에 내면 Microsoft가 서명한다 | `.scratch/store-submission/spec.md` |
| 11-27 | 콘텐츠 신고(01), 운영자 조치·숨김·정지(02), 회원 관리(03), 열린 화면에서 숨긴 댓글 지우기(04), 내린 콘텐츠 보기(05) | issues/01~05 |
| 11-27 | 이용약관·커뮤니티 가이드라인·개인정보처리방침, 가입 동의(06), 회원 탈퇴(07) | issues/06, 07 |
| 11-27 | 이메일 계정 묶음: 이메일 로그인(08), 메일 인증(09), 인증한 회원만 업로드·댓글(10), 비밀번호 변경(11)·재설정(12), 앱에서 테스트 결제 숨기기(13) | issues/08~13 |
| 11-30 | 오류·혼잡 안내와 다시 시도(14). 이름 **Duse Live** 예약, MSIX 패키징과 GitHub Actions 빌드(15). 운영자 메일 보내기(16) | issues/14~16 |
| 11-30 | Partner Center 개인 개발자 계정(무료) 만들기, 이름 예약 | spec.md D-10 |
| 12-01 | Store 등록 문구·심사 참고 사항(17), 첫 실행 사용자 콘텐츠 안내(18), 데모 계정 `demo@duse.dev` 가입·인증 | issues/17, 18 |
| 12-02 | Windows에서 업로드용 MSIX를 설치하려다 **서명이 없어 막힘**. `.zip`으로 바꿔 풀고 exe를 실행해 우회 | issues/19 |
| 12-03 | 그렇게 켜 보니 **웹의 채널 기능이 앱에 없었다** → 앱에 채널 반영. 머리글 정리, 앱 0.1.5 | issues/19, 20 |
| 12-03 | Store 로고를 만들려다 **앱 아이콘이 Vite 템플릿 로고**였던 것을 발견 → 새 로고, Store 이미지 7장 | issues/21 |
| 12-03 | 제출. runFullTrust 사용 이유 입력. 사전 처리 → 인증 | issues/17 (store-checklist 브랜치) |
| 12-03 | 심사 동안 **서버가 데모 영상을 직접 반복 방송**하게 함. 맥 앱에서 안 보이는 문제(B프레임) 해결, 송출 교체 중 30~40초 끊김 | issues/22 |
| 12-04 | Store에 게시됨 (`apps.microsoft.com/detail/9NP41B1XVGM7`). 데모 방송 종료 | issues/22 |

커밋: 3a06600(신고)부터 046b560(MSIX 0.1.5)까지 main에 있다. PR #11, #12, #14, #15. 미병합 브랜치는 `store-checklist`(17번 체크리스트, runFullTrust 사유)와 `store-logo`(로고, 21·22번 문서)다.

## 장면 후보 (제안. 새 세션에서 사용자와 정한다)

| # | 장면 | 내용 | 원본 / 화면 소스 |
|---|---|---|---|
| 0 | 인트로 | Store 상세 페이지의 Duse Live → "일주일 전에는 신고 버튼도 없었다" | Store 페이지 캡처 |
| 1 | 왜 Store인가 | 서명 비용 비교(MSI+인증서 vs MSIX+Store), 개인 개발자 무료 등록(2025-09). 서명이 무엇을 보증하는지 | spec.md 규정 문서, issues/15, 19 |
| 2 | Store가 요구한 것 | 정책 11.12 UGC(약관을 앱과 웹에, 앱 안 신고, 검토·삭제), 10.2.4(서버 의존 명시), 10.3(데모 계정, 서버 가동), 10.5(개인정보처리방침), 11.11.3(UGC 선택). 전과 후 비교표 | spec.md "지금 상태"와 "MS Store Policies 7.20" |
| 3 | 신고와 운영 | 신고 → 운영자 화면(신고 관리, 내린 콘텐츠, 회원 관리, 메일) → 숨김·정지. 웹과 앱 나란히 | issues/01~05, 16 |
| 4 | 약관·개인정보·탈퇴 | "우리가 실제로 저장하는 것" 조사표 → 문서, 가입 동의, 탈퇴로 지우는 순서 | issues/06, 07 |
| 5 | 이메일 계정 | 아이디 → 이메일, 인증 메일, 인증한 회원만 쓰기, 비밀번호 재설정 (짧게) | issues/08~12 |
| 6 | 앱을 심사에 맞게 | 후원 숨김(13), 오류와 다시 시도(14), 첫 실행 안내(18) | issues/13, 14, 18 |
| 7 | MSIX 포장 | 매니페스트 한 장(신원, 권한 webcam·microphone·runFullTrust, 아이콘), GitHub Actions Windows 러너, `assets`/`Assets` 대소문자 충돌 | issues/15 |
| 8 | 반전 ① 서명 | "서명은 공짜"인데 내 PC에서는 안 켜진다. 틀린 안내(개발자 모드), zip 우회, 시험 방법 비교표 | issues/19 |
| 9 | 반전 ② 실제로 켜 보니 | 채널 기능이 앱에 없었다 → 앱에 반영 | issues/19, `.scratch/channel/spec.md` "앱 반영" |
| 10 | 반전 ③ 로고 | 앱 아이콘이 Vite 기본 파비콘이었다 → 새 로고 하나로 모든 아이콘과 Store 이미지를 스크립트로 | issues/21 |
| 11 | 등록 정보와 제출 | 설명 첫 줄, IARC 답, 영어 심사 참고 사항, runFullTrust 사유, Store 로고 칸. 사전 처리 → 인증 → 게시 | issues/17 |
| 12 | 심사 중 데모 방송 | 사람 대신 서버가 방송(ffmpeg 재활용), "PENDING만 송출 허가" 설계가 내 트릭도 막음, B프레임 때문에 맥 앱에서 안 보임, 끊김 사고 | issues/22 |
| 13 | 결과와 교훈 | 게시됨. 교훈: 배포 방식을 정할 때 "올리기 전에 어떻게 시험하나"도 정한다 / 웹과 앱은 화면을 따로 만든다 / 템플릿 기본 파일을 점검한다 | issues/19, 21 |

시간은 이전 편들(6분 28초 ~ 10분 55초)에 맞춰 8~10분을 제안한다. 내용이 많아서 3~6장면은 압축하거나 2편으로 나누는 것도 선택지다.

## 영상에 쓸 핵심 사실 (숫자·조항)

- Microsoft Store Policies **7.20**(발효 2026-10-22). 쓴 조항: 10.1(지식재산), 10.2.4, 10.3.1, 10.3.2, 10.4.2, 10.5.1, 10.5.2, 10.8.2, 10.8.3, 11.1(PEGI 12 / ESRB E10+), 11.11.3, 11.12. 링크는 spec.md "규정 문서"에 있다.
- MS 조문에는 **차단 기능과 계정 삭제가 필수로 없다**(Google Play에는 있다). 그래도 탈퇴는 만들었다.
- 제출 패키지: `DuseLive-windows-x64.msix` 약 4MB, 매니페스트 버전 `0.1.5.0`, x64, MinVersion 10.0.17763.0. Identity `8458D277.DuseLive`.
- 권한: internetClient, webcam, microphone, runFullTrust(제한된 기능이라 사유를 적음).
- Store 로고: 9:16 포스터 720×1080·1440×2160, 1:1 박스 1080·2160, 타일 300·150·71. 모두 PNG.
- 데모 반복 방송: 60초 영상, Constrained Baseline, B프레임 없음, 1초 키프레임, Opus. 송출은 `-c copy`라 서버 CPU를 거의 쓰지 않는다. 원본(High, B프레임, 8.3초 키프레임)은 WHEP로 12초 동안 0프레임, 바꾼 뒤에는 10초 동안 270프레임 디코딩.
- 제출 12-03 → 게시 12-04. 정확한 단계별 시각은 Partner Center에서 사용자가 확인해 채운다.

## 화면 자료

있는 것:
- Store 로고 이미지 7장: `app/icons/store/` (store-logo 브랜치), 로고 원본 `app/icons/logo.svg`, 만드는 스크립트 `app/icons/make-icons.sh`, `make-store-art.sh`
- 옛 아이콘(Vite 로고)은 git 기록 `app/icons/icon.svg`(main)와 `web/public/favicon.svg`(main)에 있다. 전후 비교에 쓴다.
- 데모 영상: `presentation/oci-deploy/demo-media/` (`demo-vod-1/2.mp4`, `demo-live-src.mp4`, 다시 인코딩한 `demo-live-loop.mp4`, 가짜 카메라용 `cam.mjpeg`·`mic.wav`). git 밖이다.
- MSIX: `.scratch/store-submission/package/DuseLive-windows-x64.msix`(12-01 빌드), `app/dist/`(0.1.5). git 밖이다.
- 실제 사이트: `live.duse.dev`(약관 `/terms`, 개인정보 `/privacy`, 채널 `/@닉네임`, 운영자 화면). 촬영할 때 `live-on`이 필요하고, 끝나면 `live-off`.
- Store 페이지: `https://apps.microsoft.com/detail/9np41b1xvgm7?hl=ko-KR&gl=KR`
- 사이트 자동 촬영 도구: `presentation/tools/capture/`, `presentation/oci-deploy/tools/capture-site.mjs`

사용자에게 받아야 하는 것:
- Partner Center 화면 캡처: 제출 단계(사전 처리·인증·게시), 가격 및 사용 가능 여부(가시성), 속성, 연령 등급, Store 로고 칸, 제한된 기능 사유 칸, 인증 결과 메일이나 알림
- Windows 화면: 서명 오류 문구(issues/19에 빈칸으로 남아 있다), zip으로 실행한 앱, Store에서 설치한 앱(첫 실행 안내, 시작 메뉴 아이콘)
- 촬영 전에 해 둘 것: 데모 계정 채널에 동영상 2개가 있다(12-03 업로드). 라이브 장면이 필요하면 그때 방송을 켠다.

## 아직 비어 있는 사실 (새 세션에서 확인)

1. **Store에서 설치한 앱의 아이콘.** 제출한 0.1.5 패키지는 main `046b560`에서 빌드해서 **패키지 안 아이콘이 아직 옛 Vite 로고**다. 새 로고는 `store-logo` 브랜치에만 있다. Partner Center의 Store 로고 칸에 새 이미지를 올렸다면 **Store 목록은 새 로고, 설치된 앱(시작 메뉴·작업 표시줄)은 옛 로고**일 수 있다. 설치해서 확인하고, 그렇다면 store-logo를 병합한 뒤 0.1.6을 제출해야 한다. 영상에서는 "아직 남은 일" 장면이 된다.
2. 가시성 설정: 검색에서 숨김(직접 링크만)으로 했는지. 12-04에 웹 Store에서 "Duse Live"를 검색했을 때 첫 화면에는 나오지 않았다. 게시 직후라 확정할 수 없다. Partner Center 가격 및 사용 가능 여부 → 가시성에서 확인한다.
3. 인증에 걸린 시간과 반려가 있었는지. runFullTrust 사유가 그대로 통과했는지.
4. issues/19의 "Windows에서 시험한 방법과 결과", "Store에서 받아 설치한 진짜 앱으로 다시 확인" 칸.

## 대본에 넣을 만한 실수와 반전 (솔직하게 보여 주기)

- 서명은 Store가 해 주니 공짜 → 그 파일은 내 PC에서 못 켠다. "개발자 모드면 된다"는 AI 안내도 틀렸다(issues/19).
- 같은 이름의 CSS 클래스(`.notice`)가 다른 화면을 바꿀 뻔했다(issues/18).
- 템플릿 파비콘이 Store 직전까지 앱 아이콘이었다. SVG 주석 안의 `--`가 XML 오류가 되어 아이콘이 오류 화면으로 찍혔다(issues/21).
- 심사 중 데모 방송: 처음에 심사용 데모 계정 이름으로 방송을 만들었다가 바꿨고, 송출을 바꾸다가 한 계정당 진행 중인 방송은 하나라는 DB 제약 때문에 라이브가 30~40초 끊겼다(issues/22).

## 개인정보 규칙 (이전 편과 같고, 이 편에서 더할 것)

- 화면, 자막, 코드 카드에 나오면 안 되는 것: 실명(Partner Center의 PublisherDisplayName 포함), 개인 이메일, 데모 계정 비밀번호, 서버 IP, SSH 키, `.env` 값, Resend API 키, Stream Key, Mac 사용자 이름이 든 경로, GitHub 사용자 이름.
- Partner Center 캡처에서는 계정 이름, 이메일, 게시자 ID(`CN=…`), 판매자 ID를 덮는다.
- 보여도 되는 것: `duse.dev`, `live.duse.dev`, 제품 이름 Duse Live, Store 제품 ID(`9NP41B1XVGM7`, 공개 페이지에 있다), `contact@duse.dev`, 데모 계정 닉네임.

## 정할 것 (새 세션 첫 질문)

1. 한 편(8~10분)인가, 두 편(기능 편 / 포장·제출 편)인가
2. 보는 사람: 이전 편처럼 강사·동료 개발자인가
3. 1번 "아직 비어 있는 사실"을 먼저 확인할지(설치해 보기), 교체 가능한 자리로 둘지
4. Partner Center 캡처를 몇 장 쓸지, 나머지는 도식으로 그릴지
5. AI와 함께 작업한 장면(틀린 안내 등)을 얼마나 드러낼지

## 이어서 할 일 (2026-12-04, 첫 렌더 뒤)

사용자가 영상을 다 보고 "더 고칠 것은 없다"고 했다. 아래를 준비해 오면 이어서 마무리한다.

### 사용자가 할 일

1. 캡처 4장. 실명, 이메일, 게시자 ID(`CN=…`), 판매자 ID를 가린 뒤 `presentation/store/video/assets/screens/`에 넣는다.
   - `win-sign-error.png`: Windows에서 서명 없는 MSIX를 설치할 때 뜨는 오류. 오류 문구도 알려 준다(issues/19의 빈칸).
   - `win-installed.png`: Store에서 설치한 Duse Live의 시작 메뉴 아이콘. 옛 Vite 로고인지 새 로고인지 알려 준다.
   - `pc-restricted.png`: Partner Center의 제한된 기능(runFullTrust) 사유 칸
   - `pc-submission.png`: Partner Center의 제출 단계(사전 처리 · 인증 · 게시)
2. Partner Center에서 확인할 사실: 단계별 시각, 반려가 있었는지
3. ~~방송하기 인증 불일치~~ → 서버에서 막기로 정해 #18로 배포했다(2026-12-04)
4. ~~커밋 여부~~ → 커밋해 main에 머지했다

### 그다음 Claude가 할 일

1. 나레이션을 다시 만든다. "Vite"는 "비트"로 읽는다(대본과 표기 표는 고쳐 두었고, 지금 음성과 mp4는 "바이트"다).
2. 장면 5의 "동영상 올리기와 댓글"을 "방송, 동영상 올리기, 댓글"로 고친다(#18).
3. 장면 11 타임라인의 "시각 확인 중"을 실제 시각으로, 장면 13 "설치해서 확인하는 중입니다"를 확인 결과로 고친다.
4. 설치한 앱 아이콘이 옛 로고라면 store-logo가 들어간 main으로 0.1.6을 빌드해 다시 제출해야 한다(영상 밖의 별도 작업).
5. 장면을 다시 생성하고 렌더한 뒤 커밋한다.
