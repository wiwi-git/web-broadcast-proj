#!/bin/bash
# 시청자가 많아지면 보조 서버(Render·Koyeb)를 깨우고, 시청 화면이 읽을 edge-config를 쓴다.
# edge-wake.timer가 1분마다 실행한다. 설치: deploy/edge-wake-install.sh
#
# 판단 기준은 VM의 송출 속도다(시청자 1명 ≈ 2.6 Mbit/s라 송출이 곧 시청자 수). Spring Pod는 Prometheus(127.0.0.1)에
# 닿지 않고 Pod마다 상태가 갈리므로, egress-tier.sh처럼 VM에서 정하고 Caddy가 파일 그대로 /api/edge-config로 준다.
#
#   송출 ≥ WAKE_MBPS      → 켬. 보조 서버마다 /healthz 핑(잠들어 있으면 이 핑이 깨운다)
#   켠 뒤 HOLD_MIN분 동안 → 송출이 내려가도 켠 채로 둔다(시청자가 오갈 때 깜빡이지 않게)
#   그 뒤                → 끔. 핑을 멈추면 각자 잠든다(Render 15분, Koyeb 1시간 무요청)
#   FORCE=1              → 송출과 상관없이 켬 (측정·시험용)
#
# edge-config에는 핑에 200으로 답한 서버만 넣는다. 깨는 데 Render는 최대 1분이라 켠 뒤 한두 번째 주기부터 들어간다.
# 시청 화면은 updatedAt이 5분보다 오래됐으면 이 파일을 믿지 않는다(타이머가 멈춘 경우).
set -euo pipefail

[ -f /etc/default/edge-wake ] && . /etc/default/edge-wake
EDGE_URLS=${EDGE_URLS:-}          # 공백으로 구분: "https://duse-edge.onrender.com https://duse-edge-xxx.koyeb.app"
WAKE_MBPS=${WAKE_MBPS:-100}       # 약 38명
HOLD_MIN=${HOLD_MIN:-20}
SHARE=${SHARE:-0.6}               # 깨어 있을 때 보조 서버로 보낼 시청자 비율(나머지는 OCI)
FORCE=${FORCE:-0}
PING_TIMEOUT=${PING_TIMEOUT:-20}
STATE_DIR=/var/lib/edge-wake      # Caddy가 읽는다 (edge-config.json)
TEXTFILE_DIR=/var/lib/node_exporter/textfile
RUN_DIR=/run/edge-wake

IF=$(ip -o -4 route show to default | awk '{print $5}' | head -1)
now=$(date -u +%s)
mkdir -p "$STATE_DIR" "$TEXTFILE_DIR" "$RUN_DIR"
chmod 755 "$STATE_DIR"

# 1. 지난 실행 뒤 송출 속도
tx=$(cat "/sys/class/net/$IF/statistics/tx_bytes")
last_tx=$tx; last_at=$now
[ -f "$RUN_DIR/last" ] && read -r last_tx last_at < "$RUN_DIR/last"
echo "$tx $now" > "$RUN_DIR/last"
elapsed=$((now - last_at))
if [ "$elapsed" -gt 0 ] && [ "$tx" -ge "$last_tx" ]; then
  tx_bits=$(( (tx - last_tx) * 8 / elapsed ))
else
  tx_bits=0   # 첫 실행이거나 재부팅으로 카운터가 줄었다
fi
tx_mbit=$((tx_bits / 1000000))

# 2. 켤지 정하기
hot_at=$(cat "$STATE_DIR/hot_at" 2>/dev/null || echo 0)
if [ "$tx_mbit" -ge "$WAKE_MBPS" ]; then
  hot_at=$now
  echo "$hot_at" > "$STATE_DIR/hot_at"
fi
active=0
reason=off
if [ -z "$EDGE_URLS" ]; then
  reason=no-edges
elif [ "$FORCE" = 1 ]; then
  active=1; reason=force
elif [ "$tx_mbit" -ge "$WAKE_MBPS" ]; then
  active=1; reason=hot
elif [ $((now - hot_at)) -lt $((HOLD_MIN * 60)) ]; then
  active=1; reason=hold
fi

# 3. 켰으면 모두 동시에 핑하고, 200으로 답한 서버만 남긴다
healthy=()
metrics=""
if [ "$active" = 1 ]; then
  tmp=$(mktemp -d)
  i=0
  for url in $EDGE_URLS; do
    ( curl -s -o /dev/null -m "$PING_TIMEOUT" -w '%{http_code} %{time_total}\n' "$url/healthz" > "$tmp/$i" 2>/dev/null \
        || echo "000 $PING_TIMEOUT" > "$tmp/$i" ) &
    i=$((i + 1))
  done
  wait
  i=0
  for url in $EDGE_URLS; do
    read -r code secs < "$tmp/$i" || { code=000; secs=$PING_TIMEOUT; }
    host=${url#https://}; host=${host#http://}; host=${host%%/*}
    up=0
    if [ "$code" = 200 ]; then up=1; healthy+=("$url"); fi
    metrics+="edge_wake_up{edge=\"$host\"} $up"$'\n'"edge_wake_ping_seconds{edge=\"$host\"} $secs"$'\n'
    i=$((i + 1))
  done
  rm -rf "$tmp"
fi

# 4. edge-config (Caddy가 /api/edge-config로 그대로 준다)
edges_json=""
for url in "${healthy[@]}"; do edges_json+="${edges_json:+,}\"$url\""; done
active_json=false
[ "$active" = 1 ] && [ ${#healthy[@]} -gt 0 ] && active_json=true
cat > "$STATE_DIR/edge-config.json.tmp" <<EOF
{"active":$active_json,"share":$SHARE,"edges":[$edges_json],"reason":"$reason","txMbit":$tx_mbit,"updatedAt":$now}
EOF
chmod 644 "$STATE_DIR/edge-config.json.tmp"
mv "$STATE_DIR/edge-config.json.tmp" "$STATE_DIR/edge-config.json"

prev=$(cat "$RUN_DIR/summary" 2>/dev/null || true)
summary="$reason ${#healthy[@]}"
if [ "$summary" != "$prev" ]; then
  echo "보조 서버 $reason: 송출 ${tx_mbit}Mbit/s, 응답한 서버 ${#healthy[@]}개 ${healthy[*]:-}"
  echo "$summary" > "$RUN_DIR/summary"
fi

# 5. 지표 (Grafana)
cat > "$TEXTFILE_DIR/edge_wake.prom.tmp" <<EOF
# HELP edge_wake_active 보조 서버를 켰는지 (1 켬)
# TYPE edge_wake_active gauge
edge_wake_active $active
# HELP edge_wake_healthy 핑에 200으로 답해 edge-config에 넣은 보조 서버 수
# TYPE edge_wake_healthy gauge
edge_wake_healthy ${#healthy[@]}
# HELP edge_wake_tx_bits 판단에 쓴 VM 송출 속도 (bit/s)
# TYPE edge_wake_tx_bits gauge
edge_wake_tx_bits $tx_bits
# HELP edge_wake_threshold_bits 켜는 기준 송출 속도 (bit/s)
# TYPE edge_wake_threshold_bits gauge
edge_wake_threshold_bits $((WAKE_MBPS * 1000000))
# HELP edge_wake_up 보조 서버가 핑에 200으로 답했는지 (켰을 때만 있다)
# TYPE edge_wake_up gauge
# HELP edge_wake_ping_seconds 보조 서버 핑 응답 시간. 잠에서 깨는 중이면 길다
# TYPE edge_wake_ping_seconds gauge
EOF
printf '%s' "$metrics" >> "$TEXTFILE_DIR/edge_wake.prom.tmp"
mv "$TEXTFILE_DIR/edge_wake.prom.tmp" "$TEXTFILE_DIR/edge_wake.prom"
