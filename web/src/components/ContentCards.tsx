import { Link } from 'react-router'
import { channelPath, livePath, type Broadcast, type UserSummary, type Video } from '../api.ts'
import { formatDate, formatDuration, formatRelative } from '../format.ts'
import { viewerCountText } from '../live/useViewerHeartbeat.ts'

/** Content의 주인. Channel 이름을 보이고, 누르면 그 Channel로 간다 */
export function ChannelLink({ owner }: { owner: UserSummary }) {
  return (
    <Link to={channelPath(owner.nickname)} className="owner-name channel-link" title={`@${owner.nickname}`}>
      {owner.channelName}
    </Link>
  )
}

/** 카드 전체는 시청 화면으로, 주인 이름만 Channel로 간다. 링크 안에 링크를 넣지 않으려고 둘을 나란히 둔다 */
export function VideoCard({ video, showOwner = true }: { video: Video; showOwner?: boolean }) {
  return (
    <div className="video-card">
      <Link to={`/videos/${video.id}`} className="video-card-link">
        <div className="thumbnail">
          {video.thumbnailUrl && <img src={video.thumbnailUrl} alt="" loading="lazy" />}
          {video.durationSeconds != null && (
            <span className="duration">{formatDuration(video.durationSeconds)}</span>
          )}
        </div>
        <h3 className="video-card-title">{video.title}</h3>
      </Link>
      {showOwner && (
        <p className="meta">
          <ChannelLink owner={video.owner} />
        </p>
      )}
      <p className="meta">{formatDate(video.createdAt)}</p>
    </div>
  )
}

export function BroadcastCard({ broadcast, showOwner = true }: { broadcast: Broadcast; showOwner?: boolean }) {
  const live = broadcast.status === 'LIVE'
  return (
    <div className={live ? 'video-card' : 'video-card ended'}>
      <Link to={livePath(broadcast.owner.nickname)} className="video-card-link">
        <div className="thumbnail live-thumbnail">
          <span className={live ? 'badge live' : 'badge'}>{live ? 'LIVE' : '종료'}</span>
        </div>
        <h3 className="video-card-title">{broadcast.title}</h3>
      </Link>
      {showOwner && (
        <p className="meta">
          <ChannelLink owner={broadcast.owner} />
        </p>
      )}
      <p className="meta">
        {live && broadcast.startedAt
          ? [`${formatRelative(broadcast.startedAt)} 시작`, viewerCountText(broadcast.viewerCount)].filter(Boolean).join(' · ')
          : broadcast.endedAt && `${formatDate(broadcast.endedAt)} 종료`}
      </p>
    </div>
  )
}
