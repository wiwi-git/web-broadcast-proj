@file:UseSerializers(InstantSerializer::class)

package dev.duse.live.data

import dev.duse.live.domain.Broadcast
import dev.duse.live.domain.BroadcastStatus
import dev.duse.live.domain.Comment
import dev.duse.live.domain.Donation
import dev.duse.live.domain.Member
import dev.duse.live.domain.SimulcastSetting
import dev.duse.live.domain.SimulcastStatus
import dev.duse.live.domain.UserSummary
import dev.duse.live.domain.Video
import dev.duse.live.domain.VideoPage
import dev.duse.live.domain.VideoStatus
import java.time.Instant
import kotlinx.serialization.Serializable
import kotlinx.serialization.UseSerializers

// 서버 JSON 그대로. toEntity가 상대 주소를 요청할 수 있는 주소로 바꾼다

@Serializable
internal data class UserSummaryDto(val id: String, val nickname: String, val channelName: String) {
    fun toEntity() = UserSummary(id, nickname, channelName)
}

@Serializable
internal data class BroadcastDto(
    val id: String,
    val title: String,
    val status: String,
    val owner: UserSummaryDto,
    val createdAt: Instant,
    val startedAt: Instant? = null,
    val endedAt: Instant? = null,
    val webrtcUrl: String? = null,
    val simulcastStatus: String? = null,
    val viewerCount: Int? = null,
) {
    fun toEntity(config: ServerConfig) = Broadcast(
        id = id,
        title = title,
        // 모르는 값은 끝난 방송으로 본다
        status = BroadcastStatus.entries.find { it.name == status } ?: BroadcastStatus.ENDED,
        owner = owner.toEntity(),
        createdAt = createdAt,
        startedAt = startedAt,
        endedAt = endedAt,
        webRtcUrl = webrtcUrl?.let(config::resolve),
        simulcastStatus = SimulcastStatus.entries.find { it.name == simulcastStatus },
        viewerCount = viewerCount,
    )
}

@Serializable
internal data class BroadcastListDto(val live: List<BroadcastDto>, val recentlyEnded: List<BroadcastDto>)

@Serializable
internal data class ChannelLiveDto(
    val owner: UserSummaryDto, val broadcast: BroadcastDto? = null, val lastEndedAt: Instant? = null, val blocked: Boolean,
)

@Serializable
internal data class StartedDto(val broadcast: BroadcastDto, val streamKey: String, val whipUrl: String)

@Serializable
internal data class ConflictDto(val detail: String? = null, val activeBroadcastId: String? = null)

@Serializable
internal data class SimulcastDto(val available: Boolean, val youtubeKeyLast4: String? = null, val onByDefault: Boolean) {
    fun toEntity() = SimulcastSetting(available, youtubeKeyLast4, onByDefault)
}

@Serializable
internal data class ChannelDto(
    val owner: UserSummaryDto,
    val createdAt: Instant,
    val live: BroadcastDto? = null,
    val videos: VideoPageDto,
    val followerCount: Int,
    val following: Boolean,
    val blocked: Boolean = false,
)

@Serializable
internal data class FollowDto(val following: Boolean, val followerCount: Int)

@Serializable
internal data class FollowedChannelDto(val channel: UserSummaryDto, val live: Boolean)

@Serializable
internal data class CommentDto(
    val id: String, val body: String, val author: UserSummaryDto, val createdAt: Instant, val updatedAt: Instant? = null,
) {
    fun toEntity() = Comment(id, body, author.toEntity(), createdAt, updatedAt)
}

@Serializable
internal data class CommentPageDto(val items: List<CommentDto>, val nextCursor: String? = null, val totalCount: Int)

@Serializable
internal data class DonationDto(
    val id: String, val donor: UserSummaryDto, val amount: Long, val message: String? = null, val completedAt: Instant,
) {
    fun toEntity() = Donation(id, donor.toEntity(), amount, message?.ifBlank { null }, completedAt)
}

@Serializable
internal data class MemberDto(
    val id: String, val email: String, val nickname: String, val admin: Boolean = false, val emailVerified: Boolean = false,
) {
    fun toEntity() = Member(id, email, nickname, admin, emailVerified)
}

/** /api/auth/me는 로그인하지 않았으면 user가 null이다 */
@Serializable
internal data class MeDto(val user: MemberDto? = null)

@Serializable
internal data class BlockedUserDto(val user: UserSummaryDto, val blockedAt: Instant)

@Serializable
internal data class VideoDto(
    val id: String,
    val title: String,
    val description: String? = null,
    val status: String,
    val owner: UserSummaryDto,
    val durationSeconds: Double? = null,
    val createdAt: Instant,
    val playbackUrl: String? = null,
    val thumbnailUrl: String? = null,
) {
    fun toEntity(config: ServerConfig) = Video(
        id = id,
        title = title,
        description = description?.ifEmpty { null },
        // 모르는 값은 실패로 본다
        status = VideoStatus.entries.find { it.name == status } ?: VideoStatus.FAILED,
        owner = owner.toEntity(),
        durationSeconds = durationSeconds,
        createdAt = createdAt,
        playbackUrl = playbackUrl?.let(config::resolve),
        thumbnailUrl = thumbnailUrl?.let(config::resolve),
    )
}

@Serializable
internal data class VideoPageDto(val items: List<VideoDto>, val page: Int, val totalPages: Int) {
    fun toEntity(config: ServerConfig) = VideoPage(items.map { it.toEntity(config) }, page, totalPages)
}

// 보내는 값

@Serializable
internal data class LogInBody(val email: String, val password: String)

@Serializable
internal data class SignUpBody(val email: String, val password: String, val nickname: String, val agreeTerms: Boolean)

@Serializable
internal data class PasswordChangeBody(val currentPassword: String, val newPassword: String)

@Serializable
internal data class WithdrawBody(val password: String)

@Serializable
internal data class TitleBody(val title: String)

@Serializable
internal data class HeartbeatBody(val viewerId: String)

@Serializable
internal data class StartBody(val title: String, val simulcast: Boolean)

@Serializable
internal data class KeyBody(val key: String)

@Serializable
internal data class NameBody(val name: String)

@Serializable
internal data class CommentBody(val body: String)

@Serializable
internal data class ReportBody(val targetType: String, val targetId: String, val reason: String, val detail: String)

@Serializable
internal data class VideoEditBody(val title: String, val description: String)

@Serializable
internal data class DeviceBody(val token: String, val platform: String)
