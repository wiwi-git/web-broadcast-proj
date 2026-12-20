# 05 라이브 시청

Status: ready-for-human
Blocked by: 02

- ADR-0006: iOS는 Opus가 든 HLS를 재생하지 못하므로 webrtcUrl(WHEP)로 받는다.
- 방송 댓글, 후원 알림, Owner의 제목 변경·종료.
- WebRTC 라이브러리: stasel/WebRTC로 정함(2026-12-19, spec). WHEP 클라이언트는 직접 짜고 Domain의 `LivePlayer` 뒤에 숨긴다.

## Comments

### 2026-12-19 구현

- 패키지: stasel/WebRTC 159.0.0(M159, 내려받기 46MB)을 `exact`로 고정했다. WebRTC는 새 모듈 `LiveMedia`에만 있고,
  Domain의 `LivePlayer` 프로토콜 뒤에 숨는다. Controller는 WebRTC를 모른다.
- `WHEPPlayer`(LiveMedia): 웹의 whep.ts와 같은 순서. 받기 전용 영상·소리 트랜시버로 offer → ICE 후보를 최대 3초 모아 SDP 한 번에 POST
  → answer. 실패·끊김·방송 직후의 404는 2초 뒤 다시 붙는다. STUN/TURN 없음. 소리는 아래쪽 스피커로 낸다
  (`RTCAudioSessionConfiguration`을 playAndRecord + defaultToSpeaker로. 마이크는 쓰지 않는다).
  `LiveVideoView`가 `RTCMTLVideoView`로 그린다.
- Domain·Data: `BroadcastRepository`에 상세·제목 변경·종료·삭제, `CommentRepository`에 방송 댓글(최근 100개, 오래된 순).
- Controllers: `LiveWatchController`(3초마다 방송을 다시 읽고 끝나면 멈춤, 방송 중이면 한 번만 재생 시작, 끝나면 멈춤,
  404는 "방송을 찾을 수 없습니다.", 다시 읽기 실패는 화면을 두고 알리기만, Owner의 제목 변경·종료·삭제),
  `LiveCommentsController`(방송 중 3초마다 다시 읽기, 쓴 댓글은 바로 아래에 붙임).
  댓글 쓰기 권한은 `SessionController.commentPermission`으로 모아 동영상 댓글(04)과 같이 쓴다.
- 화면: 라이브 목록 카드 → 시청 화면. 방송 시간은 1초마다 갱신, 재생 중에는 화면이 꺼지지 않는다.
  가로로 넓은 화면이면 댓글을 오른쪽(320pt)에, 세로면 아래에 둔다. 웹·Dioxus와 같은 댓글 안내 문구를 둔다.
- 후원 알림과 후원하기는 08, 신고·차단·공유는 09에서 붙인다.

### 확인

- `swift test`: 63개 통과. WHEP 테스트는 실제 libwebrtc로 offer를 만들어, POST가 `application/sdp`이고 SDP에 `m=video`·`m=audio`·
  `a=recvonly`가 있으며 404에 "다시 연결" 상태로 가는 것을 본다.
- iPhone Duo 시뮬레이터(Release, 운영 서버): 종료된 방송 화면(문구, 종료 시각, 댓글 안내)을 접힘·펼침에서 확인했다.
- 알게 된 것: 펼친 듀오의 화면은 1314×924pt지만 앱이 받는 크기는 약 **867×611pt**다. 고정 폭(900pt)으로 나누면 펼쳐도 세로 배치가 된다.
  그래서 "가로가 세로보다 길고 700pt 이상"으로 나눈다. 04의 동영상 플레이어(높이 65% 제한)는 이 영향이 없다.

### 아직 확인하지 못한 것 (ready-for-human)

- 실제 라이브의 WHEP 재생(영상·소리·다시 붙기). 운영 서버는 평소 방송이 없어서, 누군가 웹에서 방송을 켜 둔 동안 봐야 한다.
  시뮬레이터에서 볼 수 있다. 소리가 아래쪽 스피커로 나오는지와 녹음 권한을 묻지 않는지는 실제 기기에서 본다.
- Owner의 제목 변경·종료·삭제, 로그인한 상태의 방송 댓글 쓰기 (글자 입력 문제로 03·04와 같은 이유).

### 2026-12-20 계정별 라이브 주소, 멈춤 안내

- 라이브 주소를 계정에 붙였다(`LiveTarget`, `GET /api/channels/{닉네임}/live`, 서버·웹 PR #45, iOS c46e345). 오프라인일 때도 3초마다 읽어 방송이 켜지면 바로 재생한다. 종료된 방송 목록은 계정마다 하나.
- 새 화면이 3초 오지 않으면 멈춤 안내(`FrameStall`, 0faff8a).
- 앱 송출 시청 방향(세로·가로·전면 카메라, 반전 없음) 사용자와 함께 확인.
- 끝난 방송을 지우는 기능은 두지 않기로 했다(사용자 결정, app-behavior.md 1).
