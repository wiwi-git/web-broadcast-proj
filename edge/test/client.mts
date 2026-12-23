// 시청 화면의 보조 서버 고르기(web/src/edge.ts)를 가짜 fetch로 확인한다. 사용: node edge/test/client.mts (Node 24+)
const calls: string[] = []
let config: unknown = null
let edgeMode: 'ok' | 'fail' | '404' | 'slow' = 'ok'
Math.random = () => 0.3
;(globalThis as any).fetch = async (url: string, init?: RequestInit) => {
  calls.push(url)
  if (url === '/api/edge-config') return new Response(JSON.stringify(config), { status: config ? 200 : 404 })
  if (edgeMode === 'fail') throw new TypeError('network')
  if (edgeMode === '404') return new Response('{}', { status: 404 })
  if (edgeMode === 'slow') {
    await new Promise((resolve, reject) => {
      const t = setTimeout(resolve, 3000)
      init?.signal?.addEventListener('abort', () => { clearTimeout(t); reject(new Error('abort')) })
    })
  }
  return new Response(JSON.stringify({ from: url }), { status: 200 })
}
const { getViaEdge } = await import('../../web/src/edge.ts')
const origin = async () => ({ from: 'origin' })
let fail = 0
const now = () => Math.floor(Date.now() / 1000)
async function check(name: string, expect: string) {
  const r = (await getViaEdge('/api/broadcasts/x', origin)) as { from: string }
  const ok = r.from === expect
  if (!ok) fail = 1
  console.log(`${ok ? 'ok  ' : 'FAIL'} ${name}: ${r.from}`)
}
// 모듈 상태를 바꾸려면 설정 TTL(60초)이 지나야 하므로 Date.now를 앞으로 민다
let shift = 0
const realNow = Date.now
Date.now = () => realNow() + shift
const nextMinute = () => { shift += 61_000 }

config = null
await check('설정 없음(404) → OCI', 'origin')
nextMinute(); config = { active: false, share: 0.6, edges: ['https://a'], updatedAt: now() }
await check('꺼짐 → OCI', 'origin')
nextMinute(); config = { active: true, share: 0.6, edges: ['https://a', 'https://b'], updatedAt: now() }
await check('켜짐, roll 0.3 < share 0.6 → 두 번째 칸의 b', 'https://b/api/broadcasts/x')
edgeMode = '404'
await check('보조 서버 404 → OCI, 빼지 않음', 'origin')
edgeMode = 'ok'
await check('404 뒤에도 b를 계속 씀', 'https://b/api/broadcasts/x')
edgeMode = 'fail'
await check('b 실패 → OCI', 'origin')
edgeMode = 'ok'
await check('b를 뺐으니 a', 'https://a/api/broadcasts/x')
edgeMode = 'slow'
await check('a가 1.5초 넘김 → OCI', 'origin')
edgeMode = 'ok'
await check('둘 다 빠짐 → OCI', 'origin')
nextMinute()
await check('1분 지나 다시 b', 'https://b/api/broadcasts/x')
nextMinute(); config = { active: true, share: 0.2, edges: ['https://a'], updatedAt: now() }
await check('roll 0.3 ≥ share 0.2 → OCI', 'origin')
nextMinute(); config = { active: true, share: 1, edges: ['https://a'], updatedAt: now() - 600 }
await check('10분 묵은 설정 → OCI', 'origin')
process.exit(fail)
