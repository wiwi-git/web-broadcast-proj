import { useEffect, useState, type FormEvent } from 'react'
import { Link, useLocation, useParams, useSearchParams } from 'react-router'
import {
  CHANNEL_NAME_MAX_LENGTH,
  fetchChannel,
  renameChannel,
  setFollowing,
  unblockUser,
  type Channel,
  type FollowState,
  type UserSummary,
} from '../api.ts'
import { loginPath, useAuth } from '../auth/useAuth.ts'
import BlockButton from '../components/BlockButton.tsx'
import { BroadcastCard, VideoCard } from '../components/ContentCards.tsx'
import { formatDay } from '../format.ts'

const NOT_FOUND = '페이지를 찾을 수 없습니다.'

/**
 * 한 회원의 Channel. 주소는 `/@닉네임`이다.
 * 방송 중인 Broadcast를 맨 위에, 그 아래에 공개된 Video를 최신순으로 보인다.
 * 내가 차단한 회원이면 콘텐츠 대신 차단 해제 버튼을 보인다.
 */
export default function ChannelPage() {
  const { handle = '' } = useParams()
  const [searchParams, setSearchParams] = useSearchParams()
  const page = Math.max(Number(searchParams.get('page')) || 0, 0)
  const nickname = handle.startsWith('@') ? handle.slice(1) : null
  const [channel, setChannel] = useState<Channel | null>(null)
  const [error, setError] = useState<string | null>(null)
  // 차단·해제한 뒤 다시 불러온다
  const [reload, setReload] = useState(0)

  useEffect(() => {
    if (!nickname) return
    let cancelled = false
    fetchChannel(nickname, page)
      .then((data) => {
        if (cancelled) return
        setChannel(data)
        setError(null)
      })
      .catch((e: Error) => {
        if (!cancelled) setError(e.message)
      })
    return () => {
      cancelled = true
    }
  }, [nickname, page, reload])

  // `/@`로 시작하지 않는 한 단계 주소는 다른 화면이 아니므로 찾을 수 없는 페이지다
  if (!nickname) return <p className="notice">{NOT_FOUND}</p>
  if (error) return <p className="notice error">{error}</p>
  if (!channel || channel.owner.nickname !== nickname) return <p className="notice">불러오는 중…</p>

  const goTo = (next: number) => setSearchParams(next === 0 ? {} : { page: String(next) })

  return (
    <>
      <ChannelHeader
        channel={channel}
        onRenamed={(owner) => setChannel({ ...channel, owner })}
        onFollowChanged={(state) => setChannel({ ...channel, ...state })}
        onBlockChanged={() => setReload((n) => n + 1)}
      />

      {channel.blocked ? (
        <p className="notice compact">차단한 회원입니다. 이 회원의 방송과 동영상은 보이지 않습니다.</p>
      ) : (
        <ChannelContent channel={channel} page={page} goTo={goTo} />
      )}
    </>
  )
}

function ChannelContent({ channel, page, goTo }: { channel: Channel; page: number; goTo(next: number): void }) {
  const { videos } = channel
  return (
    <>
      {channel.live ? (
        <div className="channel-live">
          <BroadcastCard broadcast={channel.live} showOwner={false} />
        </div>
      ) : (
        <p className="notice compact channel-offline">지금은 방송 중이 아닙니다.</p>
      )}

      <h2 className="section-title">동영상</h2>
      {videos.totalItems === 0 ? (
        <p className="meta">아직 공개된 동영상이 없습니다.</p>
      ) : (
        <>
          <ul className="video-grid">
            {videos.items.map((video) => (
              <li key={video.id}>
                <VideoCard video={video} showOwner={false} />
              </li>
            ))}
          </ul>
          {videos.totalPages > 1 && (
            <nav className="pagination">
              <button className="button" disabled={page === 0} onClick={() => goTo(page - 1)}>
                이전
              </button>
              <span>
                {page + 1} / {videos.totalPages}
              </span>
              <button
                className="button"
                disabled={page + 1 >= videos.totalPages}
                onClick={() => goTo(page + 1)}
              >
                다음
              </button>
            </nav>
          )}
        </>
      )}
    </>
  )
}

/**
 * Channel 이름, @닉네임, 가입일, 팔로워 수. Owner에게만 이름 바꾸기가 보인다. 서버도 로그인한 본인 것만 바꾼다.
 * 다른 사람에게는 팔로우와 차단 버튼이, 이미 차단했으면 차단 해제 버튼만 보인다. 차단하면 팔로우도 끊긴다.
 */
function ChannelHeader({
  channel,
  onRenamed,
  onFollowChanged,
  onBlockChanged,
}: {
  channel: Channel
  onRenamed(owner: UserSummary): void
  onFollowChanged(state: FollowState): void
  onBlockChanged(): void
}) {
  const { me } = useAuth()
  const { owner } = channel
  const [editing, setEditing] = useState(false)
  const [name, setName] = useState(owner.channelName)
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState<string | null>(null)

  async function handleUnblock() {
    setBusy(true)
    setError(null)
    try {
      await unblockUser(owner.id)
      onBlockChanged()
    } catch (e) {
      setError((e as Error).message)
    } finally {
      setBusy(false)
    }
  }

  async function handleRename(event: FormEvent) {
    event.preventDefault()
    setBusy(true)
    setError(null)
    try {
      onRenamed(await renameChannel(name.trim()))
      setEditing(false)
    } catch (e) {
      setError((e as Error).message)
    } finally {
      setBusy(false)
    }
  }

  return (
    <header className="channel-header">
      {editing ? (
        <form className="owner-actions" onSubmit={handleRename}>
          <input
            type="text"
            className="text-input"
            aria-label="채널 이름"
            maxLength={CHANNEL_NAME_MAX_LENGTH}
            value={name}
            onChange={(e) => setName(e.target.value)}
            autoFocus
          />
          <button type="button" className="button small" onClick={() => setEditing(false)}>
            취소
          </button>
          <button type="submit" className="button primary small" disabled={busy || !name.trim()}>
            저장
          </button>
        </form>
      ) : (
        <div className="channel-title-row">
          <h1 className="page-title channel-name">{owner.channelName}</h1>
          {me?.id === owner.id && (
            <button
              type="button"
              className="button small"
              onClick={() => {
                setName(owner.channelName)
                setError(null)
                setEditing(true)
              }}
            >
              이름 바꾸기
            </button>
          )}
          {me?.id !== owner.id &&
            (channel.blocked ? (
              <button type="button" className="button small" disabled={busy} onClick={handleUnblock}>
                차단 해제
              </button>
            ) : (
              <>
                <FollowButton channel={channel} onChanged={onFollowChanged} />
                <BlockButton
                  userId={owner.id}
                  nickname={owner.nickname}
                  className="button small"
                  onBlocked={onBlockChanged}
                />
              </>
            ))}
        </div>
      )}
      {error && <p className="hint error">{error}</p>}
      <p className="meta">
        @{owner.nickname} · 팔로워 {channel.followerCount.toLocaleString()}명 · {formatDay(channel.createdAt)} 가입
      </p>
    </header>
  )
}

/** 팔로우·팔로잉 버튼. 로그인하지 않았으면 로그인 화면으로 보낸다 */
function FollowButton({ channel, onChanged }: { channel: Channel; onChanged(state: FollowState): void }) {
  const { me } = useAuth()
  const location = useLocation()
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState<string | null>(null)

  if (!me) {
    return (
      <Link className="button primary small" to={loginPath(location.pathname + location.search)}>
        팔로우
      </Link>
    )
  }

  async function toggle() {
    setBusy(true)
    setError(null)
    try {
      onChanged(await setFollowing(channel.owner.nickname, !channel.following))
    } catch (e) {
      setError((e as Error).message)
    } finally {
      setBusy(false)
    }
  }

  return (
    <>
      <button
        type="button"
        className={channel.following ? 'button small' : 'button primary small'}
        aria-pressed={channel.following}
        disabled={busy}
        onClick={toggle}
      >
        {channel.following ? '팔로잉' : '팔로우'}
      </button>
      {error && <span className="hint error">{error}</span>}
    </>
  )
}
