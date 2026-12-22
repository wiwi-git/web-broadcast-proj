package dev.duse.live.controllers

import dev.duse.live.domain.AuthRepository
import dev.duse.live.domain.Broadcast
import dev.duse.live.domain.BroadcastRepository
import dev.duse.live.domain.BroadcastStartResult
import dev.duse.live.domain.BroadcastStatus
import dev.duse.live.domain.BroadcastingRepository
import dev.duse.live.domain.CameraPosition
import dev.duse.live.domain.ChannelLive
import dev.duse.live.domain.Comment
import dev.duse.live.domain.CommentPage
import dev.duse.live.domain.CommentRepository
import dev.duse.live.domain.CommentTarget
import dev.duse.live.domain.Donation
import dev.duse.live.domain.DonationRepository
import dev.duse.live.domain.LiveBoard
import dev.duse.live.domain.LivePlaybackState
import dev.duse.live.domain.LivePlayer
import dev.duse.live.domain.LivePublisher
import dev.duse.live.domain.Member
import dev.duse.live.domain.PublisherError
import dev.duse.live.domain.PushRepository
import dev.duse.live.domain.RepositoryError
import dev.duse.live.domain.SignUpForm
import dev.duse.live.domain.SimulcastSetting
import dev.duse.live.domain.UserSummary
import java.time.Instant

val now: Instant = Instant.parse("2026-12-22T00:00:00Z")
val duse = UserSummary("u1", "duse", "두세")
val other = UserSummary("u2", "other", "다른이")
val duseMember = Member("u1", "a@b.co", "duse")

fun broadcast(id: String = "b1", status: BroadcastStatus = BroadcastStatus.LIVE, owner: UserSummary = other) =
    Broadcast(id, "제목", status, owner, now, webRtcUrl = if (status == BroadcastStatus.LIVE) "https://m/$id/whep" else null)

fun comment(id: String, author: UserSummary = other) = Comment(id, "댓글 $id", author, now.plusSeconds(id.hashCode().toLong()))

class FakeAuth(var current: Member? = null, var error: RepositoryError? = null) : AuthRepository {
    val calls = mutableListOf<String>()
    private fun call(name: String) {
        calls += name
        error?.let { throw it }
    }

    override suspend fun currentMember(): Member? { call("me"); return current }
    override suspend fun logIn(email: String, password: String): Member { call("login $email"); return duseMember }
    override suspend fun signUp(form: SignUpForm): Member { call("signup ${form.nickname}"); return duseMember }
    override suspend fun logOut() = call("logout")
    override suspend fun resendVerificationMail() = call("resend")
    override suspend fun changePassword(current: String, new: String) = call("password")
    override suspend fun withdraw(password: String) = call("withdraw")
}

fun signedInSession() = SessionController(FakeAuth()).apply { signedIn(duseMember) }

class FakeBroadcasts(var live: ChannelLive = ChannelLive(other, broadcast())) : BroadcastRepository {
    var error: RepositoryError? = null
    var single = broadcast()
    val calls = mutableListOf<String>()
    private fun call(name: String) {
        calls += name
        error?.let { throw it }
    }

    override suspend fun fetchLiveBoard(): LiveBoard { call("board"); return LiveBoard(listOf(broadcast()), emptyList()) }
    override suspend fun fetchBroadcast(id: String): Broadcast { call("get $id"); return single }
    override suspend fun fetchChannelLive(nickname: String): ChannelLive { call("live $nickname"); return live }
    override suspend fun rename(id: String, title: String): Broadcast { call("rename $title"); return broadcast().copy(title = title) }
    override suspend fun end(id: String) = call("end $id")
    override suspend fun sendViewerHeartbeat(id: String, viewerId: String) = call("heartbeat $id")
}

class FakePlayer : LivePlayer {
    override var onStateChange: ((LivePlaybackState) -> Unit)? = null
    val calls = mutableListOf<String>()
    override fun play(url: String) { calls += "play $url" }
    override fun stop() { calls += "stop" }
}

class FakePublisher(var error: PublisherError? = null) : LivePublisher {
    override var onConnectionChange: ((Boolean) -> Unit)? = null
    val calls = mutableListOf<String>()
    var whilePublishing: suspend () -> Unit = {}
    override suspend fun openCamera(position: CameraPosition) { calls += "open $position" }
    override fun closeCamera() { calls += "close" }
    override suspend fun publish(url: String) { calls += "publish $url"; whilePublishing(); error?.let { throw it } }
    override fun stopPublishing() { calls += "stop" }
}

class FakeBroadcasting(var result: BroadcastStartResult = BroadcastStartResult.Started(broadcast(owner = duse), "whip")) :
    BroadcastingRepository {
    var whileStarting: suspend () -> Unit = {}
    override suspend fun start(title: String, simulcast: Boolean): BroadcastStartResult { whileStarting(); return result }
    override suspend fun fetchSimulcast() = SimulcastSetting(true, "1234", true)
    override suspend fun saveYouTubeKey(key: String) = SimulcastSetting(true, key.takeLast(4), true)
    override suspend fun deleteYouTubeKey() = Unit
}

class FakeComments : CommentRepository {
    var error: RepositoryError? = null
    var live = listOf(comment("1"))
    var pages = mapOf<String?, CommentPage>()
    var hidden = emptySet<String>()
    override suspend fun fetchVideoComments(videoId: String, before: String?): CommentPage {
        error?.let { throw it }
        return pages.getValue(before)
    }

    override suspend fun fetchBroadcastComments(broadcastId: String): List<Comment> {
        error?.let { throw it }
        return live
    }

    override suspend fun fetchHiddenVideoComments(videoId: String) = hidden
    override suspend fun write(body: String, target: CommentTarget): Comment {
        error?.let { throw it }
        return comment("new", duse).copy(body = body)
    }

    override suspend fun edit(commentId: String, body: String) = comment(commentId, duse).copy(body = body)
    override suspend fun delete(commentId: String) = Unit
}

class FakeDonations(var list: List<Donation> = emptyList()) : DonationRepository {
    override suspend fun fetchBroadcastDonations(broadcastId: String) = list
}

class FakePush(var error: RepositoryError? = null) : PushRepository {
    val calls = mutableListOf<String>()
    override suspend fun register(deviceToken: String) { calls += "register $deviceToken"; error?.let { throw it } }
    override suspend fun unregister(deviceToken: String) { calls += "unregister $deviceToken"; error?.let { throw it } }
}

class FakePushSystem(var state: PushPermission = PushPermission.ALLOWED, override var isAvailable: Boolean = true) : PushSystem {
    val calls = mutableListOf<String>()
    var answer = true
    override fun permission() = state
    override suspend fun requestPermission(): Boolean {
        calls += "ask"
        state = if (answer) PushPermission.ALLOWED else PushPermission.DENIED
        return answer
    }
    override fun registerForPush() { calls += "register" }
    override fun openSettings() { calls += "settings" }
}

class FakePushSettings(
    override var isDisabled: Boolean = false, override var hasOffered: Boolean = false, override var registeredToken: String? = null,
) : PushSettings
