# 08 후원

Status: wontfix
Blocked by: 03, 05

- ADR-0005: 결제는 기본 브라우저에서 checkout token으로 한다. 결제 뒤 webbroadcast://live/{방송 id}로 앱에 돌아온다.
- 보낸·받은 후원 내역.

## Comments

### 2026-12-19 결정: iOS에서는 후원을 만들지 않는다

- 지금 App Store판(Dioxus 앱)이 iOS에서 후원을 모두 숨긴다: `app/src/config.rs`의 `SHOW_DONATIONS = false`,
  `SHOW_DONATION_ALERTS`도 iOS는 false. 후원하기 버튼, 후원 내역, 방송 화면의 후원 알림 모두 없다.
- 까닭: App Store 3.1.1은 크리에이터 후원(팁)을 인앱결제로만 받게 한다. 앱에서 후원할 수 없는데 알림만 보이면 심사자가 결제 경로를 묻는다.
  0.1.6은 이 상태로 통과했다.
- 네이티브 앱도 같게 한다. 후원은 웹에서만 한다. 그래서 05의 시청 화면·06의 방송하기 화면에도 후원 알림을 붙이지 않았다.
- 다시 열려면(인앱결제 도입 등) 새 이슈로. ADR-0005의 브라우저 결제(checkout token, webbroadcast://live/{id})는 다른 플랫폼용으로 남는다.
