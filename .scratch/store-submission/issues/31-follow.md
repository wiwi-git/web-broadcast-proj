# 31. 채널 팔로우 (2026-12-09)

Status: 코드 끝, 운영 배포 전

## 한 줄 요약

회원이 남의 Channel을 **팔로우**한다. 팔로우한 Channel이 방송을 시작하면 휴대폰으로 알림을 보내려고 만들었다. 알림은 32번 기록에 있다. App Store 4.2(최소 기능) 대비의 하나다(30번 참고).

## 동작

- Channel 화면(`/@닉네임`)의 이름 옆에 **팔로우 / 팔로잉** 버튼이 있다. 누를 때마다 바뀐다.
  - 내 Channel에는 버튼이 없고, 서버도 내 Channel 팔로우를 거절한다(400).
  - 로그인하지 않았으면 버튼을 누를 때 로그인 화면으로 간다.
- Channel 정보 줄: `@닉네임 · 팔로워 N명 · 가입일`.
- 탈퇴하면 그 회원이 한 팔로우와 그 회원 Channel의 팔로워 기록이 모두 지워진다.

## API

| 요청 | 하는 일 |
|---|---|
| `GET /api/channels/{닉네임}` | 기존 응답에 `followerCount`와 `following`(보는 회원이 팔로우했는지)이 늘었다 |
| `PUT /api/channels/{닉네임}/follow` | 팔로우한다. 이미 했으면 그대로. 응답 `{following, followerCount}` |
| `DELETE /api/channels/{닉네임}/follow` | 팔로우를 취소한다. 안 했어도 오류가 아니다 |
| `GET /api/follows` | 내가 팔로우한 Channel 목록(최근 순)과 각 Channel이 방송 중인지. 로그인 필요. 화면은 아직 없다 |

## 구현

- DB: `V16__create_channel_follow.sql`의 `channel_follow` 테이블.
  - 같은 팔로우는 한 번만 저장된다(unique 제약).
  - 자기 자신은 팔로우할 수 없다(check 제약).
  - 회원이 지워지면 함께 지워진다(on delete cascade).
- `follow` 패키지(`FollowService`, `ChannelFollow`)를 만들었다. 차단(`block`, PR #23)과 같은 구조다.
- 웹: `web/src/pages/ChannelPage.tsx`의 `FollowButton`.
- 앱: `app/src/pages/channel.rs`의 `FollowButton`.

## 머지 순서

- 마이그레이션 번호가 **V16**이다. 차단 PR #23의 **V15**보다 먼저 운영에 배포하면 안 된다.
  - V16이 먼저 들어가면, 나중에 V15가 순서를 어긴 마이그레이션이 되어 Flyway 검증에서 막힌다.
  - 그래서 #23을 먼저 머지하고 배포한다.
- 로컬 DB에는 이미 V15가 적용돼 있다. 이 브랜치를 로컬에서 띄울 때만 V15 파일을 잠시 복사해 넣었다. 커밋하지 않았다.

## 확인한 것

- 서버:
  - `FollowTest` 5개 통과: 로그인 필요, 팔로우·취소와 팔로워 수, 팔로잉 목록의 방송 중 표시, 내 Channel·없는 Channel, 탈퇴 정리.
  - 전체 테스트 `BUILD SUCCESSFUL`.
- 웹 `tsc` 통과. 앱 `cargo check` 웹·iOS 통과.
- 로컬 화면:
  - 앱 웹 빌드: 팔로우를 누르면 팔로잉과 팔로워 1명으로 바뀐다.
  - 웹(React): 같은 Channel이 팔로잉과 1명으로 보이고, 누르면 팔로우와 0명으로 돌아간다. 콘솔 오류 없음.
