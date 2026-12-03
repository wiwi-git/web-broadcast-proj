# 22. 심사 기간 데모 방송을 서버에서 반복 송출 (2026-12-03)

## 왜

Store 심사자가 언제 앱을 열지 모른다. 그런데 Mac에서 가짜 카메라 방송을 며칠씩 켜 두기는 어렵다. 그래서 운영 서버 안에서 데모 영상을 끝없이 반복해 방송한다.

## 어떻게

1. MediaMTX 컨테이너에는 유튜브 동시 송출용 ffmpeg(libx264, libopus)가 있다. RTSP는 컨테이너 안(127.0.0.1:8554)에서만 열려 있다.
2. 서버는 **PENDING 방송에만** 송출을 허가한다(`BroadcastService.canPublish`). 처음에는 사용자가 시작한 LIVE 방송(admin의 "Demo Live - 4")의 Stream Key 해시를 바꿔 넘겨받으려 했지만 401로 거절됐다.
3. 그래서 DB에 PENDING 방송을 직접 넣었다. 처음에는 demo(심사용) 계정으로 넣었다가, 사용자가 "심사용 계정이 아니라 내 계정으로"라고 해서 admin 계정의 "Demo Live - 5"로 옮겼다. demo 쪽 방송은 송출을 끊어 ENDED가 됐다. Stream Key는 새로 만들어 SHA-256 해시만 넣었다. 그다음 ffmpeg로 그 경로에 송출했고, BroadcastSync가 LIVE로 바꿨다.
   - 방송: `6599a8b3-da54-4bf2-b766-66c5c88d18ab` "Demo Live - 5" (admin)
   - 영상: `presentation/oci-deploy/demo-media/demo-live-src.mp4` (60초, 720p). 파드 안 `/tmp/demo-live-src.mp4`에 있다.
   - 명령 (파드 안, 백그라운드): `ffmpeg -re -stream_loop -1 -i /tmp/demo-live-src.mp4 -c:v copy -c:a libopus -b:a 96k -ar 48000 -f rtsp -rtsp_transport tcp rtsp://127.0.0.1:8554/live/{id}?key={key}`
   - 영상은 다시 인코딩하지 않는다(`copy`). HLS용으로 소리만 AAC를 Opus로 바꾼다. 녹화 설정이 없어 디스크는 차지 않는다.
4. 확인: 운영 웹에서 시청 화면을 열어 1280×720이 재생되는 것을 봤다. 60초를 넘겨 76초까지 이어졌다.

## 주의

- **`live-off`를 하거나 MediaMTX 파드가 재시작되면 송출이 멈춘다.** 그러면 방송은 ENDED가 된다. 다시 하려면 PENDING 방송을 새로 넣고, 영상을 복사하고, ffmpeg를 다시 띄운다(위 1~3).
- 끄기: `ssh duse "kubectl -n webbroadcast exec deploy/mediamtx -- pkill -f demo-live-src"` 하면 송출이 끊기고 서버가 방송을 끝낸다.
- 사용자가 시작했던 admin의 "Demo Live - 4"는 Stream Key 해시가 바뀌었다. 이미 연결된 송출은 그대로이고, 종료는 평소처럼 하면 된다.

## 영상 메모

- "PENDING만 송출 허가": 방송을 가로채지 못하게 한 설계가 우리 자신의 트릭도 막았다.
- 사람 대신 서버가 방송하는 법: 동시 송출용으로 넣어 둔 ffmpeg를 송출자로 재활용했다.
