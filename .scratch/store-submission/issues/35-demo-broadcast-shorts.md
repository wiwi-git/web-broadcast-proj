# 35. 24시간 소개 방송 영상을 쇼츠로 교체

Status: done (2026-12-10 00:23 KST)

## 무엇을

admin 채널("DuseLive 공식")의 "Duse Live 24시간 소개 방송"은 원스토어·App Store 심사 동안 켜 두는 방송이다. 이 방송이 예전 데모 영상(`/tmp/demo-live-loop.mp4`, 가로 1280x720)을 내보내고 있었다. 사용자가 사이트에 올린 쇼츠 하나로 바꾸었다.

- 고른 영상: "cs: cookie 란?" (동영상 `d991e6b7-…`, 세로 1080x1920, 150초)
- 변환: MediaMTX 파드에서 H.264 baseline(B프레임 없음, GOP 60, 30fps)과 Opus 128k로 바꿨다. 결과 파일은 `/tmp/shorts-live-loop.mp4`. WebRTC로도 볼 수 있게 예전 파일과 같은 코덱으로 맞췄다.
- 송출: `ffmpeg -re -stream_loop -1 -i /tmp/shorts-live-loop.mp4 -c copy -f rtsp …`로 반복 송출한다.

## 왜 방송을 새로 만들었나

송출 영상만 바꿀 수는 없었다.

- 서버는 PENDING 방송에만 송출을 허락한다(`BroadcastService.canPublish`). LIVE 방송에 두 번째 송출을 붙이면 401이 난다.
- 송출이 끊기면 BroadcastSync가 2초 안에 LIVE를 ENDED로 바꾼다.
- 회원마다 켜진 방송은 하나뿐이다(`broadcast_one_active_per_owner`).

그래서 이렇게 했다. 몇 초 동안 끊겼다.

1. 예전 송출을 끄자 예전 방송 `e0f66424-…`이 ENDED가 되었다.
2. 같은 제목의 PENDING 방송 `097c6d14-c243-4e90-809d-b8b69138f05a`을 넣었다. 새 Stream Key는 해시만 저장했다.
3. 쇼츠를 송출하자 1초 만에 LIVE가 되었다.

새로 LIVE가 되었으므로 admin 채널 팔로워에게 방송 시작 알림이 한 번 나갔을 수 있다.

## 확인

- `/api/broadcasts` live 목록에 새 방송이 있다. HLS 재생 목록은 200이다.
- 내장 브라우저로 방송 화면을 열었다. 1080x1920 영상이 재생되는 것을 확인했다.

## 끄기

```
ssh -i ~/.ssh/oci_duse ubuntu@161.33.218.209 "kubectl -n webbroadcast exec deploy/mediamtx -- pkill -f shorts-live-loop"
```

MediaMTX 파드가 다시 뜨면 `/tmp` 파일과 송출이 모두 사라진다. 다시 켜려면 위 과정을 처음부터 다시 해야 한다.
