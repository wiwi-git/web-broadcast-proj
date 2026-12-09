import { useState } from 'react'
import { Link, useLocation } from 'react-router'
import { blockUser } from '../api.ts'
import { loginPath, useAuth } from '../auth/useAuth.ts'

interface Props {
  userId: string
  nickname: string
  /** 차단에 성공하면 부른다. 화면에서 그 회원의 콘텐츠를 바로 뺀다 */
  onBlocked(userId: string): void
  className?: string
}

/**
 * 다른 회원을 차단한다. 한 번 더 묻고 차단한다.
 * 차단하면 그 회원의 방송·동영상·댓글이 내게 보이지 않고, 그 회원은 내 방송·동영상에 댓글을 쓸 수 없다.
 * 내 것에는 보이지 않고, 로그인하지 않았으면 로그인 화면으로 보낸다.
 */
export default function BlockButton({ userId, nickname, onBlocked, className = 'link-button' }: Props) {
  const { me } = useAuth()
  const location = useLocation()
  const [asking, setAsking] = useState(false)
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState<string | null>(null)

  if (me?.id === userId) return null
  if (!me) {
    return (
      <Link className={className} to={loginPath(location.pathname + location.search)}>
        차단
      </Link>
    )
  }
  if (!asking) {
    return (
      <button type="button" className={className} onClick={() => setAsking(true)}>
        차단
      </button>
    )
  }

  async function handleBlock() {
    setBusy(true)
    setError(null)
    try {
      await blockUser(userId)
      setAsking(false)
      onBlocked(userId)
    } catch (e) {
      setError((e as Error).message)
    } finally {
      setBusy(false)
    }
  }

  return (
    <span className="confirm-inline block-confirm" role="group" aria-label={`${nickname}님 차단`}>
      <span className="confirm-message">
        {nickname}님을 차단할까요? 이 회원의 방송·동영상·댓글이 보이지 않고, 이 회원은 내 방송과 동영상에 댓글을 쓸 수
        없습니다. 내 계정에서 언제든 풀 수 있습니다.
      </span>
      <button type="button" className="button small danger" disabled={busy} onClick={handleBlock}>
        차단
      </button>
      <button type="button" className="button small" onClick={() => setAsking(false)} autoFocus>
        취소
      </button>
      {error && <span className="hint error">{error}</span>}
    </span>
  )
}
