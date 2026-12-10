# 39. iOS: 내용이 짧은 화면에서 하단 탭 바가 떠오르는 버그

상태: 고침 (브랜치 `ios-tab-bar-short-page`), 빌드 4에 넣어야 함

## 증상

- 홈 표시줄이 있는 아이폰(노치·다이내믹 아일랜드 기종)에서 라이브 탭처럼 내용이 짧은 화면을 열면, 하단 탭 바가 위로 올라가고 그 아래가 비어 보였다.
- 내용이 긴 동영상 탭은 멀쩡했다.
- 사용자 폰(홈 버튼이 있는 예전 아이폰)에서는 생기지 않았다. 시뮬레이터 iPhone 17 Pro Max(iOS 26.3)에서 스크린샷을 찍다가 발견했다.
- 심사자는 보통 최신 아이폰으로 보니, 그대로 내면 깨진 화면으로 보일 수 있었다.

## 원인

화면 안에 숫자를 띄워 재 봤다 (440×956pt 기기).

| 값 | 고치기 전 | 고친 뒤 |
| --- | --- | --- |
| `innerHeight` (웹 화면 높이) | 860 | 956 |
| 탭 바 위쪽 위치 | 770 | 866 |
| `env(safe-area-inset-*)` | 아래 34, 위 62 | 같음 |

- 860 = 956 − 62 − 34. 웹 화면 높이가 위아래 안전 영역만큼 줄어 있었다.
- WKWebView의 스크롤 영역은 기본값(`contentInsetAdjustmentBehavior = automatic`)이면 iOS가 안전 영역만큼 여백을 덧붙인다.
- 그런데 앱 화면은 이미 `viewport-fit=cover`와 CSS `env(safe-area-inset-*)`로 안전 영역을 직접 비운다. 여백이 두 번 들어간 셈이다.
- 내용이 길면 스크롤하면서 가려지지 않지만, 짧으면 줄어든 높이 그대로 그려져서 `position: fixed; bottom: 0`인 탭 바가 떠 보였다.
- 홈 버튼 아이폰은 안전 영역이 0이라 차이가 없다.

## 시도한 것

1. Info.plist의 실행 화면 설정(`UILaunchStoryboardName`이 없는 스토리보드를 가리킴)을 `UILaunchScreen`으로 바꿨다. 변화 없음. 원인이 아니었다.
2. 번들 CSS에 `html{height:100%} body{min-height:100%}`를 넣었다. 변화 없음.
3. 앱을 켤 때(`use_hook`) `keyWindow`에서 WKWebView를 찾아 여백 자동 조정을 끄려 했다. 변화 없음. 그때는 창이 아직 없었다.
4. 첫 화면을 그린 뒤(`use_effect`)에 모든 창에서 WKWebView를 찾게 바꿨다. 설정은 들어갔지만(값 2 = Never) 높이는 860 그대로였다. 이미 계산한 크기를 다시 계산하지 않았다.
5. 설정 뒤에 WKWebView 크기를 1pt 줄였다가 되돌려서 다시 계산하게 했다. 높이 956, 해결.

## 고친 코드

- `app/src/ios.rs`: `use_full_screen_web_view()`
  - 첫 화면을 그린 뒤 `UIApplication.windows`에서 WKWebView를 찾는다.
  - `scrollView.contentInsetAdjustmentBehavior = .never`로 둔다.
  - 크기를 1pt 줄였다가 되돌려 화면 크기를 다시 계산하게 한다.
- `app/src/main.rs`: `App`에서 iOS일 때 부른다.

## 확인

- 시뮬레이터 iPhone 17 Pro Max (iOS 26.3), 운영 서버로 빌드:
  - 라이브 탭: 탭 바가 맨 아래, 홈 표시줄 위에 붙는다.
  - 동영상 탭: 맨 아래까지 스크롤하면 마지막 영상이 탭 바에 가리지 않는다. 상단바도 그대로다.
- 아직 안 한 것: 실제 기기(홈 버튼 폰, 최신 폰)에서 빌드 4 확인, 방송하기·방송 보기 화면.
