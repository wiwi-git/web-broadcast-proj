#!/bin/bash
# 이번 달 송출량을 기록하고, 남은 예산에 맞춰 송출 제한(egress-cap.sh가 만든 tc 클래스 1:10)을 단계별로 바꾼다.
# egress-tier.timer가 1분마다, egress-cap.service가 부팅 때 한 번 실행한다.
# 설치: deploy/egress-cap-install.sh
#
# 제한 = 남은 예산 ÷ 남은 시간 × PACE_FACTOR 를 STEPS_MBIT 중 그보다 작은 가장 큰 값으로 내린다.
# 그 속도로 계속 꽉 채워도 남은 예산이 남은 시간보다 빨리 줄지 않아서(많이 쓸수록 제한이 같이 내려간다)
# 한 달 합계가 BUDGET_BYTES를 넘지 않는다. 가장 작은 단계보다 내려가야 할 때만 그 단계를 쓴다(여유 0.2TB).
#
# 기록: /var/lib/egress-cap/<UTC 연-월> 에 그달 송출 바이트, /var/lib/egress-cap/last_tx 에 마지막 카운터 값.
# 재부팅하면 카운터가 0부터 다시 시작하므로 카운터가 줄었으면 그 값 전체를 새 송출로 더한다.
# 지표: node_exporter textfile(/var/lib/node_exporter/textfile/egress_cap.prom)로 Grafana에 보낸다.
set -euo pipefail

[ -f /etc/default/egress-cap ] && . /etc/default/egress-cap
BUDGET_BYTES=${BUDGET_BYTES:-9800000000000}   # OCI 무료 송출 월 10TB에서 0.2TB 여유
PACE_FACTOR=${PACE_FACTOR:-4}
STEPS_MBIT=${STEPS_MBIT:-"300 200 100 50 29 10 5 2"}
STATE_DIR=/var/lib/egress-cap
TEXTFILE_DIR=/var/lib/node_exporter/textfile
RUN_DIR=/run/egress-cap

IF=$(ip -o -4 route show to default | awk '{print $5}' | head -1)
month=$(date -u +%Y-%m)
now=$(date -u +%s)
month_end=$(date -u -d "$(date -u +%Y-%m-01) +1 month" +%s)
left=$((month_end - now))
mkdir -p "$STATE_DIR" "$TEXTFILE_DIR" "$RUN_DIR"

# 1. 송출량 기록
tx=$(cat "/sys/class/net/$IF/statistics/tx_bytes")
last=$(cat "$STATE_DIR/last_tx" 2>/dev/null || echo "$tx")
if [ "$tx" -ge "$last" ]; then delta=$((tx - last)); else delta=$tx; fi
used=$(( $(cat "$STATE_DIR/$month" 2>/dev/null || echo 0) + delta ))
echo "$used" > "$STATE_DIR/$month.tmp" && mv "$STATE_DIR/$month.tmp" "$STATE_DIR/$month"
echo "$tx" > "$STATE_DIR/last_tx.tmp" && mv "$STATE_DIR/last_tx.tmp" "$STATE_DIR/last_tx"

# 2. 단계 고르기
remaining=$((BUDGET_BYTES - used))
[ "$remaining" -lt 0 ] && remaining=0
pace_bits=$((remaining * 8 / left))
target_mbit=$((pace_bits * PACE_FACTOR / 1000000))
rate=""
for step in $STEPS_MBIT; do
  if [ "$step" -le "$target_mbit" ]; then rate=$step; break; fi
  rate=$step   # 끝까지 못 찾으면 가장 작은 단계
done

# 3. 바뀌었을 때만 적용 (/run은 부팅 때 비므로 부팅 직후에는 늘 적용한다)
if [ "$(cat "$RUN_DIR/rate" 2>/dev/null)" != "$rate" ]; then
  # burst를 그대로 두면 처음 만든 값(1600b)이 남아 빠른 단계에서 제 속도가 안 난다. 10ms 분량으로 맞춘다
  burst=$((rate * 1250))b
  if tc class change dev "$IF" parent 1: classid 1:10 htb rate "${rate}mbit" ceil "${rate}mbit" \
      burst "$burst" cburst "$burst"; then
    echo "$rate" > "$RUN_DIR/rate"
    echo "송출 제한 ${rate}Mbit/s (이번 달 $((used / 1000000000))GB, 계산값 ${target_mbit}Mbit/s)"
  fi
fi

# 4. 지표
cat > "$TEXTFILE_DIR/egress_cap.prom.tmp" <<EOF
# HELP egress_cap_month_bytes 이번 달(UTC) 송출 바이트
# TYPE egress_cap_month_bytes gauge
egress_cap_month_bytes $used
# HELP egress_cap_budget_bytes 한 달 송출 예산
# TYPE egress_cap_budget_bytes gauge
egress_cap_budget_bytes $BUDGET_BYTES
# HELP egress_cap_rate_bits 지금 송출 제한 (bit/s)
# TYPE egress_cap_rate_bits gauge
egress_cap_rate_bits $(( $(cat "$RUN_DIR/rate" 2>/dev/null || echo "$rate") * 1000000 ))
# HELP egress_cap_target_bits 남은 예산 ÷ 남은 시간 × PACE_FACTOR (bit/s)
# TYPE egress_cap_target_bits gauge
egress_cap_target_bits $((pace_bits * PACE_FACTOR))
EOF
mv "$TEXTFILE_DIR/egress_cap.prom.tmp" "$TEXTFILE_DIR/egress_cap.prom"
