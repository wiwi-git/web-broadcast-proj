#!/usr/bin/env bash
# VM의 /opt/web-broadcast/.env(권한 600, git에 없음)에서 비밀 값을 읽어 K3s Secret을 만든다. VM에서 실행한다.
#   ssh ubuntu@<VM> 'bash -s' < deploy/k3s/secrets.sh
# .env 항목은 deploy/env.example 참고. 다시 실행하면 값을 덮어쓴다(바꾼 뒤 rollout restart 필요).
#
# - db-credentials: 필수. DB를 처음 만들 때의 비밀번호와 같아야 한다
# - toss-keys:      선택. 두 값이 모두 있을 때만 만든다 (없으면 후원만 막힌다)
# - simulcast:      선택. 두 값이 모두 있을 때만 만든다 (없으면 유튜브 동시 송출만 막힌다)
# - mail:           선택. MAIL_HOST가 있을 때만 만든다 (없으면 인증·재설정 메일 대신 서버 로그에 링크가 남는다)
set -euo pipefail

ENV_FILE=${ENV_FILE:-/opt/web-broadcast/.env}
NAMESPACE=webbroadcast

set -a
# shellcheck disable=SC1090
source "$ENV_FILE"
set +a

apply_secret() {
  local name=$1; shift
  kubectl -n "$NAMESPACE" create secret generic "$name" "$@" --dry-run=client -o yaml | kubectl apply -f -
}

kubectl get namespace "$NAMESPACE" >/dev/null 2>&1 || kubectl create namespace "$NAMESPACE"

apply_secret db-credentials \
  --from-literal=DB_USERNAME=webbroadcast \
  --from-literal=DB_PASSWORD="${DB_PASSWORD:?DB_PASSWORD가 .env에 없습니다}"

if [[ -n "${TOSS_CLIENT_KEY:-}" && -n "${TOSS_SECRET_KEY:-}" ]]; then
  apply_secret toss-keys \
    --from-literal=TOSS_CLIENT_KEY="$TOSS_CLIENT_KEY" --from-literal=TOSS_SECRET_KEY="$TOSS_SECRET_KEY"
fi

if [[ -n "${SIMULCAST_ENCRYPTION_KEY:-}" && -n "${SIMULCAST_RELAY_SECRET:-}" ]]; then
  apply_secret simulcast \
    --from-literal=SIMULCAST_ENCRYPTION_KEY="$SIMULCAST_ENCRYPTION_KEY" \
    --from-literal=SIMULCAST_RELAY_SECRET="$SIMULCAST_RELAY_SECRET"
fi

if [[ -n "${MAIL_HOST:-}" ]]; then
  apply_secret mail \
    --from-literal=MAIL_HOST="$MAIL_HOST" \
    --from-literal=MAIL_PORT="${MAIL_PORT:-587}" \
    --from-literal=MAIL_USERNAME="${MAIL_USERNAME:-}" \
    --from-literal=MAIL_PASSWORD="${MAIL_PASSWORD:-}" \
    --from-literal=MAIL_FROM="${MAIL_FROM:-Duse Live <no-reply@duse.dev>}"
fi

# APNS_P8_FILE: Apple Developer → Keys에서 받은 AuthKey_XXXX.p8 파일 경로
if [[ -n "${APNS_TEAM_ID:-}" && -n "${APNS_KEY_ID:-}" && -n "${APNS_P8_FILE:-}" ]]; then
  apply_secret apns \
    --from-literal=APNS_TEAM_ID="$APNS_TEAM_ID" \
    --from-literal=APNS_KEY_ID="$APNS_KEY_ID" \
    --from-file=APNS_PRIVATE_KEY="$APNS_P8_FILE"
fi

# FCM_SERVICE_ACCOUNT_FILE: Firebase 콘솔의 서비스 계정에서 받은 비공개 키 JSON 파일 경로
if [[ -n "${FCM_SERVICE_ACCOUNT_FILE:-}" ]]; then
  apply_secret fcm --from-file=FCM_SERVICE_ACCOUNT="$FCM_SERVICE_ACCOUNT_FILE"
fi

kubectl -n "$NAMESPACE" get secrets
