// 시청자 부하: 라이브 방송 하나를 여러 명이 보는 상황을 흉내 낸다.
// 실행: load-test/oci-viewers.sh  (방송을 만들고 송출을 시작한 뒤 이 스크립트를 돌린다)
//
// 가상 사용자 한 명 = 시청 화면(LiveWatchPage)을 열어 둔 사람 한 명.
// - HLS: 약 1초마다 플레이리스트를 다시 받고, 새로 생긴 조각(segment)을 받는다.
//   hls.js는 저지연 조각(part)을 받지만 바이트 수는 같으므로 전체 조각으로 받는다.
// - 3초마다 방송 상태, 댓글, 후원 목록을 조회한다 (useBroadcast, LiveComments, useBroadcastDonations).
// - 일부 시청자는 30초쯤마다 댓글을 쓴다 (테스트 회원 세션 하나를 같이 쓴다).
//
// 시청자가 감당되는지는 segment_late로 본다. 조각 하나를 받는 데 그 조각 길이보다 오래 걸리면
// 재생이 받는 속도를 따라잡아 결국 멈춘다(버퍼링).
import http from 'k6/http';
import { check, sleep } from 'k6';
import { Counter, Rate, Trend } from 'k6/metrics';

const BASE = __ENV.BASE_URL || 'https://live.duse.dev';
const BROADCAST_ID = __ENV.BROADCAST_ID;
const PLAYBACK_URL = __ENV.PLAYBACK_URL; // .../hls/live/<id>/index.m3u8
const SESSION = __ENV.SESSION || '';
const XSRF = __ENV.XSRF || '';
// 단계별 시청자 수. 단계마다 30초 동안 늘리고 STEP_HOLD 동안 유지한다
const STEPS = (__ENV.STEPS || '5,10,15,20,30').split(',').map(Number);
const STEP_HOLD = __ENV.STEP_HOLD || '90s';
const POLL_SECONDS = 3;
const COMMENT_EVERY_SECONDS = 30;
const COMMENTERS = 0.2; // 시청자 중 댓글을 쓰는 비율

const stages = [];
for (const target of STEPS) {
  stages.push({ duration: '30s', target }, { duration: STEP_HOLD, target });
}
stages.push({ duration: '10s', target: 0 });

export const options = {
  // 반복마다 쿠키를 지우지 않는다. MediaMTX hlsSession 쿠키를 시청 내내 유지해야 한다
  noCookiesReset: true,
  scenarios: {
    viewers: { executor: 'ramping-vus', startVUs: 0, stages, gracefulRampDown: '5s' },
  },
  // 실패해도 멈추지 않고 끝까지 단계를 올린다. 결과는 단계별로 따로 본다
  thresholds: {
    segment_late: ['rate<0.05'],
    'http_req_failed{kind:api}': ['rate<0.01'],
  },
};

const segmentMs = new Trend('segment_ms', true);
const segmentLate = new Rate('segment_late');
const hlsBytes = new Counter('hls_bytes');
const playlistMs = new Trend('playlist_ms', true);

// 가상 사용자마다 따로 갖는 상태 (k6는 VU마다 이 모듈을 따로 실행한다)
// 미디어 플레이리스트: 영상 하나와 소리 하나. last는 마지막으로 받은 조각 번호
let playlists = null;
let nextPoll = 0;
let nextComment = 0;
let warned = false;
const commenter = Math.random() < COMMENTERS;

function resolve(base, ref) {
  if (/^https?:\/\//.test(ref)) return ref;
  return base.slice(0, base.lastIndexOf('/') + 1) + ref;
}

/** 미디어 플레이리스트에서 첫 조각 번호와 [{uri, duration}] */
function parseMedia(body) {
  const lines = body.split('\n').map((l) => l.trim());
  let sequence = 0;
  let duration = 0;
  let init = null;
  const segments = [];
  for (const line of lines) {
    if (line.startsWith('#EXT-X-MEDIA-SEQUENCE:')) sequence = Number(line.split(':')[1]);
    else if (line.startsWith('#EXT-X-MAP:')) init = /URI="([^"]+)"/.exec(line)[1];
    else if (line.startsWith('#EXTINF:')) duration = parseFloat(line.slice(8));
    else if (line && !line.startsWith('#')) {
      segments.push({ uri: line, duration });
      duration = 0;
    }
  }
  return { sequence, init, segments };
}

/**
 * 마스터 플레이리스트에서 영상(#EXT-X-STREAM-INF 다음 줄)과 소리(#EXT-X-MEDIA URI) 플레이리스트를 찾는다.
 * MediaMTX는 여기서 hlsSession 쿠키를 주고, 이후 요청에 그 쿠키가 없으면 401(session not found)을 낸다.
 */
function openPlaylists() {
  const master = http.get(PLAYBACK_URL, { tags: { name: 'hls_master', kind: 'hls' } });
  if (!check(master, { 'HLS 재생 목록': (r) => r.status === 200 })) return null;
  const lines = master.body.split('\n').map((l) => l.trim());
  const found = [];
  lines.forEach((line, i) => {
    if (line.startsWith('#EXT-X-STREAM-INF:')) found.push({ kind: 'video', ref: lines[i + 1] });
    const audio = line.startsWith('#EXT-X-MEDIA:TYPE=AUDIO') && /URI="([^"]+)"/.exec(line);
    if (audio) found.push({ kind: 'audio', ref: audio[1] });
  });
  return found.map(({ kind, ref }) => ({ kind, url: resolve(PLAYBACK_URL, ref), last: -1 }));
}

function followPlaylist(playlist) {
  const started = Date.now();
  const response = http.get(playlist.url, { tags: { name: `hls_playlist_${playlist.kind}`, kind: 'hls' } });
  playlistMs.add(Date.now() - started);
  if (response.status !== 200) {
    if (!warned) console.warn(`플레이리스트 ${response.status} ${playlist.url}: ${String(response.body).slice(0, 200)}`);
    warned = true;
    return;
  }
  const { sequence, init, segments } = parseMedia(response.body);

  if (playlist.last < 0) {
    // 처음 들어오면 초기화 조각과 가장 최근 조각부터 받는다
    if (init) fetchBytes(resolve(playlist.url, init), `hls_init_${playlist.kind}`);
    playlist.last = sequence + segments.length - 2;
  }
  segments.forEach((segment, i) => {
    const number = sequence + i;
    if (number <= playlist.last) return;
    const fetched = fetchBytes(resolve(playlist.url, segment.uri), `hls_segment_${playlist.kind}`);
    if (fetched && playlist.kind === 'video' && segment.duration > 0) {
      const ms = fetched.timings.duration;
      segmentMs.add(ms);
      segmentLate.add(ms > segment.duration * 1000);
    }
    playlist.last = number;
  });
}

function watchHls() {
  if (!playlists) playlists = openPlaylists();
  if (playlists) playlists.forEach(followPlaylist);
}

function fetchBytes(url, name) {
  const response = http.get(url, { responseType: 'binary', tags: { name, kind: 'hls' } });
  if (response.status !== 200) return null;
  hlsBytes.add(response.body.byteLength);
  return response;
}

function pollApis(now) {
  if (now < nextPoll) return;
  nextPoll = now + POLL_SECONDS * 1000;
  const api = { tags: { kind: 'api' } };
  const broadcast = http.get(`${BASE}/api/broadcasts/${BROADCAST_ID}`, { tags: { ...api.tags, name: 'broadcast' } });
  check(broadcast, { '방송 중': (r) => r.status === 200 && r.json('status') === 'LIVE' });
  http.get(`${BASE}/api/broadcasts/${BROADCAST_ID}/comments`, { tags: { ...api.tags, name: 'comments' } });
  http.get(`${BASE}/api/broadcasts/${BROADCAST_ID}/donations`, { tags: { ...api.tags, name: 'donations' } });
}

function maybeComment(now) {
  if (!commenter || !SESSION) return;
  if (nextComment === 0) nextComment = now + Math.random() * COMMENT_EVERY_SECONDS * 1000;
  if (now < nextComment) return;
  nextComment = now + COMMENT_EVERY_SECONDS * 1000;
  const response = http.post(`${BASE}/api/broadcasts/${BROADCAST_ID}/comments`,
    JSON.stringify({ body: `시청자 ${__VU} 댓글` }), {
      headers: { 'Content-Type': 'application/json', 'X-XSRF-TOKEN': XSRF },
      cookies: { SESSION: { value: SESSION, replace: true }, 'XSRF-TOKEN': { value: XSRF, replace: true } },
      tags: { kind: 'api', name: 'comment_post' },
    });
  check(response, { '댓글 쓰기': (r) => r.status === 201 });
}

export default function () {
  const now = Date.now();
  watchHls();
  pollApis(now);
  maybeComment(now);
  sleep(1);
}
