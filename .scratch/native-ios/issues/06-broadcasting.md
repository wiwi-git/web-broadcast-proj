# 06 방송하기

Status: needs-triage
Blocked by: 02, 05

- 카메라·마이크 권한 설명(NSCameraUsageDescription, NSMicrophoneUsageDescription), 미리보기, WHIP 송출, 종료.
- 유튜브 동시 송출 켜기와 키 관리(ADR-0007, /api/simulcast).
- 송출 상태 기계는 UseCase로 둔다.
- WebRTC 라이브러리: stasel/WebRTC(05와 같음). WHIP 클라이언트는 직접 짜고 Domain의 `LivePublisher` 뒤에 숨긴다. 송출은 실제 기기에서만 확인할 수 있다.
