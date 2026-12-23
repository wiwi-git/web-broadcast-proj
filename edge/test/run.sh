#!/usr/bin/env bash
# 보조 서버 이미지를 가짜 원본에 붙여 확인한다: 허용 경로, 캐시 2초, 쿠키 제거, CORS, gzip.
# 사용: edge/test/run.sh   (Docker와 python3 필요)
set -euo pipefail
cd "$(dirname "$0")/.."

ORIGIN_PORT=18999
EDGE_PORT=18998
ID=11111111-2222-3333-4444-555555555555
KO_LIVE=/api/channels/%EB%93%80%EC%8A%A4/live  # 듀스
docker build -q -t duse-edge:test . >/dev/null

python3 test/mock_origin.py "$ORIGIN_PORT" &
mock=$!
cid=""
cleanup() { kill "$mock" 2>/dev/null || true; [ -n "$cid" ] && docker rm -f "$cid" >/dev/null 2>&1 || true; }
trap cleanup EXIT

cid=$(docker run -d -p "$EDGE_PORT:8080" -e EDGE_NAME=test \
	-e ORIGIN_URL="http://host.docker.internal:$ORIGIN_PORT" -e ORIGIN_HOST=live.duse.dev duse-edge:test)
for _ in $(seq 30); do curl -fs "localhost:$EDGE_PORT/healthz" >/dev/null && break; sleep 0.3; done

base="http://localhost:$EDGE_PORT"
fail=0
check() { # 이름, 기대, 실제
	if [ "$2" = "$3" ]; then echo "ok   $1"; else echo "FAIL $1: 기대 '$2', 실제 '$3'"; fail=1; fi
}
header() { curl -s -o /dev/null -D - "${@:2}" | tr -d '\r' | awk -v h="$1" 'tolower($1)==tolower(h)":" {sub(/^[^:]*: /,""); print}'; }
code() { curl -s -o /dev/null -w '%{http_code}' "$@"; }

check "healthz" 200 "$(code "$base/healthz")"
check "라이브 상태 허용" 200 "$(code "$base/api/channels/duse/live")"
check "라이브 상태 허용 (한글 닉네임)" 200 "$(code "$base$KO_LIVE")"
check "댓글 허용" 200 "$(code "$base/api/broadcasts/$ID/comments")"
check "후원 허용" 200 "$(code "$base/api/broadcasts/$ID/donations")"
check "다른 경로 막음" 404 "$(code "$base/api/auth/me")"
check "방송 목록 막음" 404 "$(code "$base/api/broadcasts")"
check "방송 하나 막음" 404 "$(code "$base/api/broadcasts/$ID")"
check "채널 막음" 404 "$(code "$base/api/channels/duse")"
check "채널 팔로우 막음" 404 "$(code -X PUT "$base/api/channels/duse/follow")"
check "쓰기 막음" 403 "$(code -X POST "$base/api/broadcasts/$ID/comments")"
check "라이브 상태에 쓰기 막음" 403 "$(code -X POST "$base/api/channels/duse/live")"
check "없는 채널은 원본의 404" 404 "$(code "$base/api/channels/missing/live")"
check "한글 닉네임을 원본에 그대로 전달" "$KO_LIVE" "$(curl -s "$base$KO_LIVE" | python3 -c 'import json,sys; print(json.load(sys.stdin)["path"])')"
check "닉네임이 다르면 캐시도 다름" /api/channels/other/live "$(curl -s "$base/api/channels/other/live" | python3 -c 'import json,sys; print(json.load(sys.stdin)["path"])')"

ID2=22222222-2222-3333-4444-555555555555
check "첫 요청은 MISS" MISS "$(header X-Cache-Status -H 'Cookie: SESSION=abc' -H 'Authorization: Bearer t' -H 'Origin: https://live.duse.dev' "$base/api/broadcasts/$ID2/comments?x=1")"
check "2초 안 두 번째는 HIT (쿼리가 달라도)" HIT "$(header X-Cache-Status "$base/api/broadcasts/$ID2/comments?bust=2")"
sleep 3.1  # nginx 만료 시간은 초 단위라 2초 + 여유
check "2초 지나면 지난 응답을 주며 뒤에서 갱신" STALE "$(header X-Cache-Status "$base/api/broadcasts/$ID2/comments")"
check "Set-Cookie 없음" "" "$(header Set-Cookie "$base/api/broadcasts/$ID/comments")"
check "CORS" "https://live.duse.dev" "$(header Access-Control-Allow-Origin "$base/api/broadcasts/$ID/comments")"
check "브라우저 캐시 금지" "no-store" "$(header Cache-Control "$base/api/broadcasts/$ID/comments")"
check "gzip 그대로 전달" gzip "$(header Content-Encoding -H 'Accept-Encoding: gzip' "$base/api/broadcasts/$ID/comments")"
check "gzip 못 받으면 풀어서" "" "$(header Content-Encoding "$base/api/broadcasts/$ID/comments")"

# 동시 50개 요청에도 원본에는 한 번만
before=$(curl -s "localhost:$ORIGIN_PORT/__hits" | python3 -c 'import json,sys; print(len(json.load(sys.stdin)))')
ID3=33333333-2222-3333-4444-555555555555
pids=()
for _ in $(seq 50); do curl -s -o /dev/null "$base/api/broadcasts/$ID3/donations" & pids+=($!); done
wait "${pids[@]}"
after=$(curl -s "localhost:$ORIGIN_PORT/__hits" | python3 -c 'import json,sys; print(len(json.load(sys.stdin)))')
check "동시 50개 → 원본 1번" 1 "$((after - before))"

leaked=$(curl -s "localhost:$ORIGIN_PORT/__hits" | python3 -c '
import json,sys
hits=json.load(sys.stdin)
print(sum(1 for h in hits if h["cookie"] or h["authorization"] or h["origin"]))')
check "원본에 쿠키·인증·Origin 안 보냄" 0 "$leaked"

exit $fail
