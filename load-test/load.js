// 서버에 부하를 걸어 HPA가 Pod를 늘리게 하고, 그동안 상태가 유지되는지 확인한다.
// 실행: load-test/run.sh  (k6를 Docker로 돌린다. BASE_URL로 대상 주소를 바꿀 수 있다)
//
// - 가상 사용자마다 로그인(bcrypt라 CPU를 많이 쓴다)과 목록 조회를 반복한다.
// - setup에서 만든 회원의 세션 쿠키 하나로 매번 /api/auth/me, 방송, 댓글을 조회한다.
//   요청이 어느 Pod로 가든, Pod가 늘거나 줄어도 같은 결과가 나와야 한다.
import http from 'k6/http';
import { check, sleep } from 'k6';

const BASE = __ENV.BASE_URL || 'http://localhost:8180';
const PASSWORD = 'password1';
// 가상 사용자 수와 유지 시간. 로컬(CPU 10개)은 30명, OCI VM(2 OCPU)은 20명으로 돌렸다
const VUS = Number(__ENV.VUS || 30);
const HOLD = __ENV.HOLD || '3m';

export const options = {
  stages: [
    { duration: '30s', target: VUS }, // 부하 올리기
    { duration: HOLD, target: VUS },  // 유지: 서버 Pod가 늘어난다
    { duration: '20s', target: 0 },   // 멈추기: 축소 안정화 시간(로컬 1분, OCI 5분)이 지나면 Pod가 줄어든다
  ],
  thresholds: {
    // 스케일이 바뀌는 동안에도 상태 확인은 모두 통과해야 한다
    'checks{kind:state}': ['rate>0.99'],
    http_req_failed: ['rate<0.02'],
  },
};

function xsrf(jar) {
  const cookies = jar.cookiesForURL(BASE);
  return cookies['XSRF-TOKEN'] ? cookies['XSRF-TOKEN'][0] : '';
}

function json(body, token, extra = {}) {
  return {
    headers: { 'Content-Type': 'application/json', 'X-XSRF-TOKEN': token },
    ...extra,
  };
}

/**
 * 회원 하나로 방송과 댓글을 남긴다. 이 세션으로 상태가 유지되는지 확인한다.
 * EMAIL이 있으면 이미 인증된 그 회원으로 로그인한다(OCI 운영: load-test/oci.sh가 DB에 만든다).
 * 없으면 가입한다(로컬: 메일 설정이 없으면 인증 메일 대신 서버 로그에 링크만 남는다).
 */
export function setup() {
  const jar = http.cookieJar();
  const suffix = Date.now().toString(36).slice(-6);
  const email = __ENV.EMAIL || `load${suffix}@example.com`;
  const nickname = __ENV.NICKNAME || `부하${suffix}`;

  http.get(`${BASE}/api/auth/me`);
  if (__ENV.EMAIL) {
    const login = http.post(`${BASE}/api/auth/login`, JSON.stringify({ email, password: PASSWORD }),
      json(null, xsrf(jar)));
    check(login, { 'login 200': (r) => r.status === 200 });
  } else {
    const signup = http.post(`${BASE}/api/auth/signup`,
      JSON.stringify({ email, password: PASSWORD, nickname, agreeTerms: true }), json(null, xsrf(jar)));
    check(signup, { 'signup 201': (r) => r.status === 201 });
  }

  const token = xsrf(jar);
  const broadcast = http.post(`${BASE}/api/broadcasts`, JSON.stringify({ title: `부하 테스트 방송 ${suffix}` }),
    json(null, token));
  check(broadcast, { 'broadcast 201': (r) => r.status === 201 });
  // 응답은 {broadcast, streamKey, whipUrl}
  const broadcastId = broadcast.json('broadcast.id');

  const marker = `스케일 확인용 댓글 ${suffix}`;
  const comment = http.post(`${BASE}/api/broadcasts/${broadcastId}/comments`, JSON.stringify({ body: marker }),
    json(null, token));
  check(comment, { 'comment 201': (r) => r.status === 201 });

  return { email, nickname, broadcastId, marker, session: jar.cookiesForURL(BASE).SESSION[0] };
}

export default function (data) {
  // ① CPU 부하: 로그인 (가상 사용자마다 자기 쿠키 저장소를 쓴다)
  const jar = http.cookieJar();
  http.get(`${BASE}/api/auth/me`);
  http.post(`${BASE}/api/auth/login`, JSON.stringify({ email: data.email, password: PASSWORD }),
    json(null, xsrf(jar), { tags: { name: 'login' } }));
  http.get(`${BASE}/api/broadcasts`, { tags: { name: 'broadcasts' } });
  http.get(`${BASE}/api/videos`, { tags: { name: 'videos' } });

  // ② 상태 확인: setup의 세션 쿠키로 조회 (쿠키 저장소 대신 직접 넣는다)
  const as = { cookies: { SESSION: { value: data.session, replace: true } }, tags: { kind: 'state' } };
  const me = http.get(`${BASE}/api/auth/me`, as);
  check(me, { '로그인 유지': (r) => r.json('user.nickname') === data.nickname }, { kind: 'state' });

  const broadcast = http.get(`${BASE}/api/broadcasts/${data.broadcastId}`, as);
  check(broadcast, { '방송 유지': (r) => r.status === 200 }, { kind: 'state' });

  const comments = http.get(`${BASE}/api/broadcasts/${data.broadcastId}/comments`, as);
  check(comments, { '댓글 유지': (r) => r.status === 200 && r.body.includes(data.marker) }, { kind: 'state' });

  sleep(0.5);
}
