#!/usr/bin/env bash
# OCI 운영(live.duse.dev)에 시청자 부하 테스트를 돌린다.
#   load-test/oci-viewers.sh
#   STEPS=5,10,20 STEP_HOLD=60s load-test/oci-viewers.sh   (단계별 시청자 수와 유지 시간)
#   EDGE=1 STEPS=30,45,60,75 load-test/oci-viewers.sh   (보조 서버를 따라 조회. VM에서 FORCE=1로 켜 두고 돌린다, edge/README.md)
#
# 1. 테스트 회원을 DB에 만들고(oci-lib.sh) 그 회원으로 방송을 만든다.
# 2. 웹 송출 상한(whip.ts MAX_VIDEO_BITRATE)과 같은 720p30 2.5Mbps 영상을 로컬에서 만들어
#    MediaMTX Pod 안에서 ffmpeg -c copy로 RTSP 송출한다. 다시 인코딩하지 않아 VM CPU를 거의 쓰지 않는다.
# 3. k6(viewers.js)가 시청자를 단계별로 늘리며 HLS를 받고 API를 조회한다.
# 4. 끝나면(실패해도) 송출을 멈추고 방송을 끝낸 뒤 테스트 회원과 방송·댓글을 지운다.
#
# 진행 중에는 https://grafana.duse.dev/d/duse-overview 에서 송출 bps(29Mbit 제한선), CPU, p95를 본다.
# 테스트하는 동안 방송 목록에 "부하 테스트" 방송이 보인다.
set -euo pipefail
cd "$(dirname "$0")"
source ./oci-lib.sh

VIDEO=${VIDEO:-${TMPDIR:-/tmp}/duse-load-720p.mkv}
jar=$(mktemp)
broadcast_id=""
kube_mtx='kubectl -n webbroadcast exec -i deploy/mediamtx --'

cleanup() {
  echo "▶ 송출 멈추기"
  # sh -c 하나로 묶으면 pkill이 명령줄에 load.mkv가 든 그 sh까지 죽인다. 따로 실행한다.
  # 죽은 ffmpeg는 PID 1(mediamtx)이 거두지 않아 좀비로 남지만 자원은 쓰지 않는다
  remote "$kube_mtx pkill -f load.mkv; $kube_mtx rm -f /tmp/load.mkv /tmp/load-ffmpeg.log" || true
  if [ -n "$broadcast_id" ]; then
    curl -s -o /dev/null -b "$jar" -H "X-XSRF-TOKEN: $(xsrf)" -X POST "$BASE_URL/api/broadcasts/$broadcast_id/end" || true
  fi
  rm -f "$jar"
  delete_load_users
}

xsrf() {
  awk '$6 == "XSRF-TOKEN" { print $7 }' "$jar"
}

api() { # METHOD PATH [JSON]
  curl -sf -b "$jar" -c "$jar" -X "$1" -H 'Content-Type: application/json' -H "X-XSRF-TOKEN: $(xsrf)" \
    ${3:+-d "$3"} "$BASE_URL$2"
}

if [ ! -f "$VIDEO" ]; then
  echo "▶ 테스트 영상 만들기 (720p30, 영상 2.5Mbps 고정 + Opus 64k, 60초): $VIDEO"
  # 노이즈를 섞어 압축이 잘 되지 않게 해서 실제 카메라처럼 상한 비트레이트를 꽉 채운다
  ffmpeg -hide_banner -loglevel error -y \
    -f lavfi -i 'testsrc2=size=1280x720:rate=30,noise=alls=20:allf=t' \
    -f lavfi -i 'sine=frequency=440:sample_rate=48000' -t 60 \
    -c:v libx264 -preset veryfast -profile:v baseline -pix_fmt yuv420p -g 60 -keyint_min 60 \
    -b:v 2500k -minrate 2500k -maxrate 2500k -bufsize 2500k -x264-params nal-hrd=cbr \
    -c:a libopus -b:a 64k -ac 2 "$VIDEO"
fi

trap cleanup EXIT
create_load_user

echo "▶ 로그인하고 방송 만들기"
curl -sf -c "$jar" -o /dev/null "$BASE_URL/api/auth/me"
api POST /api/auth/login "{\"email\":\"$email\",\"password\":\"$PASSWORD\"}" > /dev/null
started=$(api POST /api/broadcasts '{"title":"부하 테스트 (곧 끝나요)"}')
broadcast_id=$(jq -r '.broadcast.id' <<<"$started")
nickname=$(jq -r '.broadcast.owner.nickname' <<<"$started")
stream_key=$(jq -r '.streamKey' <<<"$started")

echo "▶ MediaMTX Pod 안에서 송출 시작: live/$broadcast_id"
# kubectl exec -i는 가끔 입력 끝부분을 잃는다. 크기가 맞을 때까지 다시 보낸다
size=$(wc -c < "$VIDEO" | tr -d ' ')
for try in 1 2 3; do
  copied=$(remote "$kube_mtx sh -c 'cat > /tmp/load.mkv; wc -c < /tmp/load.mkv'" < "$VIDEO" | tr -d ' ')
  [ "$copied" = "$size" ] && break
  echo "  영상 복사가 잘렸다 ($copied/$size 바이트), 다시 보낸다"
  [ "$try" = 3 ] && exit 1
done
remote "$kube_mtx sh -c 'nohup ffmpeg -nostdin -loglevel error -re -stream_loop -1 -i /tmp/load.mkv -c copy \
  -f rtsp -rtsp_transport tcp \"rtsp://127.0.0.1:8554/live/$broadcast_id?key=$stream_key\" \
  > /tmp/load-ffmpeg.log 2>&1 &'"

playback=""
for _ in $(seq 30); do
  playback=$(api GET "/api/broadcasts/$broadcast_id" | jq -r '.playbackUrl // empty')
  [ -n "$playback" ] && break
  sleep 1
done
if [ -z "$playback" ]; then
  echo "방송이 LIVE가 되지 않았다. ffmpeg 로그:"
  remote "$kube_mtx cat /tmp/load-ffmpeg.log" || true
  exit 1
fi
# 서버는 /hls/... 처럼 경로만 돌려준다
[[ "$playback" == /* ]] && playback="$BASE_URL$playback"
# 첫 조각들이 쌓일 시간을 준다
sleep 5

session=$(awk '$6 == "SESSION" { print $7 }' "$jar")
echo "▶ k6 시작 $(date '+%H:%M:%S')  재생 주소: $playback"
docker run --rm -i \
  -e BASE_URL="$BASE_URL" -e BROADCAST_ID="$broadcast_id" -e NICKNAME="$nickname" -e PLAYBACK_URL="$playback" \
  -e SESSION="$session" -e XSRF="$(xsrf)" \
  -e DEBUG="${DEBUG:-}" -e EDGE="${EDGE:-}" -e STEPS="${STEPS:-5,10,15,20,30}" -e STEP_HOLD="${STEP_HOLD:-90s}" \
  -v "$PWD":/scripts:ro \
  grafana/k6:0.54.0 run /scripts/viewers.js || true
echo "▶ k6 끝 $(date '+%H:%M:%S')"
