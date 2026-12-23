package dev.duse.live.app

import dev.duse.live.app.media.VideoRelay
import dev.duse.live.domain.LiveTarget
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class AppTest {
    @Test
    fun 화면을_쌓고_뒤로_간다() {
        val router = AppRouter()
        assertFalse(router.canGoBack)
        router.push(Route.Live("a"))
        router.push(Route.Live("a"))
        assertEquals(2, router.stack(Tab.LIVE).size)
        val live = router.current
        router.push(Route.ChannelHome("a"))
        // 늦게 끝난 일이 위에 열린 다른 화면을 닫지 않는다
        router.close(live)
        assertEquals(3, router.stack(Tab.LIVE).size)
        router.back()
        assertSame(live, router.current)
        router.select(Tab.VIDEOS)
        router.back()
        assertEquals(Tab.LIVE, router.tab)
        assertSame(live, router.current)
        router.select(Tab.LIVE)
        assertFalse(router.canGoBack)
    }

    @Test
    fun 프로세스가_죽었다_살아나도_같은_화면이다() {
        val router = AppRouter()
        router.select(Tab.VIDEOS)
        router.push(Route.VideoDetail("v1"))
        router.push(Route.Upload)
        val restored = AppRouter().apply { restore(router.save()) }
        assertEquals(Tab.VIDEOS, restored.tab)
        assertEquals(router.entries.map { it.id to it.route }, restored.entries.map { it.id to it.route })
        restored.restore("깨진 값")
        assertEquals(Tab.VIDEOS, restored.tab)
    }

    @Test
    fun 밖에서_연_시청_화면은_라이브_탭에_새로_열린다() {
        val router = AppRouter()
        router.push(Route.Live("a"))
        val before = router.current
        router.select(Tab.ACCOUNT)
        router.openLive(LiveTarget.ByBroadcast("b1"))
        assertEquals(Tab.LIVE, router.tab)
        assertEquals(Route.LiveById("b1"), router.current.route)
        assertNotSame(before, router.current)
        assertEquals(2, router.stack(Tab.LIVE).size)
    }

    @Test
    fun 화면은_Controller를_한_번만_만든다() {
        val entry = Entry(Route.Upload)
        val first = entry.retain("a") { Any() }
        assertSame(first, entry.retain("a") { Any() })
    }

    @Test
    fun 한_장이라도_받은_뒤_3초_동안_없으면_멈춘_것이다() {
        assertFalse(VideoRelay.isStalled(null, 10_000))
        assertFalse(VideoRelay.isStalled(8_000, 10_000))
        assertTrue(VideoRelay.isStalled(7_000, 10_000))
    }

    @Test
    fun 로그인_상태가_바뀌면_가입_화면과_내_정보의_하위_화면을_닫는다() {
        val router = AppRouter()
        router.push(Route.Live("a"))
        router.select(Tab.BROADCAST)
        router.push(Route.SignUp)
        router.select(Tab.ACCOUNT)
        val account = router.current
        router.push(Route.Withdraw)
        router.signInChanged()
        assertEquals(listOf(Route.Root(Tab.BROADCAST)), router.stack(Tab.BROADCAST).map { it.route })
        assertEquals(listOf(Route.Root(Tab.ACCOUNT)), router.stack(Tab.ACCOUNT).map { it.route })
        // 앞 회원의 Controller가 남지 않게 첫 화면도 새것이다
        assertNotSame(account, router.stack(Tab.ACCOUNT).first())
        assertEquals(2, router.stack(Tab.LIVE).size)
    }
}
