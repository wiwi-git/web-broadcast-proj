#!/usr/bin/env bash
# 영상 변환이 API 서버 응답을 얼마나 늦추는지 잰다 (워커 CPU 한도 비교용).
#   BASE_URL=https://live.duse.dev load-test/worker-cpu.sh 영상.mp4 결과폴더
#
# 1. 시험 회원(load + 6자, cleanup.sql이 지우는 형식)을 만든다.
# 2. 프로브 PROBES개가 로그인(bcrypt, CPU를 씀)과 동영상 목록 조회를 PAUSE초 간격으로 반복하며 응답 시간을 적는다.
#    HPA가 서버를 늘리지 않을 만큼 가볍게 건다(서버 2개 그대로인지 top.txt로 확인).
# 3. IDLE초 동안 변환 없이 재고, 영상을 올린 뒤 PUBLISHED가 될 때까지 잰다.
# 4. 구간별(변환 없음 / 변환 중) 중앙값과 95% 지점, 변환 시간을 출력하고 올린 영상을 지운다.
# 워커·서버 CPU 사용량은 ssh로 kubectl top을 15초마다 남긴다(SSH_HOST, 기본 duse).
set -euo pipefail

BASE=${BASE_URL:-https://live.duse.dev}
VIDEO=$1
OUT=$2
PROBES=${PROBES:-1}
PAUSE=${PAUSE:-0.5}  # 프로브 한 번 사이 쉬는 시간. 프로브가 HPA를 움직이면 비교가 섞인다
IDLE=${IDLE:-40}
SSH_HOST=${SSH_HOST:-duse}
PASSWORD=password1
mkdir -p "$OUT"

xsrf() { awk '$6=="XSRF-TOKEN"{t=$7} END{print t}' "$1"; }

suffix=$(openssl rand -hex 3)
user="load$suffix"
jar="$OUT/owner.jar"
rm -f "$jar"
curl -s -c "$jar" -b "$jar" "$BASE/api/auth/me" >/dev/null
code=$(curl -s -o /dev/null -w '%{http_code}' -c "$jar" -b "$jar" -H 'Content-Type: application/json' \
  -H "X-XSRF-TOKEN: $(xsrf "$jar")" -d "{\"username\":\"$user\",\"password\":\"$PASSWORD\",\"nickname\":\"부하$suffix\"}" \
  "$BASE/api/auth/signup")
[ "$code" = 201 ] || { echo "회원 가입 실패: $code"; exit 1; }
echo "시험 회원 $user"

phase_file="$OUT/phase"
echo idle >"$phase_file"

probe() {
  local n=$1 pj="$OUT/probe$1.jar"
  rm -f "$pj"
  curl -s -c "$pj" -b "$pj" "$BASE/api/auth/me" >/dev/null
  while true; do
    local phase t1 t2
    phase=$(cat "$phase_file" 2>/dev/null || echo done)
    [ "$phase" = done ] && break
    t1=$(curl -s -o /dev/null -w '%{http_code} %{time_total}' -c "$pj" -b "$pj" -H 'Content-Type: application/json' \
      -H "X-XSRF-TOKEN: $(xsrf "$pj")" -d "{\"username\":\"$user\",\"password\":\"$PASSWORD\"}" "$BASE/api/auth/login")
    t2=$(curl -s -o /dev/null -w '%{http_code} %{time_total}' "$BASE/api/videos")
    echo "$(date +%s) $phase login $t1" >>"$OUT/latency.txt"
    echo "$(date +%s) $phase list $t2" >>"$OUT/latency.txt"
    sleep "$PAUSE"
  done
}

top_loop() {
  while [ "$(cat "$phase_file" 2>/dev/null || echo done)" != done ]; do
    echo "== $(date +%H:%M:%S) $(cat "$phase_file" 2>/dev/null)" >>"$OUT/top.txt"
    ssh "$SSH_HOST" "kubectl top node --no-headers; kubectl -n webbroadcast top pods --no-headers; kubectl -n webbroadcast get hpa server --no-headers" >>"$OUT/top.txt" 2>&1 || true
    sleep 15
  done
}

: >"$OUT/latency.txt"; : >"$OUT/top.txt"
for i in $(seq "$PROBES"); do probe "$i" & done
top_loop &

sleep "$IDLE"

echo transcoding >"$phase_file"
start=$(date +%s)
resp=$(curl -s -c "$jar" -b "$jar" -H "X-XSRF-TOKEN: $(xsrf "$jar")" \
  -F "file=@$VIDEO;type=video/mp4" -F "title=워커 CPU 시험 $suffix" "$BASE/api/videos")
id=$(echo "$resp" | python3 -c 'import json,sys; print(json.load(sys.stdin)["id"])')
uploaded=$(date +%s)
echo "업로드 $((uploaded - start))초, 영상 $id"

status=PROCESSING
while [ "$status" = PROCESSING ]; do
  sleep 2
  status=$(curl -s "$BASE/api/videos/$id" | python3 -c 'import json,sys; print(json.load(sys.stdin)["status"])')
done
done_at=$(date +%s)
echo "done" >"$phase_file"
wait 2>/dev/null || true
rm -f "$phase_file"

echo "상태 $status, 변환 $((done_at - uploaded))초 (업로드 끝 → $status)" | tee "$OUT/summary.txt"

python3 - "$OUT/latency.txt" <<'EOF' | tee -a "$OUT/summary.txt"
import sys, statistics
rows = [l.split() for l in open(sys.argv[1]) if l.strip()]
for phase in ("idle", "transcoding"):
    for kind in ("login", "list"):
        xs = sorted(float(r[4]) * 1000 for r in rows if r[1] == phase and r[2] == kind)
        bad = sum(1 for r in rows if r[1] == phase and r[2] == kind and not r[3].startswith("2"))
        if not xs:
            continue
        p95 = xs[min(len(xs) - 1, int(len(xs) * 0.95))]
        print(f"{phase:12} {kind:5} n={len(xs):4} 중앙값 {statistics.median(xs):6.0f}ms  95% {p95:6.0f}ms  실패 {bad}")
EOF

code=$(curl -s -o /dev/null -w '%{http_code}' -X DELETE -c "$jar" -b "$jar" -H "X-XSRF-TOKEN: $(xsrf "$jar")" "$BASE/api/videos/$id")
echo "시험 영상 삭제: $code"
rm -f "$OUT"/*.jar
