package dev.duse.live.controllers

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import dev.duse.live.domain.BlockedUser
import dev.duse.live.domain.Channel
import dev.duse.live.domain.ChannelRepository
import dev.duse.live.domain.ChannelRules
import dev.duse.live.domain.FollowedChannel
import dev.duse.live.domain.ModerationRepository
import dev.duse.live.domain.ReportOutcome
import dev.duse.live.domain.ReportReason
import dev.duse.live.domain.ReportRules
import dev.duse.live.domain.ReportTarget
import dev.duse.live.domain.RepositoryError
import dev.duse.live.domain.UserSummary
import dev.duse.live.domain.codePointLength

/**
 * Channel 화면: 이름, @닉네임, 팔로워, 가입일, 지금 방송, 동영상(페이지).
 * Owner는 이름을 바꾸고, 다른 회원은 팔로우·차단하고, 차단했으면 차단 해제만 한다
 */
class ChannelController(
    val nickname: String,
    private val channels: ChannelRepository,
    private val moderation: ModerationRepository,
    private val session: SessionController,
) {
    var phase: Loadable<Channel> by mutableStateOf(Loadable.Loading)
        private set
    var isBusy by mutableStateOf(false)
        private set
    var actionError by mutableStateOf<String?>(null)
        private set
    var isRenaming by mutableStateOf(false)
    var draftName by mutableStateOf("")

    val channel: Channel? get() = phase.valueOrNull
    val isOwner: Boolean get() = channel?.let { it.owner.id == session.member?.id } ?: false
    val isSignedIn: Boolean get() = session.member != null

    suspend fun load(page: Int? = null) {
        try {
            phase = Loadable.Loaded(channels.fetchChannel(nickname, page ?: channel?.videos?.page ?: 0))
        } catch (e: RepositoryError) {
            when {
                e is RepositoryError.Server && e.status == 404 -> phase = Loadable.Failed("채널을 찾을 수 없습니다.")
                channel == null -> phase = Loadable.Failed(session.message(e))
                else -> actionError = session.message(e)
            }
        }
    }

    suspend fun toggleFollow() {
        val channel = channel ?: return
        if (!isSignedIn || isOwner) return
        run {
            val state = channels.setFollowing(nickname, !channel.following)
            phase = Loadable.Loaded(channel.copy(following = state.following, followerCount = state.followerCount))
        }
    }

    fun startRenaming() {
        draftName = channel?.owner?.channelName.orEmpty()
        actionError = null
        isRenaming = true
    }

    val nameError: String?
        get() = when {
            draftName.isBlank() -> "채널 이름을 입력해 주세요."
            draftName.trim().codePointLength() > ChannelRules.NAME_MAX_LENGTH ->
                "채널 이름은 ${ChannelRules.NAME_MAX_LENGTH}자까지 쓸 수 있습니다."
            else -> null
        }

    suspend fun rename() {
        val channel = channel ?: return
        if (!isOwner || nameError != null) return
        run {
            phase = Loadable.Loaded(channel.copy(owner = channels.renameMyChannel(draftName.trim())))
            isRenaming = false
        }
    }

    /** 차단하면 이 회원의 방송과 동영상이 보이지 않는다. 팔로우도 끊긴다. 다시 읽어 그 상태를 보인다 */
    suspend fun block() {
        val owner = channel?.owner ?: return
        if (!isSignedIn || isOwner) return
        run {
            moderation.block(owner.id)
            load()
        }
    }

    suspend fun unblock() {
        val owner = channel?.owner ?: return
        run {
            moderation.unblock(owner.id)
            load()
        }
    }

    private suspend fun run(work: suspend () -> Unit) {
        isBusy = true
        actionError = null
        try {
            work()
        } catch (e: RepositoryError) {
            actionError = session.message(e)
        } finally {
            isBusy = false
        }
    }
}

/** 신고 화면: 사유 고르기, 자세한 내용(선택), 보내기. 같은 대상을 다시 신고하면 "이미 신고했습니다." */
class ReportController(
    val target: ReportTarget,
    private val moderation: ModerationRepository,
    private val session: SessionController,
) {
    var reason by mutableStateOf<ReportReason?>(null)
    var detail by mutableStateOf("")
    var isSending by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)
        private set

    /** 보낸 뒤의 문구. 있으면 화면이 닫기만 보인다 */
    var doneMessage by mutableStateOf<String?>(null)
        private set

    val detailError: String?
        get() = if (detail.length > ReportRules.DETAIL_MAX_LENGTH) {
            "자세한 내용은 ${ReportRules.DETAIL_MAX_LENGTH}자까지 쓸 수 있습니다."
        } else null

    val canSend: Boolean get() = reason != null && detailError == null && !isSending && doneMessage == null

    suspend fun send() {
        val reason = reason ?: return
        if (!canSend) return
        isSending = true
        error = null
        try {
            doneMessage = when (moderation.report(target, reason, detail.trim())) {
                ReportOutcome.FILED -> "신고했습니다. 운영자가 확인할게요."
                ReportOutcome.ALREADY_REPORTED -> "이미 신고했습니다."
            }
        } catch (e: RepositoryError) {
            error = session.message(e)
        } finally {
            isSending = false
        }
    }
}

/** 다른 회원 차단. 화면은 한 번 더 묻고 부른다. 성공하면 그 회원의 콘텐츠를 화면에서 바로 뺀다 */
class BlockController(private val moderation: ModerationRepository, private val session: SessionController) {
    var isBlocking by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)
        private set

    /** 로그인했고 내가 아닌 회원이면 신고·차단을 보인다 */
    fun canModerate(owner: UserSummary): Boolean = session.member?.let { it.id != owner.id } ?: false

    /** 성공하면 true */
    suspend fun block(user: UserSummary): Boolean {
        isBlocking = true
        error = null
        return try {
            moderation.block(user.id)
            true
        } catch (e: RepositoryError) {
            error = session.message(e)
            false
        } finally {
            isBlocking = false
        }
    }

    companion object {
        fun confirmation(user: UserSummary): String =
            "${user.nickname}님을 차단할까요? 이 회원의 방송·동영상·댓글이 보이지 않고, 이 회원은 내 방송과 동영상에 " +
                "댓글을 쓸 수 없습니다. 내 정보에서 언제든 풀 수 있습니다."
    }
}

/** 내 정보의 차단한 회원 목록과 차단 해제 */
class BlockedUsersController(private val moderation: ModerationRepository, private val session: SessionController) {
    var phase: Loadable<List<BlockedUser>> by mutableStateOf(Loadable.Loading)
        private set
    var unblockingId by mutableStateOf<String?>(null)
        private set
    var error by mutableStateOf<String?>(null)
        private set

    suspend fun load() {
        phase = try {
            Loadable.Loaded(moderation.fetchBlocks())
        } catch (e: RepositoryError) {
            Loadable.Failed(session.message(e))
        }
    }

    suspend fun unblock(user: UserSummary) {
        unblockingId = user.id
        error = null
        try {
            moderation.unblock(user.id)
            phase = Loadable.Loaded(phase.valueOrNull.orEmpty().filter { it.user.id != user.id })
        } catch (e: RepositoryError) {
            error = session.message(e)
        } finally {
            unblockingId = null
        }
    }
}

/** 내 정보의 팔로우한 채널 목록과 팔로우 취소 */
class FollowedChannelsController(private val channels: ChannelRepository, private val session: SessionController) {
    var phase: Loadable<List<FollowedChannel>> by mutableStateOf(Loadable.Loading)
        private set
    var unfollowingId by mutableStateOf<String?>(null)
        private set
    var error by mutableStateOf<String?>(null)
        private set

    suspend fun load() {
        phase = try {
            Loadable.Loaded(channels.fetchFollows())
        } catch (e: RepositoryError) {
            Loadable.Failed(session.message(e))
        }
    }

    suspend fun unfollow(channel: UserSummary) {
        unfollowingId = channel.id
        error = null
        try {
            channels.setFollowing(channel.nickname, false)
            phase = Loadable.Loaded(phase.valueOrNull.orEmpty().filter { it.channel.id != channel.id })
        } catch (e: RepositoryError) {
            error = session.message(e)
        } finally {
            unfollowingId = null
        }
    }
}
