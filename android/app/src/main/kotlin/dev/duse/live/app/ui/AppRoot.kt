package dev.duse.live.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import dev.duse.live.app.AppContainer
import dev.duse.live.app.Notices
import dev.duse.live.app.R
import dev.duse.live.app.Route
import dev.duse.live.app.Tab
import dev.duse.live.app.WindowController
import dev.duse.live.controllers.SessionController
import dev.duse.live.domain.LiveTarget

/** 하단 탭과 그 위의 화면. 전체화면과 PiP에서는 영상만 남긴다 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AppRoot(container: AppContainer, window: WindowController) {
    val router = container.router
    DuseTheme {
        CompositionLocalProvider(LocalContainer provides container, LocalWindow provides window) {
            Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                // 폰을 눕혀 방송하면 높이가 모자라 댓글이 안 보인다. 그동안은 탭 바를 접는다 (세우거나 방송을 끝내면 돌아온다)
                val broadcastsSideways = container.broadcast.isTransmitting && router.tab == Tab.BROADCAST &&
                    LocalConfiguration.current.screenHeightDp < 480
                val videoOnly = window.fullscreen != null || window.isInPip
                BackHandler(enabled = router.canGoBack) { router.back() }
                CloseAccountScreensOnSignInChange()
                Column(
                    if (videoOnly) Modifier.fillMaxSize().background(Color.Black) else Modifier.fillMaxSize()
                        .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)).imePadding(),
                ) {
                    Box(Modifier.weight(1f).fillMaxWidth()) { CurrentScreen() }
                    if (!videoOnly && !broadcastsSideways && !WindowInsets.isImeVisible) TabBar()
                }
                if (container.push.isExplaining) PushNotice()
                if (!videoOnly) ContentNotice()
            }
        }
    }
}

@Composable
private fun CurrentScreen() {
    val router = LocalContainer.current.router
    val saved = rememberSaveableStateHolder()
    // 닫은 화면의 스크롤 위치 등은 버린다
    LaunchedEffect(router) {
        var known = emptySet<String>()
        snapshotFlow { router.entries.mapTo(LinkedHashSet()) { it.id } }.collect { ids ->
            (known - ids).forEach(saved::removeState)
            known = ids
        }
    }
    val entry = router.current
    key(entry.id) {
        saved.SaveableStateProvider(entry.id) {
            CompositionLocalProvider(LocalEntry provides entry) {
                ModerationHost { RouteScreen(entry.route) { router.close(entry) } }
            }
        }
    }
}

@Composable
private fun RouteScreen(route: Route, close: () -> Unit) {
    when (route) {
        is Route.Root -> when (route.tab) {
            Tab.LIVE -> LiveListScreen()
            Tab.VIDEOS -> VideoListScreen()
            Tab.BROADCAST -> BroadcastScreen()
            Tab.ACCOUNT -> AccountRootScreen()
        }
        is Route.Live -> LiveWatchScreen(LiveTarget.Channel(route.nickname), close)
        is Route.LiveById -> LiveWatchScreen(LiveTarget.ByBroadcast(route.broadcastId), close)
        is Route.VideoDetail -> VideoDetailScreen(route.id, close)
        is Route.ChannelHome -> ChannelScreen(route.nickname, close)
        Route.Upload -> UploadScreen(close)
        Route.SignUp -> SignUpScreen(close)
        Route.ChangePassword -> ChangePasswordScreen(close)
        Route.Withdraw -> WithdrawScreen(close)
        Route.BlockedUsers -> BlockedUsersScreen(close)
        Route.FollowedChannels -> FollowedChannelsScreen(close)
        Route.MyVideos -> MyVideosScreen(close)
    }
}

/** 로그인 상태가 바뀌면 가입 화면과 내 정보 탭에 열어 둔 하위 화면을 닫는다. 가입하면 내 정보가, 로그아웃·탈퇴하면 로그인 화면이 보인다 */
@Composable
private fun CloseAccountScreensOnSignInChange() {
    val container = LocalContainer.current
    LaunchedEffect(container) {
        var before: Boolean? = null
        snapshotFlow { container.session.state }.collect { state ->
            if (state == SessionController.State.Checking) return@collect
            val signedIn = state is SessionController.State.SignedIn
            if (before != null && before != signedIn) container.router.signInChanged()
            before = signedIn
        }
    }
}

@Composable
private fun TabBar() {
    val container = LocalContainer.current
    val signedIn = container.session.member != null
    NavigationBar(containerColor = DuseColors.surface) {
        Tab.entries.forEach { tab ->
            val (icon, label) = when (tab) {
                Tab.LIVE -> R.drawable.ic_live to "라이브"
                Tab.VIDEOS -> R.drawable.ic_video to "동영상"
                Tab.BROADCAST -> R.drawable.ic_broadcast to "방송하기"
                Tab.ACCOUNT -> R.drawable.ic_person to if (signedIn) "내 정보" else "로그인"
            }
            NavigationBarItem(
                selected = container.router.tab == tab, onClick = { container.router.select(tab) },
                icon = { Icon(painterResource(icon), null) }, label = { Text(label, maxLines = 1) },
            )
        }
    }
}

/** 알림 권한을 묻기 전에 왜 쓰는지 알린다. 방송하기의 접근권한 안내(PermissionNotice)와 같은 까닭이다 */
@Composable
private fun PushNotice() {
    val push = LocalContainer.current.push
    val act = rememberAct()
    ConfirmDialog(
        title = "방송 시작 알림을 받을까요?",
        text = "팔로우한 채널이 방송을 시작하면 이 기기로 알려 드립니다. 다음을 누르면 기기에서 알림 권한(선택)을 허용할지 묻습니다. " +
            "허용하지 않아도 다른 기능은 그대로 쓸 수 있고, 내 정보에서 언제든 바꿀 수 있습니다.",
        confirm = "다음", dismiss = "나중에", danger = false, onDismiss = push::decline,
    ) { act { push.agree() } }
}

/**
 * 첫 실행 안내. 회원이 올린 콘텐츠를 보여 준다는 것을 알리고 확인을 받는다.
 * 버튼은 스크롤 밖 아래에 붙여 작은 화면에서도 늘 보이게 한다
 */
@Composable
private fun ContentNotice() {
    val container = LocalContainer.current
    var accepted by remember { mutableStateOf(container.notices.isAccepted(Notices.CONTENT)) }
    if (accepted) return
    val browse = rememberBrowser()
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(
            Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing).padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Column(
                Modifier.weight(1f).widthIn(max = 560.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
            ) {
                Text("Duse Live를 시작하기 전에", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                Text(emphasized("Duse Live는 회원이 직접 올린 *라이브 방송, 동영상, 채팅*을 보여 줍니다."))
                Text("운영자가 미리 검토하지 않으므로 일부 콘텐츠가 불쾌하거나 어린이에게 적합하지 않을 수 있습니다.")
                Text(
                    emphasized(
                        "이용약관이나 커뮤니티 가이드라인을 어기는 콘텐츠는 *신고*로 알려 주세요. 운영자가 확인하고 내립니다. " +
                            "불쾌한 회원은 *차단*할 수 있습니다.",
                    ),
                )
                LinkText("이용약관 보기") { browse(container.links.terms) }
            }
            Box(Modifier.widthIn(max = 560.dp).padding(top = 16.dp)) {
                WideButton("확인하고 시작") {
                    container.notices.accept(Notices.CONTENT)
                    accepted = true
                }
            }
        }
    }
}

/** *별표* 사이를 굵게 */
internal fun emphasized(text: String) = buildAnnotatedString {
    text.split("*").forEachIndexed { index, part ->
        if (index % 2 == 1) withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(part) } else append(part)
    }
}
