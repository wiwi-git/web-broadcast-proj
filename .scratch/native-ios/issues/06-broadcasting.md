# 06 방송하기

Status: ready-for-human
Blocked by: 02, 05

- 카메라·마이크 권한 설명(NSCameraUsageDescription, NSMicrophoneUsageDescription), 미리보기, WHIP 송출, 종료.
- 유튜브 동시 송출 켜기와 키 관리(ADR-0007, /api/simulcast).
- 송출 상태 기계는 UseCase로 둔다.
- WebRTC 라이브러리: stasel/WebRTC(05와 같음). WHIP 클라이언트는 직접 짜고 Domain의 `LivePublisher` 뒤에 숨긴다. 송출은 실제 기기에서만 확인할 수 있다.

## Comments

### 2026-12-19 구현

- Domain: `BroadcastingRepository`(방송 만들기, 유튜브 키 읽기·등록·지우기), `LivePublisher`(카메라 열기·전환·닫기, 송출, 멈춤),
  `PublisherError`, `SimulcastStatus`/`SimulcastSetting`. `Broadcast`에 `simulcastStatus`를 더했다.
- Data: `RemoteBroadcastingRepository`. 방송을 만들면 `whipUrl`에 `?key=스트림키`를 붙인 송출 주소를 만든다(Dioxus 앱과 같다).
  409(진행 중인 내 방송)는 오류가 아니라 `.blocked(activeBroadcastID:)`로 돌려준다. 그래서 `APIClient`에 실패 응답도 돌려주는
  `exchange(_:_:json:)`을 더했다.
- UseCases(새 모듈): `GoLive`가 순서를 지킨다. 방송 만들기 → WHIP 송출. 송출이 실패하면 만든 방송을 바로 끝낸다.
  종료는 송출을 먼저 끊고 서버에 알린다.
- LiveMedia: `WHIPPublisher`. 웹 whip.ts와 같다. 보내기 전용, 영상은 H.264만(ADR-0002), ICE를 모아 SDP 한 번에 POST,
  영상 2.5Mbps 제한, 카메라는 1280×720에 가까운 형식·30fps. 카메라 전환은 같은 트랙에 새 카메라를 넣어 다시 협상하지 않는다.
  소리는 마이크로 녹음하고 아래쪽 스피커로 낸다. 시청(WHEP)과 송출이 libwebrtc 공장 하나를 같이 쓴다.
  `LocalPreviewView`가 미리보기를 그린다(앞 카메라는 거울처럼).
- Controllers: `BroadcastController`. 미리보기 → 시작 → 방송 중(3초마다 내 방송을 다시 읽어 방송 시간·유튜브 상태,
  서버가 먼저 끝냈으면 송출을 멈추고 "송출이 끊겼거나…") → 종료. 이전 방송이 막고 있으면 "이전 방송 종료"를 보인다.
  제목은 100자까지. 유튜브 동시 송출은 키가 있을 때만 보낸다. 쓰기 권한 이름을 `WritePermission`으로 바꿔 댓글과 같이 쓴다.
- 화면: 방송하기 탭. 로그인 안 했으면 로그인 화면, 인증 안 했으면 안내. 송출 중에는 화면이 꺼지지 않는다.
  방송 중에 다른 탭을 봐도 송출은 이어진다(송출기는 앱에 하나). 펼친 듀오에서는 미리보기 옆에 조작을 둔다.
- Info.plist: 카메라·마이크 권한 문구(Dioxus 앱과 같은 문구).
- 후원 알림(방송자 화면)은 08에서, 화면 공유 송출은 하지 않는다(웹 데스크톱만).

### 확인

- `swift test`: 77개 통과. GoLive 4개(순서, 송출 실패 시 방송 끝내기, 409에서 멈춤, 종료 순서),
  BroadcastController 10개(시작 조건, 권한 거부 문구, 카메라 전환, 이전 방송 끝내기, 서버 종료 감지, 유튜브 키, 미인증).
- Release 빌드(iPhone Duo 시뮬레이터) 경고 없음. 로그인 전 방송하기 탭이 로그인 화면인 것을 확인했다.

### 아직 확인하지 못한 것 (ready-for-human, 실제 기기)

- 시뮬레이터에는 카메라가 없어 미리보기와 WHIP 송출은 모두 실제 기기에서 봐야 한다:
  권한 묻기 → 미리보기 → 방송 시작 → 웹에서 시청(영상 방향, 소리, H.264로 HLS도 나오는지) → 카메라 전환 → 종료.
- 송출 중 앱을 백그라운드로 보내면 iOS가 카메라를 멈춘다. 그때 방송이 어떻게 되는지(서버가 끊김으로 끝내는지) 본다.
- 유튜브 동시 송출과 키 등록·지우기, 이전 방송 종료.
