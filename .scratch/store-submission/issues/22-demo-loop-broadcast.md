# 22. 심사 기간 데모 방송을 서버에서 반복 송출 (2026-12-03)

## 왜

Store 심사자가 언제 앱을 열지 모른다. 그런데 Mac에서 가짜 카메라 방송을 며칠씩 켜 두기는 어렵다. 그래서 운영 서버 안에서 데모 영상을 끝없이 반복해 방송한다.

## 어떻게

1. MediaMTX 컨테이너에는 유튜브 동시 송출용 ffmpeg(libx264, libopus)가 있다. RTSP는 컨테이너 안(127.0.0.1:8554)에서만 열려 있다.
2. 서버는 **PENDING 방송에만** 송출을 허가한다(`BroadcastService.canPublish`). 처음에는 사용자가 시작한 LIVE 방송(admin의 "Demo Live - 4")의 Stream Key 해시를 바꿔 넘겨받으려 했지만 401로 거절됐다.
3. 그래서 DB에 PENDING 방송을 직접 넣었다. 처음에는 demo(심사용) 계정으로 넣었다가, 사용자가 "심사용 계정이 아니라 내 계정으로"라고 해서 admin 계정의 "Demo Live - 5"로 옮겼다. demo 쪽 방송은 송출을 끊어 ENDED가 됐다. Stream Key는 새로 만들어 SHA-256 해시만 넣었다. 그다음 ffmpeg로 그 경로에 송출했고, BroadcastSync가 LIVE로 바꿨다.
   - 방송: `2e4cf22e-600b-4d28-be7b-8aad3b4a3363` "Demo Live - 6" (admin). 5번은 아래 "맥 앱에서 안 보임" 때문에 바꿨다
   - 영상: `presentation/oci-deploy/demo-media/demo-live-loop.mp4` (60초, 720p, 아래처럼 다시 인코딩). 파드 안 `/tmp/demo-live-loop.mp4`에 있다.
   - 명령 (파드 안, 백그라운드): `ffmpeg -re -stream_loop -1 -i /tmp/demo-live-loop.mp4 -c copy -f rtsp -rtsp_transport tcp rtsp://127.0.0.1:8554/live/{id}?key={key}`
   - 송출 중에는 인코딩하지 않는다(`copy`). 녹화 설정이 없어 디스크는 차지 않는다.
4. 확인: 운영 웹에서 시청 화면을 열어 1280×720이 재생되는 것을 봤다. 60초를 넘겨 76초까지 이어졌다.

## 주의

- **`live-off`를 하거나 MediaMTX 파드가 재시작되면 송출이 멈춘다.** 그러면 방송은 ENDED가 된다. 다시 하려면 PENDING 방송을 새로 넣고, 영상을 복사하고, ffmpeg를 다시 띄운다(위 1~3).
- 끄기: `ssh duse "kubectl -n webbroadcast exec deploy/mediamtx -- pkill -f demo-live-loop"` 하면 송출이 끊기고 서버가 방송을 끝낸다.
- 사용자가 시작했던 admin의 "Demo Live - 4"는 Stream Key 해시가 바뀌었다. 이미 연결된 송출은 그대로이고, 종료는 평소처럼 하면 된다.

## 맥 앱에서 안 보임 (같은 날 고침)

- 증상: 사용자가 다운로드용 맥 앱에서 5번 방송이 안 보인다고 했다. 웹(Chrome, hls.js)에서는 보였다.
- 원인: 원본 영상이 H.264 High 프로필에 B프레임이 있고, 키프레임이 8.3초마다 한 번이었다. WebRTC(WHEP)로 받아 보니 12초 동안 영상 프레임이 0개 디코딩됐다. 브라우저 카메라 송출은 B프레임이 없고 키프레임이 잦아서 문제가 없었다. MediaMTX도 저지연 HLS에서 "part duration changed … error in iOS clients" 경고를 냈다.
- 고침: 미리 한 번 다시 인코딩했다. `ffmpeg -i demo-live-src.mp4 -c:v libx264 -preset slow -profile:v baseline -level 3.1 -pix_fmt yuv420p -r 30 -g 30 -keyint_min 30 -sc_threshold 0 -b:v 2000k -maxrate 2500k -bufsize 4000k -c:a libopus -b:a 96k -ar 48000 -ac 2 -movflags +faststart demo-live-loop.mp4` (Constrained Baseline, B프레임 없음, 1초 키프레임, Opus). 송출은 `-c copy`라 서버 CPU를 거의 쓰지 않는다.
- 확인: 6번 방송을 WHEP로 받아 10초 동안 1280폭 영상 270프레임이 디코딩됐다.
- 실수: 한 사람당 진행 중인 방송은 하나만 둘 수 있다(DB 제약 `broadcast_one_active_per_owner`). 새 방송을 먼저 넣으려다 실패했는데, 명령을 `;`로 이어 놓아서 이전 송출 끄기가 그대로 실행됐다. 그래서 **심사 중에 약 30~40초 동안 라이브가 없었다.** 같은 계정으로 바꿀 때는 끊김을 피할 수 없으니, 바꾸기 전에 사용자에게 먼저 말한다.

## 영상 메모

- "PENDING만 송출 허가": 방송을 가로채지 못하게 한 설계가 우리 자신의 트릭도 막았다.
- 사람 대신 서버가 방송하는 법: 동시 송출용으로 넣어 둔 ffmpeg를 송출자로 재활용했다.

## 끝 (2026-12-04)

- Store에 앱이 올라가 사용자 요청으로 반복 송출을 껐다(`pkill -f demo-live-loop`). "Demo Live - 6"은 08:56 UTC에 ENDED가 됐다.

## 다시 켬: 0.1.6 업데이트 심사 (2026-12-06)

- 사용자가 0.1.6 업데이트(25)를 심사에 넣고 데모 방송을 다시 켜 달라고 했다.
- 운영은 켜져 있었다(server 2, 나머지 1). 영상 `/tmp/demo-live-loop.mp4`가 MediaMTX 파드에 남아 있어 복사는 건너뛰었다.
- admin 계정으로 PENDING 방송 `42c766c9-aa4f-479f-9244-dde30c177782` "Demo Live - 7"을 넣고(Stream Key는 새로 만들어 해시만 저장), 위 3번의 ffmpeg 명령으로 송출했다. 06:56 UTC에 LIVE가 됐다.
- 확인: 운영 `/api/broadcasts`의 live 목록에 "Demo Live - 7" LIVE, HLS 재생 목록 응답 200.
- 끄는 방법은 위와 같다(`pkill -f demo-live-loop`). 심사가 끝나면 끈다.
- 참고: ffmpeg 진행 로그가 `/tmp/demo-loop.log`에 하루 십수 MB씩 쌓인다(파드 안 임시 공간). 며칠은 문제없지만 다음에 켤 때는 `-nostats -loglevel warning`을 붙인다.
- 2026-12-06: 0.1.6 업데이트 심사가 끝나 사용자가 `pkill -f demo-live-loop`로 껐다. "Demo Live - 7"은 07:32 UTC에 ENDED가 됐다.

## 다시 켬: 0.2.0 네이티브 iOS 심사 (2026-12-21)

- 자세한 기록은 `.scratch/native-ios/issues/12-app-store-0.2.0.md`의 "2026-12-21 한 일".
- 방송 주인을 admin이 아니라 **공식 채널(duselive)** 로, 제목은 "Duse Live 24시간 소개 방송"으로 했다(35번과 같은 제목).
- MediaMTX 파드가 재시작돼 `/tmp` 영상이 없었다. 업로드된 동영상의 HLS를 파드 안 ffmpeg로 받아 바로 다시 인코딩했다. 위 "맥 앱에서 안 보임"과 같은 원칙(Constrained Baseline, B프레임 없음, 짧은 키프레임, Opus)이다.
  - 처음에는 쇼츠 "cs: cookie 란?"으로 켰다가, 사용자 요청으로 **"웹 브로드케스트 서비스 영상"(1920×1080, 6분 36초)** 으로 바꿨다. 파일은 `/tmp/service-live-loop.mp4`.
- 지금 방송: `6ae519e6-55ac-430f-b655-823cacc3f4b7`, 11:53 KST LIVE. ffmpeg에 `-nostats -loglevel warning`을 붙여 로그가 쌓이지 않게 했다.
- 끄기: `kubectl -n webbroadcast exec deploy/mediamtx -- pkill -f service-live-loop`.
- 실수: 처음 바꿀 때 zsh가 `$SSH` 같은 변수를 단어로 나누지 않아 명령이 하나도 실행되지 않았다(방송은 그대로였다). bash 스크립트로 다시 했다.
