import { useCallback, useEffect, useLayoutEffect, useRef, useState } from 'react'
import { fetchBroadcastComments, type Comment, type PublicDonation } from '../api.ts'
import { formatRelative, formatWon } from '../format.ts'
import CommentForm from './CommentForm.tsx'
import CommentItem from './CommentItem.tsx'

const POLL_INTERVAL_MS = 3000

interface Props {
  broadcastId: string
  /** 진행 중일 때만 주기적으로 새로 불러온다 */
  active: boolean
  /** 완료된 후원. 댓글 사이에 시간순으로 끼워 강조해 보여 준다 */
  donations: PublicDonation[]
  /**
   * 시청자가 많을 때 보조 서버에서 받아도 되는지(edge.ts). 보조 서버의 응답은 로그인하지 않은 시청자 기준이라
   * 차단 목록이 빠지므로 비로그인 시청자에게만 켠다
   */
  viaEdge?: boolean
}

type Entry = { kind: 'comment'; at: string; comment: Comment } | { kind: 'donation'; at: string; donation: PublicDonation }

/** 댓글과 후원을 시간순으로 섞는다. 둘 다 이미 오래된 순이다 */
function merge(comments: Comment[], donations: PublicDonation[]): Entry[] {
  const entries: Entry[] = [
    ...comments.map((comment): Entry => ({ kind: 'comment', at: comment.createdAt, comment })),
    ...donations.map((donation): Entry => ({ kind: 'donation', at: donation.completedAt, donation })),
  ]
  return entries.sort((a, b) => Date.parse(a.at) - Date.parse(b.at))
}

/**
 * 채팅처럼 최근 100개를 오래된 순으로 보여 주고 새 댓글을 아래에 쌓는다.
 * 실시간 채팅이 아니라 3초마다 다시 불러오는 Comment다.
 */
export default function LiveComments({ broadcastId, active, donations, viaEdge = false }: Props) {
  const [items, setItems] = useState<Comment[] | null>(null)
  const [error, setError] = useState<string | null>(null)
  const listRef = useRef<HTMLUListElement>(null)
  // 사용자가 위로 올려 읽는 중이면 아래로 끌어내리지 않는다
  const stickToBottom = useRef(true)

  const load = useCallback(
    () =>
      fetchBroadcastComments(broadcastId, viaEdge)
        .then((data) => {
          setItems(data)
          setError(null)
        })
        .catch((e: Error) => setError(e.message)),
    [broadcastId, viaEdge],
  )

  useEffect(() => {
    load()
    if (!active) return
    const timer = setInterval(load, POLL_INTERVAL_MS)
    return () => clearInterval(timer)
  }, [load, active])

  useLayoutEffect(() => {
    const list = listRef.current
    if (list && stickToBottom.current) list.scrollTop = list.scrollHeight
  }, [items, donations])

  const entries = items ? merge(items, donations) : null

  return (
    <aside className="live-comments">
      <h2 className="comments-title">댓글</h2>
      <ChatNotice />
      <ul
        ref={listRef}
        className="comment-list live"
        onScroll={(e) => {
          const list = e.currentTarget
          stickToBottom.current = list.scrollHeight - list.scrollTop - list.clientHeight < 40
        }}
      >
        {entries?.length === 0 && <li className="meta comments-empty">아직 댓글이 없습니다.</li>}
        {entries?.map((entry) =>
          entry.kind === 'donation' ? (
            <DonationItem key={entry.donation.id} donation={entry.donation} />
          ) : (
            <CommentItem
              key={entry.comment.id}
              comment={entry.comment}
              onEdited={(edited) => setItems((current) => current!.map((c) => (c.id === edited.id ? edited : c)))}
              onDeleted={(id) => setItems((current) => current!.filter((c) => c.id !== id))}
              onAuthorBlocked={(authorId) =>
                setItems((current) => current!.filter((c) => c.author.id !== authorId))
              }
            />
          ),
        )}
      </ul>
      {error && <p className="hint error">{error}</p>}
      <CommentForm
        compact
        target={{ kind: 'broadcast', id: broadcastId }}
        onWritten={(comment) => {
          stickToBottom.current = true
          setItems((current) => [...(current ?? []), comment])
        }}
      />
    </aside>
  )
}

// 채팅방 안의 주의·제재 안내. 대한민국에서 채팅이 있는 서비스는 이용자 피해를 막는 안내 문구를 채팅방 안에 보여야 한다.
// app/src/components/live.rs의 ChatNotice와 같은 문구다
function ChatNotice() {
  return (
    <p className="chat-notice" role="note">
      음란물·불법촬영물 유포, 성매매 유도, 사기 등 불법행위는 관련 법에 따라 처벌받을 수 있습니다. 계좌번호·연락처 등
      개인정보를 요구하거나 알려 주지 마세요. 위반하는 댓글은 신고해 주세요. 운영자가 확인해 삭제하고 이용을 제한합니다.
    </p>
  )
}

function DonationItem({ donation }: { donation: PublicDonation }) {
  return (
    <li className="comment donation-item">
      <div className="comment-head">
        <span className="comment-author">{donation.donor.nickname}</span>
        <span className="donation-amount">{formatWon(donation.amount)} 후원</span>
        <span className="meta">{formatRelative(donation.completedAt)}</span>
      </div>
      {donation.message && <p className="comment-body">{donation.message}</p>}
    </li>
  )
}
