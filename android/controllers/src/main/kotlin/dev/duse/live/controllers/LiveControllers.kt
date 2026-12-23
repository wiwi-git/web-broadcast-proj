package dev.duse.live.controllers

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import dev.duse.live.domain.Broadcast
import dev.duse.live.domain.BroadcastRepository
import dev.duse.live.domain.BroadcastRules
import dev.duse.live.domain.ChannelLive
import dev.duse.live.domain.Comment
import dev.duse.live.domain.CommentRepository
import dev.duse.live.domain.CommentRules
import dev.duse.live.domain.CommentTarget
import dev.duse.live.domain.Donation
import dev.duse.live.domain.DonationRepository
import dev.duse.live.domain.LiveBoard
import dev.duse.live.domain.LivePlaybackState
import dev.duse.live.domain.LivePlayer
import dev.duse.live.domain.LiveTarget
import dev.duse.live.domain.RepositoryError
import java.net.URI
import java.time.Instant
import java.util.UUID
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeMark
import kotlin.time.TimeSource
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** 라이브 탭. 방송 목록을 불러오고, 화면이 그릴 상태를 갖는다 */
class LiveListController(private val repository: BroadcastRepository) {
    var phase: Loadable<LiveBoard> by mutableStateOf(Loadable.Loading)
        private set

    /** 이미 목록이 있으면 새로고침하는 동안 그대로 보여 주고, 실패해도 지우지 않는다 */
    suspend fun load() {
        if (phase is Loadable.Failed) phase = Loadable.Loading
        try {
            phase = Loadable.Loaded(repository.fetchLiveBoard())
        } catch (e: RepositoryError) {
            if (phase !is Loadable.Loaded) phase = Loadable.Failed(ErrorMessage.of(e))
        }
    }
}

/**
 * 라이브 시청 화면. 주소는 계정마다 하나(/live/@닉네임)이고, 그 계정이 지금 하는 방송을 몇 초마다 다시 읽어
 * 방송 중이면 WHEP로 재생한다 (ADR-0006). 방송하지 않을 때는 오프라인이고, 방송을 켜면 같은 화면에서 재생된다.
 * Owner에게는 제목 변경·종료를 준다
 */
class LiveWatchController(
    target: LiveTarget,
    private val repository: BroadcastRepository,
    private val player: LivePlayer,
    private val session: SessionController,
    private val clock: TimeSource = TimeSource.Monotonic,
) {
    /** 방송 id로 열었으면 처음 읽을 때 그 방송의 계정으로 바뀐다 */
    var target: LiveTarget by mutableStateOf(target)
        private set
    var phase: Loadable<ChannelLive> by mutableStateOf(Loadable.Loading)
        private set

    /** 다시 읽다 실패했다. 보던 화면은 그대로 두고 알리기만 한다 */
    var refreshError by mutableStateOf<String?>(null)
        private set

    /** null이면 재생하지 않는 중(준비 중, 오프라인) */
    var playback by mutableStateOf<LivePlaybackState?>(null)
        private set

    var isRenaming by mutableStateOf(false)
    var draftTitle by mutableStateOf("")
    var isBusy by mutableStateOf(false)
        private set
    var ownerError by mutableStateOf<String?>(null)
        private set

    /** 지금 재생 중인 주소. 같은 주소로 다시 붙지 않게 한다 */
    private var playingUrl: String? = null

    /** 보고 있는가. 화면을 떠난 뒤 늦게 온 응답이 재생을 다시 켜지 않게 한다 */
    private var watching = false

    init {
        player.onStateChange = { if (playingUrl != null) playback = it }
    }

    val live: ChannelLive? get() = phase.valueOrNull

    /** 지금 방송(준비 중이거나 방송 중). null이면 오프라인 */
    val broadcast: Broadcast? get() = live?.broadcast
    val isOwner: Boolean get() = live?.let { it.owner.id == session.member?.id } ?: false

    suspend fun load() {
        try {
            (target as? LiveTarget.ByBroadcast)?.let {
                target = LiveTarget.Channel(repository.fetchBroadcast(it.id).owner.nickname)
            }
            val nickname = (target as LiveTarget.Channel).nickname
            apply(repository.fetchChannelLive(nickname))
            refreshError = null
        } catch (e: RepositoryError) {
            when {
                e is RepositoryError.Server && e.status == 404 -> {
                    stopPlaying()
                    phase = Loadable.Failed(
                        if (target is LiveTarget.ByBroadcast) "방송을 찾을 수 없습니다." else "채널을 찾을 수 없습니다.",
                    )
                }
                live == null -> phase = Loadable.Failed(ErrorMessage.of(e))
                else -> refreshError = ErrorMessage.of(e)
            }
        }
    }

    /**
     * 화면이 보이는 동안 몇 초마다 다시 읽는다. 오프라인이어도 계속 읽어 방송을 켜면 바로 재생한다.
     * 방송 중이면 heartbeatInterval마다 시청 인원 하트비트도 보낸다 (Owner 본인은 세지 않는다).
     * 취소하면(화면을 떠나면) 재생을 멈춘다
     */
    suspend fun watch(interval: Duration = 3.seconds, heartbeatInterval: Duration = 20.seconds) {
        var beat: Pair<String, TimeMark>? = null
        watching = true
        try {
            load()
            while (live != null) {
                val now = broadcast
                if (now != null && now.isLive && !isOwner &&
                    beat.let { it == null || it.first != now.id || it.second.elapsedNow() >= heartbeatInterval }
                ) {
                    beat = now.id to clock.markNow()
                    // 실패해도 시청에는 영향이 없다
                    attempt { repository.sendViewerHeartbeat(now.id, VIEWER_ID) }
                }
                delay(interval)
                load()
            }
        } finally {
            watching = false
            stopPlaying()
        }
    }

    private fun apply(live: ChannelLive) {
        phase = Loadable.Loaded(live)
        val url = live.broadcast?.takeIf { it.isLive }?.webRtcUrl
        when {
            url == null -> stopPlaying()
            !watching || url == playingUrl -> Unit
            else -> {
                playingUrl = url
                playback = LivePlaybackState.CONNECTING
                player.play(url)
            }
        }
    }

    private fun stopPlaying() {
        if (playingUrl == null) return
        playingUrl = null
        playback = null
        player.stop()
    }

    // Owner

    fun startRenaming() {
        draftTitle = broadcast?.title.orEmpty()
        ownerError = null
        isRenaming = true
    }

    val titleError: String?
        get() = when {
            draftTitle.isBlank() -> "제목을 입력해 주세요."
            draftTitle.trim().length > BroadcastRules.TITLE_MAX_LENGTH ->
                "제목은 ${BroadcastRules.TITLE_MAX_LENGTH}자까지 쓸 수 있습니다."
            else -> null
        }

    val canRename: Boolean get() = !isBusy && titleError == null

    suspend fun rename() {
        if (!canRename) return
        run { id ->
            val saved = repository.rename(id, draftTitle.trim())
            live?.let { phase = Loadable.Loaded(it.copy(broadcast = saved)) }
            isRenaming = false
        }
    }

    suspend fun end() = run { id ->
        repository.end(id)
        load()
    }

    private suspend fun run(work: suspend (broadcastId: String) -> Unit) {
        val id = broadcast?.id ?: return
        isBusy = true
        ownerError = null
        try {
            work(id)
        } catch (e: RepositoryError) {
            ownerError = session.message(e)
        } finally {
            isBusy = false
        }
    }

    companion object {
        /** 시청 인원을 세는 이 앱 실행의 임의 id. 회원과 묶지 않고 기기에 남기지도 않는다 */
        val VIEWER_ID: String = UUID.randomUUID().toString()
    }
}

/** 댓글 사이에 후원도 시간순으로 보인다 */
sealed interface ChatItem {
    val key: String
    val at: Instant

    data class OfComment(val comment: Comment) : ChatItem {
        override val key get() = "c-${comment.id}"
        override val at: Instant get() = comment.createdAt
    }

    data class OfDonation(val donation: Donation) : ChatItem {
        override val key get() = "d-${donation.id}"
        override val at: Instant get() = donation.completedAt
    }
}

/** 라이브 댓글: 최근 100개를 오래된 순으로 보여 주고, 방송 중에는 몇 초마다 다시 읽는다. 웹에서 보낸 후원도 함께 읽는다 */
class LiveCommentsController(
    val broadcastId: String,
    private val repository: CommentRepository,
    private val donationRepository: DonationRepository,
    private val session: SessionController,
) {
    var comments by mutableStateOf<List<Comment>?>(null)
        private set
    var loadError by mutableStateOf<String?>(null)
        private set
    var draft by mutableStateOf("")
    var isPosting by mutableStateOf(false)
        private set
    var postError by mutableStateOf<String?>(null)
        private set

    private var donations by mutableStateOf<List<Donation>?>(null)

    /** 새로 온 후원. 하나씩 몇 초 동안 화면 위에 알린다 */
    var alert by mutableStateOf<Donation?>(null)
        private set
    private val waitingAlerts = ArrayDeque<Donation>()

    val items: List<ChatItem>
        get() = (comments.orEmpty().map(ChatItem::OfComment) + donations.orEmpty().map(ChatItem::OfDonation))
            .sortedBy { it.at }

    val writePermission: WritePermission get() = session.writePermission

    suspend fun load() {
        try {
            comments = repository.fetchBroadcastComments(broadcastId)
            loadError = null
        } catch (e: RepositoryError) {
            // 다시 읽기에 실패해도 보던 댓글은 그대로 둔다
            loadError = ErrorMessage.of(e)
        }
        loadDonations()
    }

    /** 실패하면 다음 주기에 다시 읽는다. 처음 읽은 것은 이미 지나간 후원이라 알리지 않는다 */
    private suspend fun loadDonations() {
        val latest = attempt { donationRepository.fetchBroadcastDonations(broadcastId) } ?: return
        donations?.let { known ->
            val seen = known.mapTo(HashSet()) { it.id }
            waitingAlerts += latest.filter { it.id !in seen }
        }
        donations = latest
    }

    /** 방송이 끝나면 마지막으로 한 번 읽고 멈춘다. 화면은 active가 바뀔 때 다시 부른다 */
    suspend fun watch(active: Boolean, interval: Duration = 3.seconds, alertDuration: Duration = 5.seconds) {
        load()
        if (!active) return
        coroutineScope {
            launch { showAlerts(alertDuration) }
            while (true) {
                delay(interval)
                load()
            }
        }
    }

    private suspend fun showAlerts(duration: Duration) {
        try {
            while (true) {
                alert = waitingAlerts.removeFirstOrNull()
                delay(if (alert == null) 0.5.seconds else duration)
            }
        } finally {
            alert = null
        }
    }

    val canPost: Boolean
        get() = !isPosting && writePermission == WritePermission.ALLOWED && draft.isNotBlank() &&
            draft.trim().length <= CommentRules.MAX_LENGTH

    /** 차단한 회원의 댓글을 바로 뺀다 */
    fun hideComments(authorId: String) {
        comments = comments?.filter { it.author.id != authorId }
    }

    suspend fun post() {
        if (!canPost) return
        isPosting = true
        postError = null
        try {
            val comment = repository.write(draft.trim(), CommentTarget.OnBroadcast(broadcastId))
            // 다음 주기를 기다리지 않고 바로 붙인다. 다음에 읽으면 서버 목록으로 바뀐다
            if (comments.orEmpty().none { it.id == comment.id }) comments = comments.orEmpty() + comment
            draft = ""
        } catch (e: RepositoryError) {
            postError = session.message(e)
        } finally {
            isPosting = false
        }
    }
}

/**
 * 앱 밖에서 앱을 여는 주소. webbroadcast://live/@{닉네임}이면 그 계정의 라이브 주소를,
 * webbroadcast://live/{방송 id}(웹의 "앱에서 보기", 예전 링크)면 그 방송을 한 계정의 라이브 주소를 연다
 */
object AppLink {
    fun liveTarget(link: String): LiveTarget? {
        val uri = runCatching { URI(link) }.getOrNull() ?: return null
        if (uri.scheme != "webbroadcast" || uri.host != "live") return null
        val key = uri.path.orEmpty().split("/").filter { it.isNotEmpty() }.singleOrNull() ?: return null
        if (key.startsWith("@")) return key.drop(1).ifEmpty { null }?.let(LiveTarget::Channel)
        return if (key.all { it.isLetterOrDigit() || it == '-' }) LiveTarget.ByBroadcast(key) else null
    }
}
