package dev.duse.live.controllers

import dev.duse.live.controllers.BroadcastController.Phase
import dev.duse.live.domain.BroadcastStartResult
import dev.duse.live.domain.BroadcastStatus
import dev.duse.live.domain.ChannelLive
import dev.duse.live.domain.CommentPage
import dev.duse.live.domain.Donation
import dev.duse.live.domain.LivePlaybackState
import dev.duse.live.domain.LiveTarget
import dev.duse.live.domain.PublisherError
import dev.duse.live.domain.RepositoryError
import dev.duse.live.domain.Video
import dev.duse.live.domain.VideoSource
import dev.duse.live.domain.VideoStatus
import dev.duse.live.domain.VideoUpload
import dev.duse.live.domain.VideoUploadRepository
import java.time.ZoneOffset
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.testTimeSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ControllersTest {
    // 로그인

    @Test
    fun 로그인_실패는_아이디와_비밀번호를_나누지_않는다() = runTest {
        val session = SessionController(FakeAuth(error = RepositoryError.Unauthorized()))
        val login = LoginController(session)
        assertFalse(login.canSubmit)
        login.email = " a@b.co "
        login.password = "12345678"
        login.submit()
        assertEquals("이메일 또는 비밀번호가 올바르지 않습니다.", login.errorMessage)
        assertFalse(login.isSubmitting)
    }

    @Test
    fun 로그아웃은_서버가_실패해도_된다() = runTest {
        val auth = FakeAuth(error = RepositoryError.Unreachable())
        val session = SessionController(auth).apply { signedIn(duseMember) }
        session.logOut()
        assertEquals(SessionController.State.SignedOut, session.state)
        assertEquals(listOf("logout"), auth.calls)
    }

    @Test
    fun 이미_아는_로그인_상태는_서버에_닿지_못해도_그대로다() = runTest {
        val session = SessionController(FakeAuth(error = RepositoryError.Unreachable()))
        session.refresh()
        assertEquals(SessionController.State.SignedOut, session.state)
        session.signedIn(duseMember)
        session.refresh()
        assertEquals(duseMember, session.member)
    }

    @Test
    fun 가입_칸을_모두_맞게_채워야_보낼_수_있다() {
        val form = SignUpController(SessionController(FakeAuth()))
        form.email = "a@b.co"
        form.password = "12345678"
        form.passwordConfirmation = "1234567"
        form.nickname = "가"
        assertEquals("비밀번호가 서로 다릅니다.", form.confirmationError)
        assertTrue(form.nicknameError != null)
        form.passwordConfirmation = "12345678"
        form.nickname = "가나"
        assertFalse(form.canSubmit)
        form.agreesToTerms = true
        assertTrue(form.canSubmit)
    }

    // 라이브 시청

    @Test
    fun 오프라인에서_방송을_켜면_바로_재생하고_나가면_멈춘다() = runTest {
        val broadcasts = FakeBroadcasts(ChannelLive(other))
        val player = FakePlayer()
        val watch = LiveWatchController(LiveTarget.Channel("other"), broadcasts, player, signedInSession(), testTimeSource)
        val job = launch { watch.watch() }
        advanceTimeBy(100)
        assertNull(watch.broadcast)
        assertTrue(player.calls.isEmpty())
        broadcasts.live = ChannelLive(other, broadcast())
        advanceTimeBy(3000)
        assertEquals(LivePlaybackState.CONNECTING, watch.playback)
        player.onStateChange?.invoke(LivePlaybackState.PLAYING)
        assertEquals(LivePlaybackState.PLAYING, watch.playback)
        advanceTimeBy(6000)
        // 같은 주소로 다시 붙지 않는다
        assertEquals(listOf("play https://m/b1/whep"), player.calls)
        job.cancel()
        testScheduler.runCurrent()
        assertEquals("stop", player.calls.last())
        assertNull(watch.playback)
    }

    @Test
    fun 하트비트는_20초마다_방송이_바뀌면_바로_보내고_주인은_보내지_않는다() = runTest {
        val broadcasts = FakeBroadcasts()
        val watch = LiveWatchController(LiveTarget.Channel("other"), broadcasts, FakePlayer(), signedInSession(), testTimeSource)
        val job = launch { watch.watch() }
        val beats = { broadcasts.calls.filter { it.startsWith("heartbeat") } }
        advanceTimeBy(19.seconds)
        assertEquals(listOf("heartbeat b1"), beats())
        advanceTimeBy(3.seconds)
        assertEquals(2, beats().size)
        broadcasts.live = ChannelLive(other, broadcast("b2"))
        advanceTimeBy(3.seconds)
        assertEquals("heartbeat b2", beats().last())
        job.cancel()

        val mine = FakeBroadcasts(ChannelLive(duse, broadcast(owner = duse)))
        val own = LiveWatchController(LiveTarget.Channel("duse"), mine, FakePlayer(), signedInSession(), testTimeSource)
        val ownJob = launch { own.watch() }
        advanceTimeBy(30.seconds)
        assertTrue(own.isOwner)
        assertTrue(mine.calls.none { it.startsWith("heartbeat") })
        ownJob.cancel()
    }

    @Test
    fun 방송_id로_열면_그_계정의_주소로_옮긴다() = runTest {
        val broadcasts = FakeBroadcasts()
        val watch = LiveWatchController(LiveTarget.ByBroadcast("b1"), broadcasts, FakePlayer(), signedInSession())
        watch.load()
        assertEquals(LiveTarget.Channel("other"), watch.target)
        assertEquals(listOf("get b1", "live other"), broadcasts.calls)
    }

    @Test
    fun 다시_읽기에_실패해도_보던_화면은_그대로다() = runTest {
        val broadcasts = FakeBroadcasts()
        val watch = LiveWatchController(LiveTarget.Channel("other"), broadcasts, FakePlayer(), signedInSession())
        watch.load()
        broadcasts.error = RepositoryError.Unreachable()
        watch.load()
        assertTrue(watch.broadcast != null && watch.refreshError != null)
        broadcasts.error = RepositoryError.Server(404, null)
        watch.load()
        assertEquals(Loadable.Failed("채널을 찾을 수 없습니다."), watch.phase)
    }

    // 라이브 댓글과 후원

    @Test
    fun 처음_읽은_후원은_알리지_않고_새_후원만_5초씩_알린다() = runTest {
        val first = Donation("d1", other, 1000, null, now)
        val donations = FakeDonations(listOf(first))
        val chat = LiveCommentsController("b1", FakeComments(), donations, signedInSession())
        val job = launch { chat.watch(active = true) }
        advanceTimeBy(1.seconds)
        assertNull(chat.alert)
        assertEquals(2, chat.items.size)
        donations.list = listOf(first, first.copy(id = "d2"), first.copy(id = "d3"))
        advanceTimeBy(3.seconds)
        assertEquals("d2", chat.alert?.id)
        advanceTimeBy(5.seconds)
        assertEquals("d3", chat.alert?.id)
        advanceTimeBy(5.seconds)
        assertNull(chat.alert)
        job.cancel()
    }

    @Test
    fun 라이브_댓글_쓰기() = runTest {
        val chat = LiveCommentsController("b1", FakeComments(), FakeDonations(), signedInSession())
        chat.load()
        chat.draft = "  "
        assertFalse(chat.canPost)
        chat.draft = " 안녕 "
        chat.post()
        assertEquals(listOf("댓글 1", "안녕"), chat.comments!!.map { it.body })
        assertEquals("", chat.draft)
        chat.hideComments("u2")
        assertEquals(1, chat.comments!!.size)
    }

    // 방송하기

    private suspend fun ready(
        broadcasting: FakeBroadcasting = FakeBroadcasting(), broadcasts: FakeBroadcasts = FakeBroadcasts(),
        publisher: FakePublisher = FakePublisher(),
    ) = BroadcastController(broadcasting, broadcasts, publisher, signedInSession()).apply {
        openCamera()
        title = "제목"
    }

    @Test
    fun 방송을_시작하고_끝낸다() = runTest {
        val publisher = FakePublisher()
        val broadcasts = FakeBroadcasts()
        val live = ready(broadcasts = broadcasts, publisher = publisher)
        assertTrue(live.canStart)
        live.start()
        assertEquals(Phase.OnAir("b1"), live.phase)
        // 방송 중에는 다른 탭으로 가도 카메라를 닫지 않는다
        live.leave()
        assertFalse("close" in publisher.calls)
        publisher.onConnectionChange?.invoke(false)
        assertTrue(live.error != null)
        publisher.onConnectionChange?.invoke(true)
        assertNull(live.error)
        live.end()
        assertEquals(Phase.Ended(dropped = false), live.phase)
        assertEquals("stop", publisher.calls.last())
        assertEquals("end b1", broadcasts.calls.last())
    }

    @Test
    fun 송출에_실패하면_만든_방송을_끝낸다() = runTest {
        val broadcasts = FakeBroadcasts()
        val live = ready(broadcasts = broadcasts, publisher = FakePublisher(PublisherError.NoH264()))
        live.start()
        assertEquals(Phase.Preview, live.phase)
        assertTrue(live.error!!.contains("H.264"))
        assertEquals(listOf("end b1"), broadcasts.calls)
    }

    @Test
    fun 연결하는_동안_끝내면_방송이_시작되지_않는다() = runTest {
        // 서버가 방송을 만드는 동안 그만두면 송출하지 않는다
        val broadcasting = FakeBroadcasting()
        val broadcasts = FakeBroadcasts()
        val publisher = FakePublisher()
        val live = ready(broadcasting, broadcasts, publisher)
        broadcasting.whileStarting = { live.end() }
        live.start()
        assertEquals(Phase.Ended(dropped = false), live.phase)
        assertFalse(publisher.calls.any { it.startsWith("publish") })
        assertEquals(listOf("end b1"), broadcasts.calls)

        // 미디어 서버에 붙는 동안 그만두면 붙자마자 끊는다
        broadcasting.whileStarting = {}
        publisher.whilePublishing = { live.end() }
        live.reset()
        live.title = "제목"
        live.start()
        assertEquals(Phase.Ended(dropped = false), live.phase)
        assertEquals("stop", publisher.calls.last())
        assertEquals(listOf("end b1", "end b1"), broadcasts.calls)

        // 앞에서 그만둔 것이 다음 방송에 남지 않는다
        publisher.whilePublishing = {}
        live.reset()
        live.title = "제목"
        live.start()
        assertEquals(Phase.OnAir("b1"), live.phase)
    }

    @Test
    fun 진행_중인_방송을_끝내고_다시_시작할_수_있다() = runTest {
        val live = ready(FakeBroadcasting(BroadcastStartResult.Blocked("b0", "이미 방송 중입니다.")))
        live.start()
        assertEquals("b0", live.blockingBroadcastId)
        live.endBlockingBroadcast()
        assertNull(live.blockingBroadcastId)
        assertNull(live.error)
    }

    @Test
    fun 서버가_먼저_끝내면_송출을_멈춘다() = runTest {
        val broadcasts = FakeBroadcasts()
        val publisher = FakePublisher()
        val live = ready(broadcasts = broadcasts, publisher = publisher)
        live.start()
        val job = launch { live.watchOnAir() }
        advanceTimeBy(4.seconds)
        assertEquals(Phase.OnAir("b1"), live.phase)
        broadcasts.single = broadcast(status = BroadcastStatus.ENDED)
        advanceTimeBy(3.seconds)
        assertEquals(Phase.Ended(dropped = true), live.phase)
        assertEquals("stop", publisher.calls.last())
        assertTrue(job.isCompleted)
    }

    // 동영상

    @Test
    fun 동영상_댓글_더_보기와_숨긴_댓글() = runTest {
        val comments = FakeComments()
        comments.pages = mapOf(
            null to CommentPage(listOf(comment("3"), comment("2", duse)), "c", 3),
            "c" to CommentPage(listOf(comment("2", duse), comment("1")), null, 3),
        )
        val controller = VideoCommentsController("v1", comments, signedInSession())
        controller.load()
        assertTrue(controller.hasMore)
        controller.loadMore()
        assertEquals(listOf("3", "2", "1"), controller.comments!!.map { it.id })
        comments.hidden = setOf("1")
        val job = launch { controller.watchHiddenComments() }
        advanceTimeBy(3100.milliseconds)
        job.cancel()
        assertEquals(2, controller.totalCount)
        controller.hideComments("u2")
        assertEquals(1, controller.totalCount)
        controller.startEditing(controller.comments!!.single())
        controller.editDraft = "고침"
        controller.saveEdit()
        assertEquals("고침", controller.comments!!.single().body)
        assertNull(controller.editingId)
    }

    @Test
    fun 업로드는_화면을_떠나도_남고_끝나면_비운다() = runTest {
        val source = object : VideoSource {
            override val name = "a.mp4"
            override val byteCount = 10L
            override val mimeType = null
            override fun open() = ByteArray(10).inputStream()
        }
        lateinit var controller: UploadController
        val repository = object : VideoUploadRepository {
            override suspend fun upload(upload: VideoUpload, progress: (Double) -> Unit): Video {
                progress(0.5)
                // 토큰 때문에 처음부터 다시 보내도 막대는 뒤로 가지 않는다
                progress(0.1)
                assertEquals(0.5, controller.progress!!, 0.0)
                controller.leave()
                assertTrue(controller.picked != null)
                return Video("v9", upload.title, null, VideoStatus.PROCESSING, duse, null, now)
            }
        }
        controller = UploadController(repository, signedInSession())
        controller.pick(source)
        controller.title = "제목"
        assertTrue(controller.canUpload)
        controller.upload()
        assertEquals("v9", controller.uploadedVideoId)
        assertNull(controller.picked)
        assertNull(controller.progress)
    }

    // 글자

    @Test
    fun 시간과_크기_글자() {
        assertEquals("2:36", TimeText.duration(156.27))
        assertEquals("1:02:03", TimeText.duration(3723.0))
        assertEquals("방금 전", TimeText.relative(now, now.plusSeconds(-5)))
        assertEquals("5분 전", TimeText.relative(now, now.plusSeconds(300)))
        assertEquals("3시간 전", TimeText.relative(now, now.plusSeconds(10800)))
        assertEquals("2026. 12. 22. 오전 12:00", TimeText.relative(now, now.plusSeconds(200000), ZoneOffset.UTC))
        assertEquals("12.3MB", ByteText.of(12_897_485))
        assertEquals("500.0MB", ByteText.of(500L * 1024 * 1024))
    }

    @Test
    fun 딥링크() {
        assertEquals(LiveTarget.Channel("두세"), AppLink.liveTarget("webbroadcast://live/@두세"))
        assertEquals(LiveTarget.Channel("두세"), AppLink.liveTarget("webbroadcast://live/@%EB%91%90%EC%84%B8"))
        assertEquals(LiveTarget.ByBroadcast("0f-1a"), AppLink.liveTarget("webbroadcast://live/0f-1a"))
        listOf("webbroadcast://live/", "webbroadcast://live/@", "webbroadcast://other/a", "https://live/a", "webbroadcast://live/a/b", "%%")
            .forEach { assertNull(it, AppLink.liveTarget(it)) }
    }

    @Test
    fun 오류_문구() {
        assertEquals("서버 문구", ErrorMessage.of(RepositoryError.Server(500, "서버 문구")))
        assertTrue(ErrorMessage.of(RepositoryError.Server(503, null)).contains("점검"))
        assertTrue(ErrorMessage.of(RepositoryError.Server(418, null)).contains("418"))
    }
}
