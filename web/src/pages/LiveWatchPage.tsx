import { useEffect, useState, type FormEvent } from 'react'
import { Link, useNavigate, useParams } from 'react-router'
import {
  ApiError,
  BROADCAST_TITLE_MAX_LENGTH,
  channelPath,
  deleteBroadcast,
  endBroadcast,
  fetchBroadcast,
  livePath,
  renameBroadcast,
  type Broadcast,
  type UserSummary,
} from '../api.ts'
import { loginPath, useAuth } from '../auth/useAuth.ts'
import ConfirmButton from '../components/ConfirmButton.tsx'
import DonationAlert from '../components/DonationAlert.tsx'
import HlsPlayer from '../components/HlsPlayer.tsx'
import LiveComments from '../components/LiveComments.tsx'
import BlockButton from '../components/BlockButton.tsx'
import ReportButton from '../components/ReportButton.tsx'
import { ChannelLink } from '../components/ContentCards.tsx'
import { formatDate } from '../format.ts'
import { useChannelLive } from '../live/useChannelLive.ts'
import { useBroadcastDonations } from '../live/useBroadcastDonations.ts'
import { useElapsed } from '../live/useElapsed.ts'
import { useViewerHeartbeat, viewerCountText } from '../live/useViewerHeartbeat.ts'

/**
 * 라이브 시청 화면. 주소는 계정마다 하나(/live/@닉네임)이고, 그 계정이 지금 하는 방송을 보여 준다.
 * 방송하지 않을 때는 오프라인 안내를 보여 주고, 방송을 켜면 같은 화면에서 바로 재생된다.
 * /live/{방송 id}는 그 방송을 한 계정의 주소로 옮긴다(후원 기록·운영자 화면·앱 결제 뒤 돌아오기 등이 방송 id로 연다)
 */
export default function LiveWatchPage() {
  const { key = '' } = useParams()
  if (key.startsWith('@')) return <ChannelLiveView nickname={key.slice(1)} />
  return <BroadcastIdRedirect id={key} />
}

function BroadcastIdRedirect({ id }: { id: string }) {
  const navigate = useNavigate()
  const [error, setError] = useState<string | null>(null)

  useEffect(() => {
    let cancelled = false
    fetchBroadcast(id)
      .then((b) => {
        if (!cancelled) navigate(livePath(b.owner.nickname), { replace: true })
      })
      .catch((e: Error) => {
        if (!cancelled) setError(e instanceof ApiError && e.status === 404 ? '방송을 찾을 수 없습니다.' : e.message)
      })
    return () => {
      cancelled = true
    }
  }, [id, navigate])

  return <p className={error ? 'notice error' : 'notice'}>{error ?? '불러오는 중…'}</p>
}

function ChannelLiveView({ nickname }: { nickname: string }) {
  const { me, ready } = useAuth()
  // 로그인 확인 전에는 OCI에서 받는다
  const { live, error } = useChannelLive(nickname, ready && !me)

  if (!live) return <p className={error ? 'notice error' : 'notice'}>{error ?? '불러오는 중…'}</p>
  if (live.blocked) {
    return (
      <p className="notice">
        차단한 회원의 방송입니다. <Link to="/account">내 계정</Link>에서 차단을 풀 수 있습니다.
      </p>
    )
  }
  if (!live.broadcast) return <OfflineView owner={live.owner} lastEndedAt={live.lastEndedAt} />
  return <BroadcastView polled={live.broadcast} />
}

/** 방송하지 않을 때. 방송을 켜면 useChannelLive가 다시 읽어 BroadcastView로 바뀐다 */
function OfflineView({ owner, lastEndedAt }: { owner: UserSummary; lastEndedAt: string | null }) {
  return (
    <div className="live-layout">
      <article className="live-main">
        <div className="stage">
          <div className="player-placeholder">
            <p>지금은 방송 중이 아닙니다.</p>
            {lastEndedAt && <p className="meta">마지막 방송 {formatDate(lastEndedAt)} 종료</p>}
          </div>
        </div>
        <div className="title-row">
          <h1 className="video-title">{owner.channelName}</h1>
        </div>
        <p className="meta">
          <ChannelLink owner={owner} /> · 방송을 시작하면 이 화면에서 바로 재생됩니다.{' '}
          <Link to={channelPath(owner.nickname)}>채널에서 팔로우</Link>하면 방송 시작 알림을 받을 수 있습니다(앱).
        </p>
      </article>
    </div>
  )
}

function BroadcastView({ polled }: { polled: Broadcast }) {
  const { me, ready } = useAuth()
  const navigate = useNavigate()
  // Owner가 방금 바꾼 제목을 다음 조회 전까지 보여 준다
  const [renamed, setRenamed] = useState<Broadcast | null>(null)
  const broadcast = renamed && renamed.id === polled.id && renamed.status === polled.status ? renamed : polled
  const elapsed = useElapsed(broadcast.status === 'LIVE' ? broadcast.startedAt : null)
  // 방송자 본인이 자기 방송을 열어 봐도 시청자로 세지 않는다
  useViewerHeartbeat(broadcast.id, broadcast.status === 'LIVE' && me?.id !== broadcast.owner.id)
  // 시청자가 많을 때 후원과 비로그인 시청자의 댓글은 보조 서버에서 받는다(edge.ts)
  const { donations, alert, dismissAlert } = useBroadcastDonations(broadcast.id, broadcast.status !== 'ENDED', true)

  return (
    <div className="live-layout">
      <article className="live-main">
        <div className="stage">
        {broadcast.status === 'LIVE' && broadcast.playbackUrl ? (
          <HlsPlayer src={broadcast.playbackUrl} webrtcUrl={broadcast.webrtcUrl ?? undefined} autoPlay />
        ) : (
          <div className="player-placeholder">
            <div className="spinner" />
            <p>방송 준비 중입니다.</p>
          </div>
        )}
        {alert && broadcast.status === 'LIVE' && <DonationAlert key={alert.id} donation={alert} onDone={dismissAlert} />}
        </div>

        <div className="title-row">
          <h1 className="video-title">{broadcast.title}</h1>
          {broadcast.status === 'LIVE' && me?.id !== broadcast.owner.id && (
            <Link
              to={me ? `/live/${broadcast.id}/donate` : loginPath(`/live/${broadcast.id}/donate`)}
              className="button primary"
            >
              후원하기
            </Link>
          )}
        </div>
        <p className="meta">
          <ChannelLink owner={broadcast.owner} />
          {broadcast.status === 'LIVE' && (
            <>
              {' · '}
              <span className="badge live inline">LIVE</span> {elapsed} 방송 중
              {viewerCountText(broadcast.viewerCount) && ` · ${viewerCountText(broadcast.viewerCount)}`}
            </>
          )}
        </p>
        <div className="report-row">
          <ReportButton targetType="BROADCAST" targetId={broadcast.id} ownerId={broadcast.owner.id} />
          <BlockButton
            userId={broadcast.owner.id}
            nickname={broadcast.owner.nickname}
            onBlocked={() => navigate('/', { replace: true })}
          />
        </div>

        {me?.id === broadcast.owner.id && <OwnerControls broadcast={broadcast} onRenamed={setRenamed} />}
      </article>

      <LiveComments key={broadcast.id} broadcastId={broadcast.id} active donations={donations} viaEdge={ready && !me} />
    </div>
  )
}

/** Owner에게만 보인다. 서버도 Owner인지 다시 확인한다. */
function OwnerControls({ broadcast, onRenamed }: { broadcast: Broadcast; onRenamed(b: Broadcast): void }) {
  const navigate = useNavigate()
  const [editing, setEditing] = useState(false)
  const [title, setTitle] = useState(broadcast.title)
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState<string | null>(null)

  async function run(action: () => Promise<void>) {
    setBusy(true)
    setError(null)
    try {
      await action()
    } catch (e) {
      setError((e as Error).message)
    } finally {
      setBusy(false)
    }
  }

  async function handleRename(event: FormEvent) {
    event.preventDefault()
    await run(async () => {
      onRenamed(await renameBroadcast(broadcast.id, title.trim()))
      setEditing(false)
    })
  }

  return (
    <div className="owner-panel">
      {editing ? (
        <form className="owner-actions" onSubmit={handleRename}>
          <input
            type="text"
            className="text-input"
            maxLength={BROADCAST_TITLE_MAX_LENGTH}
            value={title}
            onChange={(e) => setTitle(e.target.value)}
            autoFocus
          />
          <button type="button" className="button small" onClick={() => setEditing(false)}>
            취소
          </button>
          <button type="submit" className="button primary small" disabled={busy || !title.trim()}>
            저장
          </button>
        </form>
      ) : (
        <div className="owner-actions">
          <button
            type="button"
            className="button small"
            onClick={() => {
              setTitle(broadcast.title)
              setEditing(true)
            }}
          >
            제목 수정
          </button>
          {broadcast.status !== 'ENDED' && (
            <ConfirmButton
              className="button small"
              disabled={busy}
              message="방송을 종료할까요?"
              confirmLabel="종료"
              onConfirm={() => run(() => endBroadcast(broadcast.id))}
            >
              방송 종료
            </ConfirmButton>
          )}
          <ConfirmButton
            className="button small danger"
            disabled={busy}
            message="방송을 삭제할까요? 댓글도 함께 삭제되며 되돌릴 수 없습니다. 받은 후원 기록은 남습니다."
            confirmLabel="삭제"
            onConfirm={() =>
              run(async () => {
                await deleteBroadcast(broadcast.id)
                navigate('/', { replace: true })
              })
            }
          >
            삭제
          </ConfirmButton>
        </div>
      )}
      {error && <p className="hint error">{error}</p>}
    </div>
  )
}
