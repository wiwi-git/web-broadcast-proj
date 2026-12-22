package dev.duse.live.data

import dev.duse.live.domain.AuthRepository
import dev.duse.live.domain.BlockedUser
import dev.duse.live.domain.Broadcast
import dev.duse.live.domain.BroadcastRepository
import dev.duse.live.domain.BroadcastStartResult
import dev.duse.live.domain.BroadcastingRepository
import dev.duse.live.domain.Channel
import dev.duse.live.domain.ChannelLive
import dev.duse.live.domain.ChannelRepository
import dev.duse.live.domain.Comment
import dev.duse.live.domain.CommentPage
import dev.duse.live.domain.CommentRepository
import dev.duse.live.domain.CommentTarget
import dev.duse.live.domain.Donation
import dev.duse.live.domain.DonationRepository
import dev.duse.live.domain.FollowState
import dev.duse.live.domain.FollowedChannel
import dev.duse.live.domain.LiveBoard
import dev.duse.live.domain.Member
import dev.duse.live.domain.ModerationRepository
import dev.duse.live.domain.PushRepository
import dev.duse.live.domain.ReportOutcome
import dev.duse.live.domain.ReportReason
import dev.duse.live.domain.ReportTarget
import dev.duse.live.domain.RepositoryError
import dev.duse.live.domain.SignUpForm
import dev.duse.live.domain.SimulcastSetting
import dev.duse.live.domain.UserSummary

class RemoteBroadcastRepository(private val api: ApiClient) : BroadcastRepository {
    override suspend fun fetchLiveBoard(): LiveBoard {
        val dto = api.get<BroadcastListDto>("/api/broadcasts")
        return LiveBoard(dto.live.map { it.toEntity(api.config) }, dto.recentlyEnded.map { it.toEntity(api.config) })
    }

    override suspend fun fetchBroadcast(id: String): Broadcast =
        api.get<BroadcastDto>("/api/broadcasts/${id.urlEncoded}").toEntity(api.config)

    override suspend fun fetchChannelLive(nickname: String): ChannelLive {
        val dto = api.get<ChannelLiveDto>("/api/channels/${nickname.urlEncoded}/live")
        return ChannelLive(dto.owner.toEntity(), dto.broadcast?.toEntity(api.config), dto.lastEndedAt, dto.blocked)
    }

    override suspend fun rename(id: String, title: String): Broadcast =
        api.send<BroadcastDto>("PATCH", "/api/broadcasts/${id.urlEncoded}", api.encode(TitleBody(title))).toEntity(api.config)

    override suspend fun end(id: String) = api.run("POST", "/api/broadcasts/${id.urlEncoded}/end")

    override suspend fun sendViewerHeartbeat(id: String, viewerId: String) =
        api.run("POST", "/api/broadcasts/${id.urlEncoded}/viewers", api.encode(HeartbeatBody(viewerId)))
}

class RemoteBroadcastingRepository(private val api: ApiClient) : BroadcastingRepository {
    override suspend fun start(title: String, simulcast: Boolean): BroadcastStartResult {
        val reply = api.exchange("POST", "/api/broadcasts", api.encode(StartBody(title, simulcast)))
        // 진행 중인 내 방송이 있으면 409와 그 방송의 ID가 온다
        if (reply.status == 409) {
            val conflict = runCatching { ApiClient.json.decodeFromString<ConflictDto>(reply.body) }.getOrNull()
            conflict?.activeBroadcastId?.let {
                return BroadcastStartResult.Blocked(it, conflict.detail ?: "진행 중인 방송이 있습니다.")
            }
        }
        val dto = api.decode<StartedDto>(api.check(reply))
        // 미디어 서버(MediaMTX)는 스트림 키를 주소의 key로 받는다
        val whip = api.config.resolve(dto.whipUrl)
        val publishUrl = whip + (if ('?' in whip) "&" else "?") + "key=" + dto.streamKey.urlEncoded
        return BroadcastStartResult.Started(dto.broadcast.toEntity(api.config), publishUrl)
    }

    override suspend fun fetchSimulcast(): SimulcastSetting = api.get<SimulcastDto>("/api/simulcast").toEntity()

    override suspend fun saveYouTubeKey(key: String): SimulcastSetting =
        api.send<SimulcastDto>("PUT", "/api/simulcast/youtube-key", api.encode(KeyBody(key))).toEntity()

    override suspend fun deleteYouTubeKey() = api.run("DELETE", "/api/simulcast/youtube-key")
}

class RemoteDonationRepository(private val api: ApiClient) : DonationRepository {
    override suspend fun fetchBroadcastDonations(broadcastId: String): List<Donation> =
        api.get<List<DonationDto>>("/api/broadcasts/${broadcastId.urlEncoded}/donations").map { it.toEntity() }
}

class RemoteChannelRepository(private val api: ApiClient) : ChannelRepository {
    override suspend fun fetchChannel(nickname: String, page: Int): Channel {
        val dto = api.get<ChannelDto>("/api/channels/${nickname.urlEncoded}?page=$page")
        return Channel(
            owner = dto.owner.toEntity(), createdAt = dto.createdAt, live = dto.live?.toEntity(api.config),
            videos = dto.videos.toEntity(api.config), followerCount = dto.followerCount, following = dto.following,
            blocked = dto.blocked,
        )
    }

    override suspend fun setFollowing(nickname: String, follow: Boolean): FollowState {
        val dto = api.send<FollowDto>(if (follow) "PUT" else "DELETE", "/api/channels/${nickname.urlEncoded}/follow")
        return FollowState(dto.following, dto.followerCount)
    }

    override suspend fun fetchFollows(): List<FollowedChannel> =
        api.get<List<FollowedChannelDto>>("/api/follows").map { FollowedChannel(it.channel.toEntity(), it.live) }

    override suspend fun renameMyChannel(name: String): UserSummary =
        api.send<UserSummaryDto>("PATCH", "/api/channels/me", api.encode(NameBody(name))).toEntity()
}

class RemoteCommentRepository(private val api: ApiClient) : CommentRepository {
    override suspend fun fetchVideoComments(videoId: String, before: String?): CommentPage {
        val query = before?.let { "?before=${it.urlEncoded}" }.orEmpty()
        val dto = api.get<CommentPageDto>(path(CommentTarget.OnVideo(videoId)) + query)
        return CommentPage(dto.items.map { it.toEntity() }, dto.nextCursor, dto.totalCount)
    }

    override suspend fun fetchBroadcastComments(broadcastId: String): List<Comment> =
        api.get<List<CommentDto>>(path(CommentTarget.OnBroadcast(broadcastId))).map { it.toEntity() }

    override suspend fun fetchHiddenVideoComments(videoId: String): Set<String> =
        api.get<List<String>>(path(CommentTarget.OnVideo(videoId)) + "/hidden").toSet()

    override suspend fun write(body: String, target: CommentTarget): Comment =
        api.send<CommentDto>("POST", path(target), api.encode(CommentBody(body))).toEntity()

    override suspend fun edit(commentId: String, body: String): Comment =
        api.send<CommentDto>("PATCH", "/api/comments/${commentId.urlEncoded}", api.encode(CommentBody(body))).toEntity()

    override suspend fun delete(commentId: String) = api.run("DELETE", "/api/comments/${commentId.urlEncoded}")

    private fun path(target: CommentTarget) = when (target) {
        is CommentTarget.OnVideo -> "/api/videos/${target.id.urlEncoded}/comments"
        is CommentTarget.OnBroadcast -> "/api/broadcasts/${target.id.urlEncoded}/comments"
    }
}

class RemoteAuthRepository(private val api: ApiClient) : AuthRepository {
    override suspend fun currentMember(): Member? = api.get<MeDto>("/api/auth/me").user?.toEntity()

    override suspend fun logIn(email: String, password: String): Member =
        member(api.send<MeDto>("POST", "/api/auth/login", api.encode(LogInBody(email, password))))

    override suspend fun signUp(form: SignUpForm): Member = member(
        api.send<MeDto>(
            "POST", "/api/auth/signup",
            api.encode(SignUpBody(form.email, form.password, form.nickname, form.agreesToTerms)),
        ),
    )

    override suspend fun logOut() {
        // 서버가 실패해도(이미 세션이 끝났거나 연결이 끊겨도) 이 기기에서는 로그아웃한다
        try {
            api.run("POST", "/api/auth/logout")
        } finally {
            api.cookies.clear()
        }
    }

    override suspend fun resendVerificationMail() = api.run("POST", "/api/auth/verify-email/resend")

    override suspend fun changePassword(current: String, new: String) =
        api.run("POST", "/api/auth/password", api.encode(PasswordChangeBody(current, new)))

    override suspend fun withdraw(password: String) {
        api.run("POST", "/api/auth/withdraw", api.encode(WithdrawBody(password)))
        api.cookies.clear()
    }

    private fun member(dto: MeDto): Member =
        dto.user?.toEntity() ?: throw RepositoryError.InvalidResponse()
}

class RemoteModerationRepository(private val api: ApiClient) : ModerationRepository {
    override suspend fun report(target: ReportTarget, reason: ReportReason, detail: String): ReportOutcome {
        val (type, id) = when (target) {
            is ReportTarget.OfBroadcast -> "BROADCAST" to target.id
            is ReportTarget.OfVideo -> "VIDEO" to target.id
            is ReportTarget.OfComment -> "COMMENT" to target.id
        }
        val reply = api.exchange("POST", "/api/reports", api.encode(ReportBody(type, id, reason.name, detail)))
        if (reply.status == 409) return ReportOutcome.ALREADY_REPORTED
        api.check(reply)
        return ReportOutcome.FILED
    }

    override suspend fun fetchBlocks(): List<BlockedUser> =
        api.get<List<BlockedUserDto>>("/api/blocks").map { BlockedUser(it.user.toEntity(), it.blockedAt) }

    override suspend fun block(userId: String) = api.run("PUT", "/api/blocks/${userId.urlEncoded}")

    override suspend fun unblock(userId: String) = api.run("DELETE", "/api/blocks/${userId.urlEncoded}")
}

class RemotePushRepository(private val api: ApiClient) : PushRepository {
    override suspend fun register(deviceToken: String) = api.run("PUT", PATH, api.encode(DeviceBody(deviceToken, "ANDROID")))
    override suspend fun unregister(deviceToken: String) = api.run("DELETE", PATH, api.encode(DeviceBody(deviceToken, "ANDROID")))

    private companion object {
        const val PATH = "/api/push/devices"
    }
}
