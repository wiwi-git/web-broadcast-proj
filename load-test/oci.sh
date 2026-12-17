#!/usr/bin/env bash
# OCI 운영(live.duse.dev)에 부하 테스트를 돌린다.
#   VUS=20 HOLD=3m load-test/oci.sh
#
# 가입 API를 쓰지 않는다. 가입하면 실제 인증 메일이 나가고(존재하지 않는 주소라 반송),
# 인증 전에는 방송·댓글을 만들 수 없어서다. 대신:
# 1. 이메일 인증이 끝난 테스트 회원(load + 6자 @example.com, 닉네임 부하 + 같은 6자)을 DB에 직접 만든다.
# 2. k6(load.js)가 그 회원으로 로그인해 방송과 댓글을 만들고 부하를 건다.
# 3. 끝나면(실패해도) cleanup.sql로 테스트 회원과 방송·댓글·세션을 지운다.
#
# 진행 중에는 https://grafana.duse.dev/d/duse-overview 에서 TPS, p95, CPU를 같이 본다.
set -euo pipefail
cd "$(dirname "$0")"

OCI_HOST=${OCI_HOST:-ubuntu@161.33.218.209}
OCI_KEY=${OCI_KEY:-$HOME/.ssh/oci_duse}
PASSWORD=password1

psql_remote() {
  ssh -i "$OCI_KEY" "$OCI_HOST" \
    'kubectl -n webbroadcast exec -i deploy/postgres -- psql -q -v ON_ERROR_STOP=1 -U webbroadcast -d webbroadcast'
}

suffix=$(openssl rand -hex 3)
email="load${suffix}@example.com"
nickname="부하${suffix}"
# Spring BCryptPasswordEncoder와 같은 $2a$10$ 형식 (htpasswd는 $2y$로 내지만 알고리즘이 같다)
hash=$(htpasswd -bnBC 10 "" "$PASSWORD" | tr -d ':\n' | sed 's/^\$2y/$2a/')

trap 'echo "▶ 테스트 회원 지우기"; psql_remote < cleanup.sql' EXIT

echo "▶ 테스트 회원 만들기: $email"
psql_remote <<SQL
insert into app_user (id, email, password_hash, nickname, channel_name, created_at, role,
                      terms_agreed_at, terms_version, email_verified_at)
values (gen_random_uuid(), '$email', '$hash', '$nickname', '$nickname', now(), 'USER',
        now(), 'load-test', now());
SQL

echo "▶ k6 시작 $(date '+%H:%M:%S')"
docker run --rm -i \
  -e BASE_URL=https://live.duse.dev \
  -e EMAIL="$email" -e NICKNAME="$nickname" \
  -e VUS="${VUS:-20}" -e HOLD="${HOLD:-3m}" \
  -v "$PWD":/scripts:ro \
  grafana/k6:0.54.0 run /scripts/load.js
echo "▶ k6 끝 $(date '+%H:%M:%S')"
