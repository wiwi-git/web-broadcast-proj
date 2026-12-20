# 09 채널, 신고·차단, 콘텐츠 안내, 공유

Status: ready-for-human
Blocked by: 02

- 채널 화면·팔로우·채널 이름 변경.
- 신고·차단(App Store 1.2 UGC 요구), 첫 실행의 콘텐츠 안내 동의.
- ShareLink로 공유.

## Comments

### 2026-12-19 구현

- Domain: `Channel`, `FollowState`, `ChannelRules`(이름 30자), `ChannelRepository`; `ReportTarget`, `ReportReason`(웹과 같은 순서·문구),
  `ReportRules`(200자), `ReportOutcome`(409는 이미 신고), `BlockedUser`, `ModerationRepository`.
- Data: `RemoteChannelRepository`(/api/channels/{nickname}?page, follow PUT·DELETE, /api/channels/me PATCH),
  `RemoteModerationRepository`(/api/reports, /api/blocks).
- Controllers: `ChannelController`(팔로우, Owner 이름 바꾸기, 차단·차단 해제 뒤 다시 읽기, 404 문구), `ReportController`,
  `BlockController`(로그인했고 내가 아닐 때만, 확인 문구), `BlockedUsersController`. 동영상·방송 댓글 Controller에 `hideComments(by:)`.
- 화면:
  - 채널 화면. 동영상 상세·시청 화면의 채널 이름, 댓글 작성자 이름을 누르면 열린다. 내 정보 → 내 채널.
  - 동영상 상세·시청 화면 오른쪽 위 메뉴: 공유(ShareLink, 웹 주소 /videos/{id}, /live/{id}, /@닉네임), 신고, 차단.
    차단하면 화면을 닫는다. 동영상 댓글은 … 메뉴, 방송 댓글은 길게 눌러 신고·차단. 차단하면 그 회원의 댓글을 바로 뺀다.
  - 신고 시트(사유, 자세한 내용). 내 정보 → 차단한 회원(차단 해제).
  - 첫 실행 안내(`content-notice-v1`, 지금 앱과 같은 문구에 "차단할 수 있습니다"를 더함). 확인해야 닫힌다.
- 모든 탭의 NavigationStack이 `contentDestinations`로 방송·동영상·채널을 열 수 있게 했다. 신고 시트·차단 확인은 탭마다 하나다.

### 확인

- `swift test`: 98개 통과(채널·신고·차단 Controller 10개, 채널·차단 목록 읽기 2개).
- Release 빌드 경고 없음. 시뮬레이터 확인은 사용자 결정으로 나중에 몰아서 한다.

### 아직 확인하지 못한 것 (ready-for-human)

- 첫 실행 안내가 한 번만 뜨는지, 채널 화면(팔로우·이름 바꾸기·차단·차단 해제), 신고(중복 신고 문구), 댓글 차단 뒤 바로 빠지는지, 공유 시트.

### 2026-12-20 확인

- 공유 주소: 라이브 `/live/@닉네임`, 채널 `/@닉네임`, 동영상 `/videos/{id}`. 사용자 확인: 사파리에서 모두 열린다.
- 사용자 확인: 같은 콘텐츠를 다시 신고하면 "이미 신고했습니다"가 뜬다.
