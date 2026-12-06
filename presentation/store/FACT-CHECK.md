# 사실 확인 (2026-12-04, 2026-12-06 갱신)

대본의 문장마다 근거를 적는다. 원본은 `.scratch/store-submission/`(spec.md, issues/NN-*.md)와 코드다.

## 확인한 것

| 장면 | 대본 내용 | 근거 |
| --- | --- | --- |
| 0 | Store에 Duse Live 페이지가 있다 | 2026-12-04 `apps.microsoft.com/detail/9np41b1xvgm7` 캡처 (로그인 없이 열림, IARC 12+ · 사용자 상호 작용, 범주 소셜) |
| 1 | MSI는 인증서를 사서 서명, MSIX는 Microsoft가 서명, 개인 개발자 무료 등록 2025-09 | store-submission/spec.md "규정 문서", 정책 10.2.9 |
| 2 | 정책 7.20, 11.12 / 10.5 / 10.3 / 10.2.4 내용, 차단·계정 삭제는 MS 조문에 필수 아님 | spec.md "MS Store Policies 7.20에서 확인한 것" |
| 2 | 그때 신고·운영·약관·방침·탈퇴가 없었다 | spec.md "지금 상태 (2026-11-27 확인)" |
| 2 | 차단은 미뤘다 | spec.md A-2에 완료 표시 없음 |
| 3 | 신고 사유 목록, 한 사람 한 번, 내 콘텐츠는 버튼 없음 | issues/01 "정한 규칙" |
| 3 | 내리기 = 숨김, 작성자 포함 404, 방송은 끝냄, 정지는 세션 끊기 | issues/02 "정한 규칙" |
| 3 | 회원 관리, 내린 콘텐츠, 운영자 메일 | issues/03, 05, 16 |
| 4 | 조사 표, `record` 없음, 도쿄 리전 → 국외 이전, 쿠키 두 개 | issues/06 "문서 내용을 어떻게 정했나" |
| 4 | 만 14세 · 동의 시각과 문서 버전 저장 | issues/06 한 줄 요약 |
| 4 | 탈퇴 범위, 남기는 것(남이 내 콘텐츠를 신고한 기록) | issues/07 "지우는 것" |
| 5 | 방송, 동영상 올리기, 댓글은 인증 회원만 | issues/10, 23. 서버 코드 `requireVerified`가 `BroadcastService.start`, `VideoService.upload`, `CommentService.writeOnVideo/writeOnBroadcast`에 있다 |
| 6 | 후원 숨김 `SHOW_DONATIONS`, 오류 문구, 20초 | issues/13, 14 |
| 6 | 첫 실행 안내, `.notice` 이름 겹침 | issues/18 |
| 7 | 매니페스트 내용 | `app/msix/AppxManifest.xml` (게시자 값은 `CN=…`로 가림) |
| 7 | 첫 빌드 실패(assets/Assets), Images로 고침, 약 4MB | issues/15 "아직 확인하지 못한 것" |
| 8 | 서명 없는 MSIX는 설치 안 됨(캡처 `win-sign-error.png`, 0x800B010A), 개발자 모드 안내가 틀림, zip 우회, 방법 다섯 가지 | issues/19 |
| 9 | 앱에 채널이 없었다, 0.1.5 | issues/19, 20, `.scratch/channel/spec.md` "앱 반영" |
| 10 | Vite 템플릿 로고, 10.1 지식재산, 새 로고, Store 이미지 7장, SVG 주석 `--` | issues/21 |
| 11 | 설명 첫 줄, IARC 답, 영어 심사 참고 사항, runFullTrust 사유 | issues/17 |
| 11 | 패키지를 올리면 runFullTrust 경고가 나온다, 사유 칸 | 캡처 `pc-submission.png`, `pc-restricted.png` |
| 11 | 12-03 제출 → 12-04 게시 | .scratch/store-video/spec.md 시간 순서 |
| 12 | ffmpeg `-stream_loop -1 -c copy`, PENDING만 허가(401), DB에 직접 넣음 | issues/22 "어떻게" |
| 12 | High·B프레임·8.3초 키프레임 → WHEP 12초 0프레임 / Baseline·1초 → 10초 270프레임 | issues/22 "맥 앱에서 안 보임" |
| 12 | `broadcast_one_active_per_owner`, `;`로 이어진 명령, 30~40초 끊김 | issues/22 "실수" |
| 13 | 12-04 게시, 데모 방송 끔 | issues/22 "끝" |
| 13 | 0.1.5는 새 로고 전에 빌드 | 0.1.5 빌드는 main `046b560`, 새 로고는 `392b4a1`(#16)에서 들어왔다 |
| 13 | 설치한 앱 아이콘은 옛 Vite 로고, 0.1.6 심사 중 | 캡처 `win-installed.png`, 사용자 확인(2026-12-06), 커밋 `4c4b20a` |

## 확인하지 못한 것 (영상에서 말하지 않는다)

- 사전 처리·인증의 단계별 시각, 반려가 있었는지. 타임라인에는 날짜 없는 칸만 둔다.
- 검색 가시성 설정.

## 영상 밖에서 찾은 것

- Store 설명(issues/17)에는 "방송하기, 동영상 올리기, 채팅과 댓글은 이메일 인증을 마친 회원만"이라고 적혀 있었는데, 서버는 방송하기를 막지 않았다. 2026-12-04 #18에서 방송도 인증 회원만 하도록 고쳐 배포했다(issues/23). 두 번째 렌더(2026-12-06)에서 장면 5를 "방송, 동영상 올리기, 댓글"로 고쳤다.

## 개인정보

- Store 페이지 캡처의 게시자 이름은 `capture.mjs`가 `■■■`로 바꾼 뒤 찍었다(눈으로 확인).
- Windows 캡처의 사용자 폴더 이름은 가렸다(`win-sign-error.png`는 `■■■`, `win-installed.png`는 검색 결과 부분만 확대).
- 매니페스트 발췌의 Publisher는 `CN=…`로 적었다. 데모 계정 비밀번호는 `********`.
- 화면에 나오는 것: `duse.dev`, `live.duse.dev`, Duse Live, `9NP41B1XVGM7`, `8458D277.DuseLive`, `demo@duse.dev`(심사 참고 사항에 공개로 적는 데모 계정).
