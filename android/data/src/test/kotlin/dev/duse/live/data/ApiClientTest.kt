package dev.duse.live.data

import dev.duse.live.domain.BroadcastStartResult
import dev.duse.live.domain.BroadcastStatus
import dev.duse.live.domain.CommentTarget
import dev.duse.live.domain.ReportOutcome
import dev.duse.live.domain.ReportReason
import dev.duse.live.domain.ReportTarget
import dev.duse.live.domain.RepositoryError
import dev.duse.live.domain.VideoSource
import dev.duse.live.domain.VideoUpload
import java.time.Instant
import kotlinx.coroutines.runBlocking
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test

private const val OWNER = """{"id":"u1","nickname":"duse","channelName":"두세"}"""
private const val COMMENT = """{"id":"c1","body":"안녕","author":$OWNER,"createdAt":"2026-12-22T01:02:03Z"}"""

class ApiClientTest {
    private class MemoryVault(var text: String? = null) : CookieVault {
        override fun load() = text
        override fun save(text: String?) { this.text = text }
    }

    private val server = MockWebServer()
    private val vault = MemoryVault()
    private lateinit var api: ApiClient

    @Before
    fun setUp() {
        server.start()
        api = client()
    }

    @After
    fun tearDown() = server.close()

    private fun client(): ApiClient {
        val origin = server.url("/").toString().trimEnd('/')
        return ApiClient(ServerConfig(origin, "$origin/hls", "$origin/whip"), PersistentCookieJar(vault))
    }

    private fun reply(status: Int, body: String = "", vararg cookies: String) = server.enqueue(
        MockResponse.Builder().code(status).body(body).apply { cookies.forEach { addHeader("Set-Cookie", it) } }.build(),
    )

    private fun me(token: String) = reply(200, """{"user":null}""", "XSRF-TOKEN=$token; Path=/")

    @Test
    fun 알림_받을_기기를_Android로_등록하고_지운다() = runBlocking {
        me("t1")
        reply(204)
        reply(204)
        val push = RemotePushRepository(api)
        push.register("fid-1")
        push.unregister("fid-1")
        server.takeRequest()
        for (method in listOf("PUT", "DELETE")) {
            val request = server.takeRequest()
            assertEquals("$method /api/push/devices", "${request.method} ${request.target}")
            assertEquals("""{"token":"fid-1","platform":"ANDROID"}""", request.body!!.utf8())
        }
    }

    @Test
    fun 토큰이_없으면_먼저_받아서_보낸다() = runBlocking {
        me("t1")
        reply(200, COMMENT)
        val comment = RemoteCommentRepository(api).write("안녕", CommentTarget.OnBroadcast("b1"))
        assertEquals("안녕", comment.body)
        assertEquals("/api/auth/me", server.takeRequest().target)
        val post = server.takeRequest()
        assertEquals("POST /api/broadcasts/b1/comments", "${post.method} ${post.target}")
        assertEquals("t1", post.headers["X-XSRF-TOKEN"])
        assertTrue(post.headers["Cookie"]!!.contains("XSRF-TOKEN=t1"))
    }

    @Test
    fun 거절되면_토큰을_새로_받아_한_번만_다시_보낸다() = runBlocking {
        me("old")
        reply(403)
        me("new")
        reply(403, """{"detail":"권한이 없습니다."}""")
        try {
            RemoteBroadcastRepository(api).end("b1")
            fail()
        } catch (e: RepositoryError.Server) {
            assertEquals(403, e.status)
            assertEquals("권한이 없습니다.", e.detail)
        }
        assertEquals(4, server.requestCount)
        repeat(3) { server.takeRequest() }
        assertEquals("new", server.takeRequest().headers["X-XSRF-TOKEN"])
    }

    @Test
    fun 로그인_쿠키는_앱을_다시_켜도_남고_로그아웃하면_지워진다() = runBlocking {
        reply(200, """{"user":null}""", "SESSION=s1; Path=/; HttpOnly", "XSRF-TOKEN=t; Path=/")
        RemoteAuthRepository(api).currentMember()
        api = client()
        reply(500)
        try {
            RemoteAuthRepository(api).logOut()
        } catch (_: RepositoryError) {
        }
        server.takeRequest()
        assertTrue(server.takeRequest().headers["Cookie"]!!.contains("SESSION=s1"))
        // 서버가 실패해도 이 기기에서는 지워진다
        assertNull(vault.text)
        // 다음 로그인은 새 토큰부터 받는다 (0.1.8의 "요청이 거부되었습니다")
        me("t2")
        reply(200, """{"user":{"id":"u1","email":"a@b.co","nickname":"duse","emailVerified":true}}""")
        assertEquals("duse", RemoteAuthRepository(api).logIn("a@b.co", "password").nickname)
        assertNull(server.takeRequest().headers["Cookie"])
        assertEquals("t2", server.takeRequest().headers["X-XSRF-TOKEN"])
    }

    @Test
    fun 오류를_구분한다() = runBlocking {
        reply(401)
        reply(200, "<html>")
        val broadcasts = RemoteBroadcastRepository(api)
        assertTrue(runCatching { broadcasts.fetchLiveBoard() }.exceptionOrNull() is RepositoryError.Unauthorized)
        assertTrue(runCatching { broadcasts.fetchLiveBoard() }.exceptionOrNull() is RepositoryError.InvalidResponse)
        server.close()
        assertTrue(runCatching { broadcasts.fetchLiveBoard() }.exceptionOrNull() is RepositoryError.Unreachable)
    }

    @Test
    fun 채널의_라이브를_읽는다() = runBlocking {
        reply(
            200,
            """{"owner":$OWNER,"blocked":false,"lastEndedAt":null,"새필드":1,"broadcast":{"id":"b1","title":"제목","status":"LIVE",
            "owner":$OWNER,"createdAt":"2026-12-22T01:02:03.123456Z","startedAt":"2026-12-22T01:02:05Z","webrtcUrl":"/whip/b1/whep","viewerCount":3}}""",
        )
        val live = RemoteBroadcastRepository(api).fetchChannelLive("두 세")
        assertEquals("/api/channels/%EB%91%90%20%EC%84%B8/live", server.takeRequest().target)
        assertEquals(BroadcastStatus.LIVE, live.broadcast!!.status)
        assertEquals(Instant.parse("2026-12-22T01:02:03.123456Z"), live.broadcast!!.createdAt)
        assertTrue(live.broadcast!!.webRtcUrl!!.endsWith("/whip/b1/whep"))
    }

    @Test
    fun 진행_중인_방송이_있으면_막힌다() = runBlocking {
        me("t")
        reply(409, """{"detail":"이미 방송 중입니다.","activeBroadcastId":"b0"}""")
        assertEquals(BroadcastStartResult.Blocked("b0", "이미 방송 중입니다."), RemoteBroadcastingRepository(api).start("제목", false))
    }

    @Test
    fun 송출_주소에_키를_붙인다() = runBlocking {
        me("t")
        reply(
            201,
            """{"broadcast":{"id":"b1","title":"t","status":"PENDING","owner":$OWNER,"createdAt":"2026-12-22T01:02:03Z"},
            "streamKey":"a+b","whipUrl":"/whip/live/b1/whip"}""",
        )
        val started = RemoteBroadcastingRepository(api).start("t", true) as BroadcastStartResult.Started
        assertTrue(started.publishUrl.endsWith("/whip/live/b1/whip?key=a%2Bb"))
    }

    @Test
    fun 이미_신고했으면_오류가_아니다() = runBlocking {
        me("t")
        reply(409)
        assertEquals(
            ReportOutcome.ALREADY_REPORTED,
            RemoteModerationRepository(api).report(ReportTarget.OfVideo("v1"), ReportReason.SPAM, ""),
        )
    }

    @Test
    fun 파일을_나눠_보내며_진행률을_알린다() = runBlocking {
        me("t")
        reply(201, """{"id":"v1","title":"영상","status":"PROCESSING","owner":$OWNER,"createdAt":"2026-12-22T01:02:03Z"}""")
        val bytes = ByteArray(300_000) { it.toByte() }
        val source = object : VideoSource {
            override val name = "영상.mp4"
            override val byteCount = bytes.size.toLong()
            override val mimeType = "video/mp4"
            override fun open() = bytes.inputStream()
        }
        val progress = mutableListOf<Double>()
        RemoteVideoUploadRepository(api).upload(VideoUpload(source, "영상", ""), progress::add)
        assertEquals(progress.sorted(), progress)
        assertTrue(progress.size > 2)
        assertEquals(1.0, progress.last(), 0.0)
        server.takeRequest()
        val body = server.takeRequest().body!!.utf8()
        assertTrue(body.contains("name=\"title\"") && body.contains("filename=\"영상.mp4\""))
    }

    @Test
    fun 보내는_중에_파일을_읽지_못해도_앱이_죽지_않는다() = runBlocking {
        me("t")
        val source = object : VideoSource {
            override val name = "영상.mp4"
            override val byteCount = 10L
            override val mimeType = "video/mp4"
            override fun open() = throw SecurityException("권한 없음")
        }
        val died = mutableListOf<Throwable>()
        val before = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { _, e -> synchronized(died) { died += e } }
        try {
            val result = runCatching { RemoteVideoUploadRepository(api).upload(VideoUpload(source, "영상", "")) {} }
            assertTrue(result.exceptionOrNull() is RepositoryError.UnreadableFile)
            Thread.sleep(200)
            synchronized(died) { assertEquals(emptyList<Throwable>(), died) }
        } finally {
            Thread.setDefaultUncaughtExceptionHandler(before)
        }
    }

    @Test
    fun SDP는_charset_없이_보낸다() = runBlocking {
        reply(201, "answer")
        val answer = SdpClient().exchange(server.url("/whip").toString(), "offer")!!
        assertEquals("answer", answer.sdp)
        assertEquals("application/sdp", server.takeRequest().headers["Content-Type"])
    }

    @Test
    fun 상대_주소를_서버별로_나눈다() {
        val config = ServerConfig("https://a", "https://a/hls", "http://m:8889")
        assertEquals("https://a/hls/x.m3u8", config.resolve("/hls/x.m3u8"))
        assertEquals("http://m:8889/x/whep", config.resolve("/whip/x/whep"))
        assertEquals("https://a/hlsx", config.resolve("/hlsx"))
        assertEquals("https://b/c", config.resolve("https://b/c"))
    }

    @Test
    fun 화질_목록() {
        val text = """
            #EXTM3U
            #EXT-X-STREAM-INF:BANDWIDTH=1000,CODECS="avc1,mp4a",RESOLUTION=854x480
            a.m3u8
            #EXT-X-STREAM-INF:RESOLUTION=1280x720,BANDWIDTH=2000
            b.m3u8
            #EXT-X-STREAM-INF:RESOLUTION=1280x720,BANDWIDTH=3000
            c.m3u8
        """.trimIndent()
        val qualities = MasterPlaylist.qualities(text)
        assertEquals(listOf("720p" to 3000, "480p" to 1000), qualities.map { it.label to it.bandwidth })
        // 하나뿐이면 고를 것이 없다
        assertTrue(MasterPlaylist.qualities(text.lines().take(3).joinToString("\n")).isEmpty())
        assertFalse(qualities.isEmpty())
    }
}
