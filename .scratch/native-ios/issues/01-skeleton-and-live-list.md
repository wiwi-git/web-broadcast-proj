# 01 프로젝트 뼈대, 탭, 라이브 목록

Status: ready-for-agent

## 할 일

- xcode-proj/app을 시작점으로 App·Domain·Data·Presentation 폴더를 만든다 (spec.md의 구조).
- 최소 iOS 17.0, 표시 이름 Duse Live, 아이폰 전용, scene 수명주기(SwiftUI App).
- 하단 탭: 라이브, 동영상, 방송하기, 로그인(내 정보). 01에서는 라이브만 내용이 있고 나머지는 자리만 둔다.
- 라이브 목록: GET /api/broadcasts의 live, recentlyEnded를 보여 준다. 당겨서 새로고침, 오류 화면, 빈 목록 안내.
- 화면 폭에 맞춰 카드 열 수를 바꾼다(접힌 듀오 1열, 펼친 듀오 여러 열).

## 끝난 기준

- iOS 27.3 SDK로 빌드되고, iPhone Duo 시뮬레이터에서 세 자세 모두 켜져 목록을 보여 준다.
- Controller 단위 테스트가 가짜 Repository로 성공·실패·빈 목록을 확인한다.

## Comments

### 2026-12-19 첫 구현

- Model·Controller는 로컬 Swift 패키지 `xcode-proj/app/DuseLiveKit`의 모듈 셋(Domain, Data, Controllers)으로 나눴다.
  Controllers와 Data는 Domain만 import할 수 있어서 의존 방향이 컴파일로 지켜진다. View와 조립(AppDependencies)은 앱 타깃에 있다.
- 테스트: `cd xcode-proj/app/DuseLiveKit && swift test` → 5개 통과 (DTO 읽기·상대 주소 붙이기·ProblemDetail 문구, Controller의 성공·실패·새로고침 실패).
- 앱 설정: 최소 iOS 17.0, 아이폰 전용, 표시 이름 Duse Live, 기본 언어 ko(날짜가 "2026. 12. 14. 오전 9:39"로 나온다. en이면 영어로 나왔다).
  iOS 18의 `Tab`은 쓰지 않고 `tabItem`을 썼다.
- Xcode 27.3(iOS 27.3 SDK)으로 경고 없이 빌드됐다. iPhone Duo 시뮬레이터에서 운영 서버(live.duse.dev) 목록을 불러왔다.
  접힘(905×1316): 1열. 이 화면은 오른쪽에 상태 표시와 세로 탭 바가 있고, SwiftUI가 그 안전 영역을 비워 준다(웹뷰 앱은 그 아래에도 그렸다).
  반쯤 열림·펼침(1314×924): 3열.
- 남은 것: 카드를 누르면 열리는 라이브 시청(05), 방송이 없을 때의 "방송하기" 버튼(06과 함께).
