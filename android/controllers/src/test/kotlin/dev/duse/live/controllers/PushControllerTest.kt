package dev.duse.live.controllers

import dev.duse.live.domain.RepositoryError
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PushControllerTest {
    private val repository = FakePush()
    private val system = FakePushSystem()
    private val settings = FakePushSettings()
    private val auth = FakeAuth()
    private val session = SessionController(auth)
    private val push by lazy { PushController(repository, system, settings, session) }

    @Test
    fun 로그인해야_번호를_받아_한_번만_등록한다() = runTest {
        push.sync()
        assertEquals(emptyList<String>(), system.calls)
        session.signedIn(duseMember)
        push.sync()
        assertEquals(listOf("register"), system.calls)
        push.tokenReceived("t1")
        push.sync()
        assertEquals(listOf("register t1"), repository.calls)
        push.tokenReceived("t2")
        assertEquals(listOf("register t1", "register t2"), repository.calls)
    }

    @Test
    fun 등록에_실패하면_다음에_다시_한다() = runTest {
        session.signedIn(duseMember)
        repository.error = RepositoryError.Unreachable()
        push.tokenReceived("t1")
        repository.error = null
        push.sync()
        assertEquals(listOf("register t1", "register t1"), repository.calls)
    }

    @Test
    fun 로그아웃하기_전에_등록을_지우고_다음_회원으로_다시_등록한다() = runTest {
        session.signedIn(duseMember)
        push.tokenReceived("t1")
        session.logOut()
        assertEquals(listOf("register t1", "unregister t1"), repository.calls)
        push.sync()
        session.signedIn(duseMember)
        push.sync()
        assertEquals("register t1", repository.calls.last())
        assertEquals(3, repository.calls.size)
    }

    @Test
    fun 앱을_새로_켠_뒤_번호를_못_받아도_로그아웃하면_지난_등록을_지운다() = runTest {
        settings.registeredToken = "old"
        session.signedIn(duseMember)
        push.sync()
        session.logOut()
        assertEquals(listOf("unregister old"), repository.calls)
        assertNull(settings.registeredToken)
    }

    @Test
    fun 처음_팔로우할_때_한_번만_알리고_묻는다() = runTest {
        system.state = PushPermission.NOT_ASKED
        session.signedIn(duseMember)
        push.followed()
        assertTrue(push.isExplaining)
        assertEquals(emptyList<String>(), system.calls)
        push.decline()
        push.followed()
        assertFalse(push.isExplaining)
        // 내 정보에서는 언제든 켤 수 있다
        push.turn(true)
        assertTrue(push.isExplaining)
        push.agree()
        assertTrue(push.isOn)
        assertEquals(listOf("ask", "register"), system.calls)
    }

    @Test
    fun 권한을_거절하면_등록하지_않는다() = runTest {
        system.state = PushPermission.NOT_ASKED
        system.answer = false
        session.signedIn(duseMember)
        push.followed()
        push.agree()
        assertEquals(PushPermission.DENIED, push.permission)
        assertEquals(listOf("ask"), system.calls)
    }

    @Test
    fun 끄면_등록을_지우고_다시_켤_때까지_등록하지_않는다() = runTest {
        session.signedIn(duseMember)
        push.tokenReceived("t1")
        push.turn(false)
        assertTrue(settings.isDisabled)
        push.sync()
        assertEquals(listOf("register t1", "unregister t1"), repository.calls)
        push.turn(true)
        assertEquals("register t1", repository.calls.last())
    }

    @Test
    fun 알림을_쓸_수_없는_기기에서는_묻지도_등록하지도_않는다() = runTest {
        system.isAvailable = false
        system.state = PushPermission.NOT_ASKED
        session.signedIn(duseMember)
        push.followed()
        system.state = PushPermission.ALLOWED
        push.sync()
        assertFalse(push.isExplaining)
        assertEquals(emptyList<String>(), system.calls)
    }

    @Test
    fun 끌_때_서버에_닿지_못하면_다음에_다시_지운다() = runTest {
        session.signedIn(duseMember)
        push.tokenReceived("t1")
        repository.error = RepositoryError.Unreachable()
        push.turn(false)
        repository.error = null
        push.sync()
        push.sync()
        assertEquals(listOf("register t1", "unregister t1", "unregister t1"), repository.calls)
        assertNull(settings.registeredToken)
    }
}
