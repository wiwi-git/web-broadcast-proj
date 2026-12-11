# App Store에 Duse Live 올리기 설명 영상 (⑩)

Web Broadcast ⑩ 단계를 설명하는 약 10분 영상입니다. 스펙은 [.scratch/app-store-video/spec.md](../../.scratch/app-store-video/spec.md), 대본은 [script.md](script.md), 사실 확인은 [FACT-CHECK.md](FACT-CHECK.md)입니다.

## 만드는 법

`presentation/`에서 실행합니다. ⑧ `store/` 편과 같은 방식입니다.

```bash
uv run --with edge-tts python app-store/tools/build_narration.py   # 나레이션 wav + timeline.json
python3 app-store/tools/build_composition.py                       # video/index.html + compositions/
cd app-store/video && npx --yes hyperframes@0.9.28 check
npx --yes hyperframes@0.9.28 render -q standard -w 4 -o ../app-store-presentation.mp4
```

- 장면은 `tools/scenes.py`, 부품(액자·카드·표·화살표)은 `tools/build_composition.py`, 스타일은 `tools/appstore.css`.
- 화면 요소는 나레이션 문장 시작 시각에 맞춰 나옵니다. 대본 문장을 고치면 `scenes.py`의 `S[i]` 번호도 맞춥니다.
- 글꼴(`video/assets/fonts/`)은 `store/video/assets/fonts/`에서, 로고는 `app/icons/`에서 복사합니다. mp4와 음성·캡처·글꼴은 git에 넣지 않습니다.

## 화면 캡처

파일은 `presentation/app-store/video/assets/screens/`에 있고 git에는 넣지 않습니다.

| 파일 | 장면 | 화면 | 만드는 법 |
| --- | --- | --- | --- |
| `appstore-page.png` | 0 | 한국 App Store의 Duse Live 페이지. 개발자 이름은 ■■■ | `node presentation/app-store/tools/capture-store.mjs` |
| `tabbar-before.png` | 10 | 고치기 전 빌드(`ceab180`)의 동영상 상세. 탭 바가 떠 있다 | 아래 "시뮬레이터" |
| `tabbar-after.png` | 10 | 고친 빌드의 같은 화면. 탭 바가 맨 아래 | 아래 "시뮬레이터" |
| `share-sheet.png` | 5 | 동영상 상세에서 공유를 누른 iOS 공유 시트 | 아래 "시뮬레이터" |
| `channel-follow-block.png` | 5 | 채널 화면의 팔로우·차단 버튼 | 아래 "시뮬레이터" |
| `block-confirm.png` | 3 | 동영상 상세에서 차단을 눌렀을 때의 확인 문구(취소함, 실제로 차단하지 않음) | 심사 계정으로 로그인한 시뮬레이터 |
| `account-menu.png` | 5 | 탭 바의 내 정보를 눌렀을 때 열리는 메뉴 | 심사 계정으로 로그인한 시뮬레이터 |
| `account-settings.png` | 5 | 내 계정의 차단한 회원·알림 설정·회원 탈퇴 | 심사 계정으로 로그인한 시뮬레이터 |

앞서 App Store에 올린 스크린샷 4장(`.scratch/ios-store/shots/`)(`shot-*.png`로 복사)도 장면 6에 씁니다.

### 시뮬레이터

- 기기: iPhone 17 Pro Max (iOS 26.3), 1320×2868. 상태 표시줄은 `xcrun simctl status_bar <기기> override --time 9:41 --batteryState charged --batteryLevel 100`.
- 앱 빌드: [issues/33](../../.scratch/store-submission/issues/33-testflight-first-build.md)의 시뮬레이터 빌드 명령. 빌드 뒤 Info.plist를 고치고 다시 서명합니다(UILaunchScreen, CFBundleDisplayName).
- 고치기 전 화면은 `git worktree add --detach <임시 폴더> ceab180`에서 같은 명령으로 빌드합니다.
- 저장: `xcrun simctl io <기기> screenshot <파일>`.

### 아직 없는 화면

- 차단한 뒤 댓글이 사라지는 모습: 댓글이 있는 영상과 실제 차단이 필요해서 찍지 않았습니다. 장면 3은 확인 문구와 도식으로 그립니다.
- 사용자에게 받을 것: App Store Connect 화면(빌드, 개인정보 라벨, 심사 메모, 배포 준비 완료), TestFlight 설치 화면, 실기기 푸시 알림. 실명, 이메일, 팀 ID, 전화번호는 가립니다.
