package dev.duse.live.app

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import dev.duse.live.domain.LiveTarget
import java.util.UUID
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/** 하단 탭. 순서대로 보인다 */
enum class Tab { LIVE, VIDEOS, BROADCAST, ACCOUNT }

/** 화면으로 가는 길 */
@Serializable
sealed interface Route {
    /** 탭의 첫 화면 */
    @Serializable
    data class Root(val tab: Tab) : Route

    /** 계정마다 하나인 라이브 주소 */
    @Serializable
    data class Live(val nickname: String) : Route

    /** 방송 id로 된 예전 링크 */
    @Serializable
    data class LiveById(val broadcastId: String) : Route

    @Serializable
    data class VideoDetail(val id: String) : Route

    @Serializable
    data class ChannelHome(val nickname: String) : Route

    @Serializable
    data object Upload : Route

    @Serializable
    data object SignUp : Route

    @Serializable
    data object ChangePassword : Route

    @Serializable
    data object Withdraw : Route

    @Serializable
    data object BlockedUsers : Route

    @Serializable
    data object FollowedChannels : Route

    @Serializable
    data object MyVideos : Route
}

/** 열어 둔 화면 하나. 위에 다른 화면이 쌓여 그려지지 않는 동안에도 Controller를 갖고 있는다 */
class Entry(val route: Route, val id: String = UUID.randomUUID().toString()) {
    private val retained = HashMap<String, Any>()

    @Suppress("UNCHECKED_CAST")
    fun <T : Any> retain(key: String, make: () -> T): T = retained.getOrPut(key, make) as T
}

/**
 * 탭마다 따로 쌓이는 화면들. 액티비티가 다시 만들어져도 남고, 프로세스가 죽었다 살아나면 저장해 둔 길로 되살린다
 */
class AppRouter {
    var tab by mutableStateOf(Tab.LIVE)
        private set
    private val stacks = mutableStateMapOf<Tab, List<Entry>>().apply {
        Tab.entries.forEach { put(it, listOf(Entry(Route.Root(it)))) }
    }

    /** 이미 보고 있는 탭을 다시 누르면 그 탭의 첫 화면으로 간다 */
    fun select(tab: Tab) {
        if (this.tab == tab) popToRoot(tab)
        this.tab = tab
    }

    fun stack(tab: Tab): List<Entry> = stacks.getValue(tab)
    val current: Entry get() = stack(tab).last()
    val entries: List<Entry> get() = Tab.entries.flatMap(::stack)

    fun push(route: Route) {
        // 빠르게 두 번 눌러도 같은 화면이 겹치지 않게 한다
        if (current.route == route) return
        stacks[tab] = stack(tab) + Entry(route)
    }

    fun replaceTop(route: Route) {
        stacks[tab] = stack(tab).dropLast(1) + Entry(route)
    }

    /** 이 화면이 맨 위일 때만 닫는다. 늦게 끝난 일이 다른 화면을 닫지 않게 한다 */
    fun close(entry: Entry) {
        for (tab in Tab.entries) {
            if (stack(tab).size > 1 && stack(tab).last() === entry) stacks[tab] = stack(tab).dropLast(1)
        }
    }

    fun popToRoot(tab: Tab) {
        stacks[tab] = stack(tab).take(1)
    }

    /**
     * 로그인하거나 로그아웃했을 때. 내 정보 탭은 처음부터 새로 연다. 첫 화면까지 바꿔야 앞 회원이 쓰던 Controller
     * (탈퇴 완료, 입력하던 비밀번호)가 남지 않는다. 가입 화면은 방송하기 탭에서도 열리므로 어느 탭에 있든 닫는다
     */
    fun signInChanged() {
        for (tab in Tab.entries) stacks[tab] = stack(tab).takeWhile { it.route != Route.SignUp }
        stacks[Tab.ACCOUNT] = listOf(Entry(Route.Root(Tab.ACCOUNT)))
    }

    /** 앱이 처리할 뒤로 가기가 있는가. 없으면 시스템이 앱을 닫거나 뒤로 보낸다 */
    val canGoBack: Boolean get() = stack(tab).size > 1 || tab != Tab.LIVE

    fun back() {
        if (stack(tab).size > 1) stacks[tab] = stack(tab).dropLast(1) else tab = Tab.LIVE
    }

    /** 앱 밖(webbroadcast:// 주소)에서 들어온 시청 화면 */
    fun openLive(target: LiveTarget) {
        val route = when (target) {
            is LiveTarget.Channel -> Route.Live(target.nickname)
            is LiveTarget.ByBroadcast -> Route.LiveById(target.id)
        }
        tab = Tab.LIVE
        stacks[Tab.LIVE] = listOf(stack(Tab.LIVE).first(), Entry(route))
    }

    // 프로세스가 죽었다 살아날 때

    @Serializable
    private data class SavedEntry(val id: String, val route: Route)

    @Serializable
    private data class Saved(val tab: Tab, val stacks: Map<Tab, List<SavedEntry>>)

    fun save(): String =
        Json.encodeToString(Saved(tab, Tab.entries.associateWith { tab -> stack(tab).map { SavedEntry(it.id, it.route) } }))

    fun restore(text: String) {
        val saved = runCatching { Json.decodeFromString<Saved>(text) }.getOrNull() ?: return
        saved.stacks.forEach { (tab, entries) ->
            if (entries.firstOrNull()?.route == Route.Root(tab)) stacks[tab] = entries.map { Entry(it.route, it.id) }
        }
        tab = saved.tab
    }
}
