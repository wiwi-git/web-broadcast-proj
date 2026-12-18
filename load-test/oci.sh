#!/usr/bin/env bash
# OCI 운영(live.duse.dev)에 API 부하 테스트를 돌린다.
#   VUS=20 HOLD=3m load-test/oci.sh
#
# 1. 이메일 인증이 끝난 테스트 회원을 DB에 직접 만든다 (oci-lib.sh).
# 2. k6(load.js)가 그 회원으로 로그인해 방송과 댓글을 만들고 부하를 건다.
# 3. 끝나면(실패해도) cleanup.sql로 테스트 회원과 방송·댓글·세션을 지운다.
#
# 진행 중에는 https://grafana.duse.dev/d/duse-overview 에서 TPS, p95, CPU를 같이 본다.
# 시청자(HLS) 부하는 oci-viewers.sh로 따로 건다.
set -euo pipefail
cd "$(dirname "$0")"
source ./oci-lib.sh

trap delete_load_users EXIT
create_load_user

echo "▶ k6 시작 $(date '+%H:%M:%S')"
docker run --rm -i \
  -e BASE_URL="$BASE_URL" \
  -e EMAIL="$email" -e NICKNAME="$nickname" \
  -e VUS="${VUS:-20}" -e HOLD="${HOLD:-3m}" \
  -v "$PWD":/scripts:ro \
  grafana/k6:0.54.0 run /scripts/load.js
echo "▶ k6 끝 $(date '+%H:%M:%S')"
