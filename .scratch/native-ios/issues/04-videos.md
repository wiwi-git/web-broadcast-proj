# 04 동영상 목록·상세·댓글

Status: ready-for-human
Blocked by: 02

- /api/videos 목록(페이지), 상세, 수정·삭제(Owner), 댓글(쓰기·수정·삭제·숨김).
- AVPlayer로 /media HLS를 재생하고 화질을 고른다. 플레이어 높이는 가용 높이를 넘지 않는다(듀오 펼침에서 탭 바에 가리지 않게).
- 백그라운드 소리와 PiP(지금 UIBackgroundModes audio).

## Comments

### 2026-12-19 구현

- Domain: `Video`·`VideoPage`·`VideoRules`(제목 100자, 설명 5000자)·`VideoQuality`, `Comment`·`CommentPage`·`CommentTarget`·`CommentRules`(500자),
  `VideoRepository`, `CommentRepository`. 방송 댓글(05)도 같은 `CommentRepository.write(_:on: .broadcast)`를 쓴다.
- Data: `RemoteVideoRepository`(/api/videos 목록·상세·수정·삭제), `RemoteCommentRepository`(/api/videos/{id}/comments, /hidden,
  /api/comments/{id}). /media 주소는 API 서버로 붙는다(02의 ServerConfig.resolve).
- 화질: AVPlayer는 HLS 화질을 직접 고르게 하지 않는다. 마스터 재생목록(m3u8)을 받아 `#EXT-X-STREAM-INF`의 RESOLUTION·BANDWIDTH로
  화질 목록을 만들고(`MasterPlaylist`, 짧은 변으로 이름을 붙여 세로 영상도 1080p), 고르면 `preferredMaximumResolution`과
  `preferredPeakBitRate`로 그 화질에 묶는다. 자동이면 둘 다 푼다. 화질이 하나뿐이면 메뉴를 보이지 않는다.
- Controllers: `VideoListController`(쪽 넘기기), `VideoDetailController`(처리 중이면 3초마다 다시 읽음, 공개되면 화질을 읽음,
  올린 사람만 수정·삭제, 404는 "동영상을 찾을 수 없습니다."), `VideoCommentsController`(최신순 20개씩 더 보기, 겹치는 댓글 거르기,
  3초마다 운영자가 숨긴 댓글 빼기, 로그인·이메일 인증 여부로 쓰기 막기, 내 댓글 고치기·지우기).
  401은 `SessionController.message(for:)`가 로그아웃 상태로 바꾼다(03의 계정 화면도 이것을 쓰게 바꿈).
- 화면: 동영상 탭(목록 → 상세). 플레이어는 `AVPlayerViewController`를 감싸 시스템 조작·전체 화면·PiP를 그대로 쓴다.
  높이는 16:9이되 화면 높이의 65%를 넘지 않는다. 오디오 세션은 `.playback`, Info.plist에 `UIBackgroundModes: audio`.
- 신고·차단·공유(댓글과 동영상)는 09에서 붙인다.

### 확인

- `swift test`: 54개 통과 (DTO·m3u8 읽기, 목록 쪽 넘기기, 처리 중 → 공개 뒤 화질 읽기, 404, 올린 사람만 수정, 삭제 실패 문구,
  댓글 더 보기 중복 제거, 숨긴 댓글 빼기, 쓰기 권한, 새 댓글 맨 위, 내 댓글 고치기·지우기, 시간 글자).
- iPhone Duo 시뮬레이터(Release, 운영 서버): 목록에 썸네일과 길이가 나온다. 상세에서 화질 메뉴가 자동/1080p/720p/480p를 보이고,
  480p로 골라 재생된다. 펼친 화면(1314×924)에서 플레이어가 높이 65%에 머물러 제목과 댓글이 보이고, 자세를 바꿔도 재생이 이어진다.

### 아직 확인하지 못한 것 (ready-for-human)

- 로그인한 상태의 댓글 쓰기·고치기·지우기, 올린 사람의 동영상 수정·삭제 (03과 같은 이유로 시뮬레이터에서 글자를 넣지 못함).
- 앱을 나갔을 때의 PiP와 소리 이어 듣기, 잠금 화면 재생. 실제 기기에서 봐야 한다.
- 화질을 고른 뒤 실제로 그 화질로 내려가는지 (AVPlayer가 상한만 지키므로 기기에서 접근 로그로 확인).

### 2026-12-20 내 동영상, 댓글 키보드

- 내 정보 → 내 동영상: `GET /api/videos/mine`(서버 PR #46)으로 변환 중·실패·게시됨을 보여 주고, 변환 중이면 3초마다 다시 읽는다(`MyVideosController`, 테스트 3개). 사용자 확인: 올린 영상이 "변환 중"으로 뜬다.
- 댓글을 등록·수정하면 키보드를 내린다. 화면을 아래로 끌면 키보드가 내려간다. 모든 입력칸에 키보드 닫기 막대(`AppTextField`·`AppSecureField`, app-behavior.md 5).
- 시뮬레이터에서 재생이 안 되던 것은 시뮬레이터 오디오 출력 문제였다(재시동으로 해결). 앱·서버는 정상.
