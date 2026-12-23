/**
 * 보조 서버(Render·Koyeb)에서 공개 GET을 받는다 (.scratch/scaling/render-koyeb.md).
 *
 * - 시청자가 많을 때만 VM의 edge-wake가 /api/edge-config에 깨어 있는 서버 목록을 싣는다.
 * - 이 화면은 처음 정한 주사위(roll)로 계속 같은 곳을 쓴다. roll < share면 보조 서버, 아니면 OCI.
 * - 보조 서버가 실패하거나 느리면(TIMEOUT_MS) 바로 OCI로 다시 부르고, 그 서버는 BENCH_MS 동안 뺀다.
 * - 쿠키를 보내지 않는다(credentials: 'omit'). 보조 서버의 응답은 늘 "로그인하지 않은 시청자" 기준이라
 *   부르는 쪽이 로그인 시청자의 방송 상태·댓글처럼 사용자마다 다른 요청에는 쓰지 않는다.
 */

interface EdgeConfig {
  active: boolean
  share: number
  edges: string[]
  /** 초 단위 Unix 시각 */
  updatedAt: number
}

const CONFIG_TTL_MS = 60_000
/** 타이머가 멈춰 오래된 목록은 믿지 않는다 */
const CONFIG_MAX_AGE_MS = 5 * 60_000
const TIMEOUT_MS = 1500
const BENCH_MS = 60_000

const roll = Math.random()
const benchedUntil = new Map<string, number>()
let config: EdgeConfig | null = null
let loadedAt = 0
let loading: Promise<void> | null = null

function refreshConfig(): Promise<void> {
  loading ??= fetch('/api/edge-config', { cache: 'no-store' })
    .then((response) => (response.ok ? response.json() : null))
    .then((data: EdgeConfig | null) => {
      config = data
    })
    .catch(() => {
      config = null
    })
    .finally(() => {
      loadedAt = Date.now()
      loading = null
    })
  return loading
}

/** 이번 요청에 쓸 보조 서버. 쓰지 않으면 null */
async function pickEdge(): Promise<string | null> {
  if (Date.now() - loadedAt > CONFIG_TTL_MS) await refreshConfig()
  const c = config
  if (!c?.active || !Array.isArray(c.edges) || c.edges.length === 0) return null
  if (Date.now() - c.updatedAt * 1000 > CONFIG_MAX_AGE_MS) return null
  if (!(roll < c.share)) return null
  const now = Date.now()
  const healthy = c.edges.filter((edge) => (benchedUntil.get(edge) ?? 0) < now)
  if (healthy.length === 0) return null
  return healthy[Math.floor((roll / c.share) * healthy.length)] ?? healthy[0]
}

/**
 * path(같은 출처 경로, 예: /api/broadcasts/…)를 보조 서버에서 받는다.
 * 보조 서버를 쓰지 않거나 실패하면 fromOrigin()으로 OCI에서 받는다.
 */
export async function getViaEdge<T>(path: string, fromOrigin: () => Promise<T>): Promise<T> {
  const edge = await pickEdge()
  if (!edge) return fromOrigin()
  const controller = new AbortController()
  const timer = setTimeout(() => controller.abort(), TIMEOUT_MS)
  try {
    const response = await fetch(edge + path, { credentials: 'omit', signal: controller.signal })
    if (response.ok) return (await response.json()) as T
    // 404는 원본의 답(없는 방송)이다. 서버는 멀쩡하니 빼지 않고, 오류 문구는 아래에서 OCI로 받는다
    if (response.status !== 404) benchedUntil.set(edge, Date.now() + BENCH_MS)
  } catch {
    benchedUntil.set(edge, Date.now() + BENCH_MS)
  } finally {
    clearTimeout(timer)
  }
  return fromOrigin()
}
