# 계정마다 하나인 라이브 주소 (2026-12-20)

## 요청
- 개인마다 라이브 주소를 하나로 고정하고, 종료된 방송 목록에는 계정마다 하나만 띄운다.
- 정한 것: 주소는 `/live/@닉네임`. 방송하지 않을 때는 오프라인 안내(마지막 방송 시각, 채널 링크)를 보여 주고, 방송을 켜면 같은 화면에서 바로 재생한다. 예전 `/live/{id}` 주소는 지킬 필요가 없다.

## 서버
- `GET /api/channels/{nickname}/live` → `{ owner, broadcast, lastEndedAt, blocked }`
  - broadcast: 준비 중이거나 방송 중인 방송. 없으면 null(오프라인)
  - 차단한 회원이면 broadcast 없이 blocked: true
- `GET /api/broadcasts`의 recentlyEnded: 계정마다 가장 최근 것 하나만, 지금 방송 중인 계정은 뺀다(최근 200개에서 추려 20개)
- 댓글·후원·하트비트·Owner 조작은 그대로 방송 id로 한다
- 테스트: `LiveByChannelTest` 2개

## 웹
- 라우트 `/live/:key`: `@닉네임`이면 계정 주소, 아니면 방송 id로 보고 그 계정 주소로 옮긴다(후원 기록·운영자 화면·결제 뒤 돌아오기 링크가 id로 연다)
- `useChannelLive`가 3초마다 다시 읽는다. 오프라인이어도 계속 읽는다
- 카드·후원 화면의 "방송으로" 링크는 `livePath(닉네임)`
- 앱 딥링크(`webbroadcast://live/{id}`)는 그대로 둔다: 스토어에 있는 앱은 id만 안다

## iOS (native-ios)
- `LiveTarget`(.channel / .broadcast), `ChannelLive`, `BroadcastRepository.fetchChannelLive`
- `LiveWatchController(target:)`: 방송 id로 열면 처음 한 번 그 계정을 찾고 그다음부터는 계정 주소를 읽는다. 오프라인이어도 계속 읽고, 새 방송이면 하트비트를 바로 보낸다
- 시청 화면: 오프라인 안내, 차단 안내, 댓글은 방송이 바뀌면 `.id(broadcast.id)`로 새로 만든다
- 공유 링크는 `/live/@닉네임`, 딥링크는 `webbroadcast://live/@닉네임`과 방송 id 둘 다 받는다

## 달라진 점
- 끝난 방송을 시청 화면에서 지우는 버튼은 더 이상 안 보인다(끝나면 오프라인 안내가 된다)
