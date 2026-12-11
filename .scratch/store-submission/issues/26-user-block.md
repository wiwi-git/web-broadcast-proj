# 26. 사용자 차단 (App Store 가이드라인 1.2)

Status: resolved (2026-12-09, 브랜치 `user-block`, 아직 커밋 전, 운영 배포 전)

iOS App Store 준비(`.scratch/ios-store/app-store-requirements.md`)의 U3 항목이다. 나중에 영상으로 만들 때 이 문서를 대본 재료로 쓴다.

## 한 줄 요약

로그인한 사람이 다른 회원을 **차단**할 수 있게 했다. 차단하면 그 회원의 방송·동영상·댓글이 내 화면에서 바로 사라지고, 그 회원은 내 방송·동영상에 댓글을 쓸 수 없다. 서버, 웹, 앱(Windows·macOS·iOS·Android 공통 코드)에 모두 들어갔다.

## 왜 만들었나

- App Store 심사 가이드라인 **1.2 사용자 생성 콘텐츠**는 네 가지를 요구한다: ① 불쾌한 콘텐츠를 거르는 방법 ② 신고와 빠른 처리 ③ **악성 사용자를 차단하는 기능** ④ 공개된 연락처.
- 신고(01)·운영자 처리(02)·연락처는 MS Store 때 만들었다. **차단만 없었다.** 라이브·채팅 앱이 1.2로 가장 많이 반려되는 부분이다.
- Apple 반려 안내문에는 "차단하면 그 사람의 콘텐츠가 피드에서 바로 사라지고, 개발자에게도 알려야 한다"는 문구가 자주 나온다. 그래서 바로 사라지기와 운영자 기록을 함께 넣었다.

## 정한 규칙 (사용자와 결정, 2026-12-09)

| 항목 | 결정 | 이유 |
|---|---|---|
| 차단 범위 | **숨김 + 댓글 금지** | A가 B를 차단하면 A에게 B의 방송·동영상·댓글이 안 보이고, B는 A의 방송·동영상에 댓글을 못 쓴다. 방송자가 채팅의 악플러를 막을 수 있어야 해서 |
| 방향 | 한 방향 | B 쪽에서는 A의 콘텐츠가 그대로 보이고, A는 B의 콘텐츠에 댓글을 쓸 수 있다 |
| 다른 사람 | 그대로 | 다른 시청자와 로그인하지 않은 사람에게는 B의 콘텐츠가 보인다(그건 신고·운영자 숨김이 할 일) |
| 운영자 통보 | **관리자 화면에 차단당한 횟수** | 사용자가 따로 할 일 없이 운영자가 "여러 사람이 차단한 회원"을 볼 수 있다 |
| 자기 차단 | 안 됨 | 400 "나를 차단할 수는 없습니다." |
| 다시 차단 / 없는 차단 풀기 | 둘 다 성공(204) | 버튼을 두 번 눌러도 오류가 나지 않게 |
| 탈퇴 | 양쪽 차단 모두 지움 | 탈퇴는 그 회원의 기록을 모두 지운다 |
| 이미 연 화면 | 목록에서는 빠지고, 주소로 직접 연 방송·동영상 상세는 열린다 | 차단 버튼을 누른 화면에서는 목록으로 돌아간다. 상세의 댓글은 거른다 |

## 서버

- 마이그레이션 `V15__create_user_block.sql`: `user_block(id, blocker_id, blocked_id, created_at)`. 같은 쌍은 하나(`user_block_once`), 자기 자신은 DB도 막는다(`user_block_not_self`). 회원이 지워지면 함께 지운다(`on delete cascade`). 차단당한 횟수용 인덱스.
- 새 패키지 `block`: `UserBlock` 엔티티, `UserBlockRepository`, `BlockService`(block·unblock·listOf·blockedBy·isBlocked·blockedCounts·forget), `InvalidBlockException`(400), `BlockedByOwnerException`(403 "이 채널에는 댓글을 쓸 수 없습니다.").
- API (`BlockController`, 로그인 필요 — GET도 `SecurityConfig`에서 막았다)
  - `GET /api/blocks` → `[{ user: {id, nickname, channelName}, blockedAt }]` 최근 순
  - `PUT /api/blocks/{userId}` → 204 (없는 회원 404)
  - `DELETE /api/blocks/{userId}` → 204
- 목록에서 빼기: 누구나 부를 수 있는 GET이라 로그인하지 않았으면 `viewerId`가 null이다. 쿼리에 `not exists (select 1 from UserBlock b where b.blockerId = :viewerId and b.blocked.id = …)`를 붙였다. viewerId가 null이면 `= null`이 늘 거짓이라 아무것도 빠지지 않아서, 로그인 여부와 상관없이 쿼리 하나로 된다.
  - 댓글: 동영상 댓글(커서 페이지·전체 개수), 방송 채팅 — `CommentRepository`
  - 동영상 목록: `VideoRepository.findVisible`
  - 방송 목록(라이브·최근 종료): 개수가 적어서 `BroadcastController`가 차단한 ID 집합으로 거른다
  - 채널: `ChannelResponse.blocked`. 차단했으면 `live`는 null, `videos`는 비어 있다(차단 해제 버튼을 보여 주려고 채널 정보는 준다)
- 댓글 쓰기: `CommentService`가 Content의 Owner가 쓰는 사람을 차단했는지 보고 403을 낸다.
- 관리자 회원 목록 `GET /api/admin/users`의 각 회원에 `blockedCount`.
- 탈퇴(`WithdrawalService`)가 `blockService.forget`으로 양쪽 차단을 지운다.
- 그 밖: `UserNotFoundException`을 404로 바꾸는 처리가 없어서 넣었다. `CurrentUser.idOf(user)`(로그인 안 했으면 null)를 추가했다.

## 웹

- `components/BlockButton.tsx`: "차단" → 화면 안에서 한 번 더 묻는다(무엇이 바뀌는지, 내 계정에서 풀 수 있다는 것) → 차단. 로그인 안 했으면 로그인 화면, 내 것에는 안 보인다.
- 붙인 곳: 댓글(라이브 채팅·동영상 댓글, 신고 옆), 방송 시청 화면·동영상 화면(신고 옆, 차단하면 목록으로), 채널 머리글(차단했으면 "차단 해제").
- 차단하면 댓글 목록에서 그 회원의 댓글을 **바로** 뺀다(다음 폴링을 기다리지 않는다).
- 내 계정에 "차단한 회원" 목록과 차단 해제.
- 관리자 회원 목록에 "N명이 차단" 배지.

## 앱 (Dioxus)

- 웹과 같은 화면: `components/block.rs`(BlockButton), 댓글·라이브 채팅·방송·동영상·채널·내 계정. CSS는 `assets/main.css`에 웹과 같게.
- `api::fetch_blocks`, `block_user`, `unblock_user`, `Channel.blocked`(`#[serde(default)]`라 배포 전 서버에서도 깨지지 않는다).

## 테스트

- `server/src/test/java/com/webbroadcast/web/BlockTest.java` 8개(실제 PostgreSQL, Testcontainers): 로그인 필요, 목록·해제·두 번 차단, 자기·없는 회원, 댓글이 Blocker에게만 빠짐(방송·동영상, 개수 포함), Blocked User의 댓글 쓰기 403과 반대 방향은 허용·해제 뒤 다시 허용, 방송·동영상 목록과 채널에서 빠짐, 운영자 차단 횟수, 탈퇴 시 양쪽 삭제.
- 서버 전체 테스트 통과(2026-12-09).
- 웹 `tsc -b`, `oxlint` 통과. 앱 `cargo check`(desktop, wasm32), `cargo test` 통과.

## 확인한 것 / 못 한 것

- 확인(2026-12-09, 로컬 서버 + 웹, 브라우저): 시청자로 로그인 → 방송 채팅의 악플러 댓글에서 차단 → 확인 문구 → 악플러 댓글 두 개가 바로 사라지고 폴링 뒤에도 안 돌아옴 → 악플러 채널에 "차단한 회원입니다" + 차단 해제 → 내 계정 "차단한 회원"에 악플러. 콘솔 오류 없음.
- 확인(2026-12-09, 앱 웹 빌드 `dx serve --platform web` + 로컬 서버, 브라우저): 내 계정 "차단한 회원"에 악플러 → 차단 해제 → 목록이 비고 방송 채팅에 악플러 댓글이 돌아옴 → 채팅 댓글에서 다시 차단 → 확인 문구 → 댓글이 바로 사라지고 폴링 뒤에도 안 돌아옴 → 채널에 "차단한 회원입니다" + 차단 해제 → 해제하면 채널 내용과 "차단" 버튼이 돌아옴. 휴대폰 폭(375px)에서 채팅 안 확인 문구가 줄바꿈되어 잘 보임. 콘솔 오류 없음.
- 못 한 것: 아이폰·안드로이드 **실기기**(WKWebView·Android WebView) 확인 전. 운영 배포 전.

## 영상 메모

- "Apple이 요구한 네 가지 중 우리에게 없던 하나" → 차단.
- `viewerId`가 null이면 `= null`이 거짓이 되는 SQL 성질을 써서 로그인 안 한 요청과 한 요청을 같은 쿼리로 처리했다.
- 방송 앱이라 "숨기기"만으로는 부족했다: 방송자가 악플러를 막으려면 그 사람이 내 채팅에 못 쓰게 해야 한다.

## 다음

- iOS 체크표 U3을 ✅로 바꿨다(운영 배포 뒤 확정). 다음은 C1(운영 콘텐츠의 "Demo" 이름 정리)과 P1(후원 알림·경로 숨김), U1(금칙어 필터).
