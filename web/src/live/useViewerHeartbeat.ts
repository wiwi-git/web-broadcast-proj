import { useEffect } from 'react'
import { sendViewerHeartbeat } from '../api.ts'

/** 서버(BroadcastViewers.HEARTBEAT_INTERVAL)와 같은 간격 */
const HEARTBEAT_INTERVAL_MS = 20_000

/** 이 탭의 시청자 id. 탭마다 한 번 만들고 새로고침해도 같은 값을 쓴다(같은 탭을 두 번 세지 않게) */
function viewerId(): string {
  const key = 'viewer-id'
  let id = sessionStorage.getItem(key)
  if (!id) {
    id = crypto.randomUUID()
    sessionStorage.setItem(key, id)
  }
  return id
}

/**
 * 방송을 보는 동안 시청 인원 하트비트를 보낸다. 탭이 숨어 있으면 보내지 않는다(다른 탭을 보는 사람은 세지 않는다).
 * 실패해도 시청에는 영향이 없으므로 조용히 넘긴다
 */
export function useViewerHeartbeat(broadcastId: string | null, watching: boolean) {
  useEffect(() => {
    if (!broadcastId || !watching) return
    const id = viewerId()
    const beat = () => {
      if (document.visibilityState === 'visible') sendViewerHeartbeat(broadcastId, id).catch(() => {})
    }
    beat()
    const timer = setInterval(beat, HEARTBEAT_INTERVAL_MS)
    document.addEventListener('visibilitychange', beat)
    return () => {
      clearInterval(timer)
      document.removeEventListener('visibilitychange', beat)
    }
  }, [broadcastId, watching])
}

/** 화면에 보이는 시청 인원 글 */
export function viewerCountText(count: number | null | undefined): string | null {
  return count == null ? null : `${count.toLocaleString('ko-KR')}명 시청 중`
}
