import { useEffect, useRef, useState } from 'react'
import { ApiError, fetchChannelLive, type ChannelLive } from '../api.ts'

const POLL_INTERVAL_MS = 3000

/**
 * 계정의 라이브 주소(/live/@닉네임)를 주기적으로 다시 읽는다. 오프라인이어도 계속 읽어서
 * 방송을 켜면 같은 화면에서 바로 재생된다. 서버는 미디어 서버 상태를 2초마다 반영한다(ADR-0002)
 *
 * viaEdge: 시청자가 많을 때 보조 서버에서 받는다(edge.ts). 방송자 본인과 차단한 회원은 응답이 달라서 비로그인일 때만 켠다
 */
export function useChannelLive(nickname: string | null, viaEdge = false) {
  const [loaded, setLoaded] = useState<ChannelLive | null>(null)
  const [error, setError] = useState<string | null>(null)
  // 로그인 확인이 끝나 값이 바뀌어도 다시 시작하지 않고 다음 조회부터 따른다
  const edge = useRef(viaEdge)
  useEffect(() => {
    edge.current = viaEdge
  }, [viaEdge])

  useEffect(() => {
    if (!nickname) return
    let cancelled = false
    let timer: ReturnType<typeof setTimeout> | undefined

    async function load() {
      try {
        const data = await fetchChannelLive(nickname!, edge.current)
        if (cancelled) return
        setLoaded(data)
        setError(null)
        timer = setTimeout(load, POLL_INTERVAL_MS)
      } catch (e) {
        if (cancelled) return
        if (e instanceof ApiError && e.status === 404) setError('채널을 찾을 수 없습니다.')
        else {
          setError((e as Error).message)
          timer = setTimeout(load, POLL_INTERVAL_MS)
        }
      }
    }

    load()
    return () => {
      cancelled = true
      clearTimeout(timer)
    }
  }, [nickname])

  // 다른 채널로 이동한 직후에는 이전 채널을 보여주지 않는다
  return { live: loaded?.owner.nickname === nickname ? loaded : null, error }
}
