package dev.duse.live.domain

import java.time.Instant

/** 한 회원의 Channel. blocked면 내가 차단한 회원이라 live는 null, videos는 비어 있다 */
data class Channel(
    val owner: UserSummary,
    /** 가입한 시각 */
    val createdAt: Instant,
    val live: Broadcast?,
    val videos: VideoPage,
    val followerCount: Int,
    /** 보는 회원이 팔로우했는지. 로그인하지 않았으면 false */
    val following: Boolean,
    val blocked: Boolean,
)

data class FollowState(val following: Boolean, val followerCount: Int)

/** 내가 팔로우한 Channel (GET /api/follows) */
data class FollowedChannel(val channel: UserSummary, val isLive: Boolean)

/** 서버(UserService)와 같은 제약 */
object ChannelRules {
    const val NAME_MAX_LENGTH = 30
}

interface ChannelRepository {
    /** nickname은 바뀌지 않으므로 Channel 주소로 쓴다. page는 동영상 쪽 */
    suspend fun fetchChannel(nickname: String, page: Int): Channel
    suspend fun setFollowing(nickname: String, follow: Boolean): FollowState

    /** 로그인한 회원이 팔로우한 Channel, 최근에 팔로우한 순 */
    suspend fun fetchFollows(): List<FollowedChannel>

    /** 로그인한 회원이 자기 Channel 이름을 바꾼다 */
    suspend fun renameMyChannel(name: String): UserSummary
}
