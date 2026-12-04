# Microsoft Store에 Duse Live 올리기 설명 영상

`store-presentation.mp4`는 Web Broadcast ⑧ 단계를 설명하는 약 10분 영상입니다. 다루는 내용은 다음과 같습니다.

- 왜 Microsoft Store인가: MSI + 유료 인증서 대신 MSIX를 내면 Microsoft가 서명한다
- Store 정책 7.20이 사용자 생성 콘텐츠(UGC) 앱에 요구한 것과 그때 없던 것
- 만든 것 (압축): 신고와 운영자 조치, 약관·개인정보처리방침·탈퇴, 이메일 계정, 앱을 심사에 맞게
- MSIX 포장: 매니페스트, GitHub Actions, `assets`/`Assets` 충돌
- 반전 세 가지: 서명 없는 MSIX는 내 PC에 설치되지 않는다 / 앱에 채널이 없었다 / 앱 아이콘이 Vite 템플릿 로고였다
- 등록 정보와 제출, 심사 중 서버가 직접 하는 데모 방송(B프레임 문제, 끊김 사고)
- 결과와 남은 일, 교훈

대본은 [script.md](script.md), 사실 확인은 [FACT-CHECK.md](FACT-CHECK.md)에 있습니다. 영상 스펙은 [.scratch/store-video/spec.md](../../.scratch/store-video/spec.md)입니다.

## 다시 만들기

`presentation/` 폴더에서 실행합니다. 글꼴(`video/assets/fonts/`)은 `k3s/video/assets/fonts/`에서 복사합니다. 한글은 macOS의 Apple SD Gothic Neo로 그리므로 macOS에서 렌더합니다.

1. 화면을 찍습니다. Store 상세 페이지와 live.duse.dev의 약관·개인정보처리방침입니다.
   ```bash
   PUPPETEER_CORE=<puppeteer-core 경로> node store/tools/capture.mjs
   ```
   Store 페이지에는 게시자 표시 이름(실명)이 나옵니다. 스크립트가 매니페스트에서 그 이름을 읽어 Shadow DOM 안까지 `■■■`로 바꾼 뒤 찍고, 남아 있으면 멈춥니다.
2. 로고를 복사합니다 (`video/assets/logos/`, git에 없음).
   ```bash
   L=store/video/assets/logos; mkdir -p $L
   git show 392b4a1^:app/icons/icon.svg > $L/old-icon.svg
   cp ../app/icons/logo.svg ../app/icons/icon-1024.png $L/
   cp ../app/icons/store/{poster-720x1080,box-1080x1080,tile-300,tile-150,tile-71}.png $L/
   ```
3. 나레이션과 자막 타이밍을 만듭니다.
   ```bash
   uv run --with edge-tts python store/tools/build_narration.py
   ```
4. 장면을 만들고 렌더합니다.
   ```bash
   python3 store/tools/build_composition.py
   cd store/video && npx --yes hyperframes@0.9.28 check && npx --yes hyperframes@0.9.28 render -q standard -w 4 -o ../store-presentation.mp4
   ```

## 나중에 넣을 화면 (교체 가능한 자리)

아래 파일을 `video/assets/screens/`에 넣고 4단계만 다시 하면 점선 자리가 실제 화면으로 바뀝니다. 넣기 전에 실명, 이메일, 게시자 ID(`CN=…`), 판매자 ID를 가립니다.

| 파일 | 장면 | 화면 |
| --- | --- | --- |
| `win-sign-error.png` | 8 | Windows에서 서명 없는 MSIX를 설치하려 할 때의 오류 |
| `pc-restricted.png` | 11 | Partner Center 제한된 기능(runFullTrust) 사유 칸 |
| `pc-submission.png` | 11 | Partner Center 제출 단계 (사전 처리 · 인증 · 게시) |
| `win-installed.png` | 13 | Store에서 설치한 앱의 시작 메뉴 아이콘 |

자리와 함께 바꿔야 할 대본 문장도 있습니다.

- 장면 11 타임라인의 "시각 확인 중": 단계별 시각을 확인하면 `build_composition.py`의 `s11()` `steps`에 넣습니다.
- 장면 13 "설치해서 확인하는 중입니다": 설치한 앱 아이콘을 확인하면 결과(옛 로고였다 / 새 로고였다)로 고칩니다.

## 장면

| # | 장면 | 화면 |
| --- | --- | --- |
| 0 | 타이틀 | Store 상세 페이지 캡처 |
| 1 | 왜 Store인가 | MSI + 인증서 vs MSIX + Store |
| 2 | Store가 요구한 것 | 정책 조항 표 (11.12, 10.5, 10.3, 10.2.4) |
| 3 | 신고와 운영 | 신고 창 → 운영자 화면 → 내리기 · 문제없음 · 정지 |
| 4 | 약관 · 개인정보 · 탈퇴 | 조사 표, 실제 약관·방침 페이지, 탈퇴 창 |
| 5 | 이메일 계정 | 네 단계 흐름 |
| 6 | 앱을 심사에 맞게 | 후원 숨김, 오류와 다시 시도, 첫 실행 안내 |
| 7 | MSIX 포장 | 매니페스트 발췌, Actions, 대소문자 충돌 |
| 8 | 반전 ① 서명 | 올리는 MSIX vs 설치하는 MSIX, 틀린 안내, 시험 방법 다섯 가지 |
| 9 | 반전 ② 채널 | 웹에 있고 앱에 없던 채널 |
| 10 | 반전 ③ 로고 | Vite 로고 → 새 로고, 로고 하나에서 모든 아이콘 |
| 11 | 등록 정보와 제출 | Store 설명, IARC, 심사 참고 사항, runFullTrust 사유, 제출 단계 |
| 12 | 심사 중 데모 방송 | ffmpeg 반복 송출, PENDING 규칙, 인코딩 비교, 끊김 사고 |
| 13 | 결과와 교훈 | 게시, 남은 일(아이콘), 교훈 세 가지 |
