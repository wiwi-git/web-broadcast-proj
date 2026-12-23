#!/usr/bin/env bash
# 보조 서버 깨우기(edge-wake)와 Caddy의 /api/edge-config를 OCI VM에 설치하거나 갱신한다. Mac에서 실행한다.
#   deploy/edge-wake-install.sh
#   EDGE_URLS="https://duse-edge.onrender.com https://duse-edge-xxx.koyeb.app" deploy/edge-wake-install.sh
# EDGE_URLS를 주면 VM의 /etc/default/edge-wake에 그 값을 쓴다. 주지 않으면 있던 설정을 그대로 둔다
# (처음이면 edge-wake.env.example로 만들어서 보조 서버 없이 꺼진 상태로 시작한다).
# Caddyfile은 VM 것을 .bak으로 남기고 바꾼 뒤 validate가 통과할 때만 reload한다.
set -euo pipefail
cd "$(dirname "$0")"
OCI_HOST=${OCI_HOST:-ubuntu@161.33.218.209}
OCI_KEY=${OCI_KEY:-$HOME/.ssh/oci_duse}

files=(edge-wake.sh edge-wake.service edge-wake.timer edge-wake.env.example Caddyfile)
scp -q -i "$OCI_KEY" "${files[@]}" "$OCI_HOST:/tmp/"
# ssh는 인자를 공백으로 이어 원격 셸에 넘긴다. 주소가 여러 개여도 한 값으로 가게 %q로 감싼다
ssh -i "$OCI_KEY" "$OCI_HOST" "EDGE_URLS=$(printf %q "${EDGE_URLS:-}")" 'bash -s' <<'REMOTE'
set -euo pipefail
cd /tmp
sudo install -m 0755 edge-wake.sh /usr/local/sbin/
sudo install -m 0644 edge-wake.service edge-wake.timer /etc/systemd/system/
[ -f /etc/default/edge-wake ] || sudo install -m 0644 edge-wake.env.example /etc/default/edge-wake
if [ -n "$EDGE_URLS" ]; then
  sudo sed -i "s|^EDGE_URLS=.*|EDGE_URLS=\"$EDGE_URLS\"|" /etc/default/edge-wake
fi

sudo systemctl daemon-reload
sudo systemctl enable --now edge-wake.timer
sudo systemctl start edge-wake.service

sudo cp /etc/caddy/Caddyfile /etc/caddy/Caddyfile.bak
sudo install -m 0644 Caddyfile /etc/caddy/Caddyfile
if sudo caddy validate --config /etc/caddy/Caddyfile --adapter caddyfile >/dev/null 2>&1; then
  sudo systemctl reload caddy
else
  echo "Caddyfile 검사 실패, 이전 파일로 되돌림" >&2
  sudo cp /etc/caddy/Caddyfile.bak /etc/caddy/Caddyfile
  exit 1
fi
rm -f edge-wake.sh edge-wake.service edge-wake.timer edge-wake.env.example Caddyfile

grep -v '^#' /etc/default/edge-wake | grep .
sudo journalctl -u edge-wake.service -n 3 --no-pager -o cat
echo "edge-config: $(cat /var/lib/edge-wake/edge-config.json)"
REMOTE
echo "밖에서: $(curl -s https://live.duse.dev/api/edge-config)"
