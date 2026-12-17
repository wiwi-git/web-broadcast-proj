#!/usr/bin/env bash
# 맥(또는 PC)에서 실행해 OCI VM의 K3s에 모니터링(Prometheus, node_exporter, Grafana)을 배포한다.
#   deploy/k3s/monitoring.sh
#
# 1. Grafana 관리자 비밀번호 Secret(monitoring/grafana-admin)이 없으면 VM에서 무작위로 만든다.
#    비밀번호는 맥으로 가져오지 않는다. 보려면:
#      ssh duse 'kubectl -n monitoring get secret grafana-admin -o jsonpath={.data.password} | base64 -d; echo'
# 2. k8s/monitoring을 맥에서 렌더링해 VM의 kubectl로 적용하고 준비될 때까지 기다린다.
#
# Grafana는 https://grafana.duse.dev (deploy/Caddyfile의 grafana.duse.dev 블록을 VM의 /etc/caddy/Caddyfile에 넣어 둔다).
# Prometheus 화면은 밖으로 열지 않는다. 보려면 ssh 터널:
#   ssh -i ~/.ssh/oci_duse -L 9090:127.0.0.1:9090 ubuntu@161.33.218.209  → http://localhost:9090
set -euo pipefail
cd "$(dirname "$0")/../.."

OCI_HOST=${OCI_HOST:-ubuntu@161.33.218.209}
OCI_KEY=${OCI_KEY:-$HOME/.ssh/oci_duse}

remote() { ssh -i "$OCI_KEY" "$OCI_HOST" "$@"; }

echo "▶ Grafana 관리자 비밀번호 Secret"
remote 'kubectl create namespace monitoring --dry-run=client -o yaml | kubectl apply -f - >/dev/null
if kubectl -n monitoring get secret grafana-admin >/dev/null 2>&1; then
  echo "  이미 있음 (그대로 둔다)"
else
  kubectl -n monitoring create secret generic grafana-admin \
    --from-literal=password="$(openssl rand -base64 18 | tr -d "/+=")" >/dev/null
  echo "  새로 만들었다"
fi'

echo "▶ 매니페스트 적용 (k8s/monitoring)"
kubectl kustomize k8s/monitoring | remote 'kubectl apply -f -'

echo "▶ 준비 대기"
remote 'kubectl -n monitoring rollout status daemonset/node-exporter --timeout=180s \
  && kubectl -n monitoring rollout status deployment/prometheus --timeout=300s \
  && kubectl -n monitoring rollout status deployment/grafana --timeout=300s \
  && kubectl -n monitoring get pods,pvc'

echo
echo "확인: https://grafana.duse.dev (관리자 admin)"
