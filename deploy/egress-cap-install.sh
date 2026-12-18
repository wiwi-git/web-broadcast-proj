#!/usr/bin/env bash
# 송출 제한(egress-cap)과 단계 조절(egress-tier)을 OCI VM에 설치하거나 갱신한다. Mac에서 실행한다.
#   deploy/egress-cap-install.sh
#   SEED_BYTES=123000000000 deploy/egress-cap-install.sh   (처음 설치 때 이번 달 이미 쓴 송출량, OCI 콘솔 값)
# SEED_BYTES가 없으면 처음 설치 때 지금 tx 카운터(마지막 부팅 이후 송출량)를 이번 달 사용량으로 잡는다.
# 설정을 바꾸려면 VM의 /etc/default/egress-cap 에 BUDGET_BYTES, PACE_FACTOR, STEPS_MBIT를 쓴다.
set -euo pipefail
cd "$(dirname "$0")"
OCI_HOST=${OCI_HOST:-ubuntu@161.33.218.209}
OCI_KEY=${OCI_KEY:-$HOME/.ssh/oci_duse}

scp -q -i "$OCI_KEY" egress-cap.sh egress-tier.sh egress-cap.service egress-tier.service egress-tier.timer "$OCI_HOST:/tmp/"
ssh -i "$OCI_KEY" "$OCI_HOST" SEED_BYTES="${SEED_BYTES:-}" 'bash -s' <<'REMOTE'
set -euo pipefail
cd /tmp
sudo install -m 0755 egress-cap.sh egress-tier.sh /usr/local/sbin/
sudo install -m 0644 egress-cap.service egress-tier.service egress-tier.timer /etc/systemd/system/
rm -f egress-cap.sh egress-tier.sh egress-cap.service egress-tier.service egress-tier.timer

month=$(date -u +%Y-%m)
if [ ! -f "/var/lib/egress-cap/$month" ]; then
  IF=$(ip -o -4 route show to default | awk '{print $5}' | head -1)
  tx=$(cat "/sys/class/net/$IF/statistics/tx_bytes")
  sudo mkdir -p /var/lib/egress-cap
  echo "${SEED_BYTES:-$tx}" | sudo tee "/var/lib/egress-cap/$month" > /dev/null
  echo "$tx" | sudo tee /var/lib/egress-cap/last_tx > /dev/null
  echo "이번 달 사용량 시작값: ${SEED_BYTES:-$tx} 바이트"
fi

sudo systemctl daemon-reload
sudo systemctl enable --now egress-tier.timer
sudo systemctl start egress-tier.service
sudo journalctl -u egress-tier.service -n 3 --no-pager -o cat
tc class show dev "$(ip -o -4 route show to default | awk '{print $5}' | head -1)" | grep 1:10
cat /var/lib/node_exporter/textfile/egress_cap.prom | grep -v '^#'
REMOTE
