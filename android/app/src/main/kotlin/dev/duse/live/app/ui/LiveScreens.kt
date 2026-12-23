package dev.duse.live.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import dev.duse.live.app.Fullscreen
import dev.duse.live.app.R
import dev.duse.live.app.Route
import dev.duse.live.app.media.VideoSurface
import dev.duse.live.app.media.WhepPlayer
import dev.duse.live.controllers.ChatItem
import dev.duse.live.controllers.LiveCommentsController
import dev.duse.live.controllers.LiveListController
import dev.duse.live.controllers.LiveWatchController
import dev.duse.live.controllers.TimeText
import dev.duse.live.controllers.VideoCommentsController
import dev.duse.live.controllers.WritePermission
import dev.duse.live.domain.Broadcast
import dev.duse.live.domain.BroadcastStatus
import dev.duse.live.domain.ChannelLive
import dev.duse.live.domain.Comment
import dev.duse.live.domain.Donation
import dev.duse.live.domain.LivePlaybackState
import dev.duse.live.domain.LiveTarget
import dev.duse.live.domain.ReportTarget
import java.text.NumberFormat
import java.util.Locale
import kotlinx.coroutines.delay

/** 라이브 탭. 지금 방송 중인 방송과 최근 끝난 방송 */
@Composable
fun LiveListScreen() {
    val container = LocalContainer.current
    val controller = retained { LiveListController(container.broadcasts) }
    WhileVisible(controller) { controller.load() }
    Screen("라이브", onBack = null) {
        LoadableView(controller.phase, "방송 목록을 불러오지 못했습니다", controller::load) { board ->
            Refreshable(controller::load) {
                CardGrid {
                    if (board.live.isEmpty()) {
                        fullRow {
                            MutedText("지금 방송 중인 방송이 없습니다.", Modifier.fillMaxWidth().padding(vertical = 40.dp))
                        }
                    }
                    items(board.live.size, key = { board.live[it].id }) { index -> OpenableCard(board.live[index]) }
                    if (board.recentlyEnded.isNotEmpty()) {
                        fullRow { SectionTitle("종료된 방송") }
                        items(board.recentlyEnded.size, key = { board.recentlyEnded[it].id }) { index ->
                            OpenableCard(board.recentlyEnded[index])
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun OpenableCard(broadcast: Broadcast) {
    val router = LocalContainer.current.router
    BroadcastCard(broadcast) { router.push(Route.Live(broadcast.owner.nickname)) }
}

/**
 * 라이브 시청: 영상(WHEP), 제목과 방송 시간, Owner 조작, 댓글. 주소는 계정마다 하나라서 그 계정이 지금 하는 방송을 보여 주고,
 * 방송하지 않을 때는 오프라인 안내를 보여 준다. 넓으면 댓글을 오른쪽에, 좁으면 아래에 둔다
 */
@Composable
fun LiveWatchScreen(target: LiveTarget, close: () -> Unit) {
    val container = LocalContainer.current
    val window = LocalWindow.current
    val context = LocalContext.current
    val player = retained { container.newLivePlayer() }
    val controller = retained { LiveWatchController(target, container.broadcasts, player, container.session) }
    // 처음 읽기에 실패하면 watch가 끝난다. 다시 시도는 attempt를 올려 새로 시작한다
    var attempt by remember { mutableIntStateOf(0) }
    WhileVisible(controller, attempt) { controller.watch() }

    val playing = controller.playback == LivePlaybackState.PLAYING
    LaunchedEffect(playing) {
        window.keepScreenOn(controller, playing)
        // 방송이 끊기거나 끝나면 전체화면을 닫는다
        if (!playing) window.showFullscreen(null)
        // 홈으로 나가면 PiP로 이어 본다. 방송자가 폰을 돌리면 창 모양도 따라 바뀐다
        window.setPip(if (playing) player.video.aspectRatio ?: (16f / 9) else null)
        while (playing) {
            delay(1000)
            window.setPip(player.video.aspectRatio ?: (16f / 9))
        }
    }
    DisposableEffect(controller) {
        onDispose {
            window.keepScreenOn(controller, false)
            window.showFullscreen(null)
            window.setPip(null)
        }
    }

    if (window.isInPip || window.fullscreen != null) {
        BackHandler(enabled = window.fullscreen != null) { window.showFullscreen(null) }
        LiveStage(player, controller, Modifier.fillMaxSize())
        return
    }

    val live = controller.live
    val moderation = LocalModeration.current
    Screen(
        title = live?.owner?.channelName ?: "라이브", onBack = close,
        actions = {
            if (live != null && !live.blocked) {
                OverflowMenu(
                    "더보기: 공유·신고·차단",
                    listOf(MenuItem("공유") { context.shareLink(container.links.live(live.owner.nickname)) }) +
                        // 차단하면 그 회원의 방송이 보이지 않으므로 시청 화면을 닫는다
                        live.broadcast?.let { moderation.menu(ReportTarget.OfBroadcast(it.id), live.owner, close) }.orEmpty(),
                )
            }
        },
    ) {
        LoadableView(controller.phase, retry = { attempt++ }) { loaded ->
            val broadcast = loaded.broadcast
            when {
                loaded.blocked -> MessageView("차단한 회원의 방송입니다", "내 정보 > 차단한 회원에서 차단을 풀 수 있습니다.")
                broadcast == null -> OfflineView(loaded, controller.refreshError)
                else -> WatchLayout(
                    stage = { LiveStage(player, controller, it) },
                    info = { BroadcastInfo(controller, broadcast) },
                    // 다음 방송이 시작되면 그 방송의 댓글로 바뀐다
                    comments = { key(broadcast.id) { LiveComments(broadcast.id, it) } },
                )
            }
        }
    }
    if (controller.isRenaming) RenameDialog(controller)
}

@Composable
private fun WatchLayout(
    stage: @Composable (Modifier) -> Unit, info: @Composable () -> Unit, comments: @Composable (Modifier) -> Unit,
) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        if (maxWidth > maxHeight && maxWidth >= 700.dp) {
            val stageHeight = minOf((maxWidth - 340.dp) * 9 / 16, maxHeight * 0.7f)
            Row {
                Column(Modifier.weight(1f).fillMaxHeight()) {
                    stage(Modifier.fillMaxWidth().height(stageHeight))
                    Column(Modifier.verticalScroll(rememberScrollState())) { info() }
                }
                VerticalDivider()
                comments(Modifier.width(340.dp).fillMaxHeight())
            }
        } else {
            // 키보드가 올라와 낮아져도 댓글 자리가 남게 한다
            val stageHeight = minOf(maxWidth * 9 / 16, maxHeight * 0.45f)
            Column {
                stage(Modifier.fillMaxWidth().height(stageHeight))
                info()
                HorizontalDivider()
                comments(Modifier.fillMaxWidth().weight(1f))
            }
        }
    }
}

/** 영상과 그 위의 안내. 전체화면과 PiP에서도 같은 것을 쓴다 */
@Composable
private fun LiveStage(player: WhepPlayer, controller: LiveWatchController, modifier: Modifier) {
    val container = LocalContainer.current
    val window = LocalWindow.current
    val status = controller.broadcast?.status
    Box(modifier.background(Color.Black), contentAlignment = Alignment.Center) {
        if (status == BroadcastStatus.LIVE) VideoSurface(player.video, container.rtc.egl, Modifier.fillMaxSize())
        when {
            status == BroadcastStatus.PENDING -> StageNotice("방송 준비 중입니다.", spinner = true)
            status != BroadcastStatus.LIVE -> StageNotice("방송이 종료되었습니다.", spinner = false)
            controller.playback == LivePlaybackState.PLAYING -> {
                StallNotice(player)
                if (!window.isInPip) {
                    val full = window.fullscreen != null
                    if (!full && window.canEnterPip) {
                        AppIconButton(
                            R.drawable.ic_pip, "화면 속 화면으로 보기",
                            Modifier.align(Alignment.BottomStart).padding(8.dp).background(Color(0x80000000), RoundedCornerShape(50)),
                        ) { window.enterPip() }
                    }
                    AppIconButton(
                        if (full) R.drawable.ic_fullscreen_exit else R.drawable.ic_fullscreen,
                        if (full) "전체화면 닫기" else "전체화면",
                        Modifier.align(Alignment.BottomEnd).padding(8.dp).background(Color(0x80000000), RoundedCornerShape(50)),
                    ) { window.showFullscreen(if (full) null else Fullscreen.LANDSCAPE) }
                }
            }
            controller.playback == LivePlaybackState.RECONNECTING -> StageNotice("다시 연결하는 중…", spinner = true)
            else -> StageNotice("연결하는 중…", spinner = true)
        }
    }
}

/** 방송자가 앱을 나가면 마지막 장면에서 멈춘다. 그때 알린다 */
@Composable
private fun StallNotice(player: WhepPlayer) {
    var stalled by remember(player) { mutableStateOf(false) }
    LaunchedEffect(player) {
        while (true) {
            stalled = player.video.isStalled
            delay(500)
        }
    }
    if (stalled) {
        Text(
            "방송 화면이 잠시 멈췄습니다.\n방송자가 돌아오면 이어집니다.",
            Modifier.background(Color(0x99000000), RoundedCornerShape(10.dp)).padding(horizontal = 14.dp, vertical = 10.dp),
            color = Color.White, textAlign = TextAlign.Center, style = MaterialTheme.typography.bodySmall,
        )
    }
}

@Composable
private fun StageNotice(text: String, spinner: Boolean) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (spinner) CircularProgressIndicator(color = Color.White)
        Text(text, color = Color.White)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BroadcastInfo(controller: LiveWatchController, broadcast: Broadcast) {
    val router = LocalContainer.current.router
    val act = rememberAct()
    var confirmsEnd by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(broadcast.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp),
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            ChannelLink(broadcast.owner.channelName) { router.push(Route.ChannelHome(broadcast.owner.nickname)) }
            if (broadcast.isLive) {
                Tag("LIVE")
                broadcast.startedAt?.let { MutedText("${TimeText.elapsed(it, rememberNow())} 방송 중") }
                broadcast.viewerCount?.let { MutedText("· ${viewerCountText(it)}") }
            }
        }
        controller.refreshError?.let { Text(it, color = DuseColors.warning, style = MaterialTheme.typography.bodySmall) }
        if (controller.isOwner) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SmallButton("제목 수정", enabled = !controller.isBusy) { controller.startRenaming() }
                SmallButton("방송 종료", enabled = !controller.isBusy, danger = true) { confirmsEnd = true }
            }
            ErrorText(controller.ownerError)
        }
    }
    if (confirmsEnd) {
        ConfirmDialog("방송을 종료할까요?", "종료", onDismiss = { confirmsEnd = false }) { act { controller.end() } }
    }
}

@Composable
fun ChannelLink(name: String, onClick: () -> Unit) {
    Text(name, Modifier.clickable(onClick = onClick).padding(vertical = 4.dp), fontWeight = FontWeight.Bold, color = DuseColors.accent)
}

@Composable
private fun RenameDialog(controller: LiveWatchController) {
    val act = rememberAct()
    AlertDialog(
        onDismissRequest = { controller.isRenaming = false },
        title = { Text("제목 수정") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                AppTextField(controller.draftTitle, { controller.draftTitle = it }, "제목", ime = ImeAction.Done)
                ErrorText(controller.titleError ?: controller.ownerError)
            }
        },
        confirmButton = {
            TextButton({ act { controller.rename() } }, enabled = controller.canRename) { Text("저장") }
        },
        dismissButton = { TextButton({ controller.isRenaming = false }) { Text("취소") } },
    )
}

/** 방송하지 않을 때. 몇 초마다 다시 읽다가 방송을 켜면 같은 화면에서 재생한다 */
@Composable
private fun OfflineView(live: ChannelLive, refreshError: String?) {
    val push = LocalContainer.current.push
    val router = LocalContainer.current.router
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        Column(
            Modifier.fillMaxWidth().aspectRatio(16f / 9).background(Color.Black),
            verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text("지금은 방송 중이 아닙니다.", color = Color.White)
            live.lastEndedAt?.let { MutedText("마지막 방송 ${TimeText.relative(it)} 종료") }
        }
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(live.owner.channelName, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            ChannelLink("@${live.owner.nickname} 채널 보기") { router.push(Route.ChannelHome(live.owner.nickname)) }
            MutedText(
                "방송을 시작하면 이 화면에서 바로 재생됩니다. " +
                    if (push.isAvailable) "채널을 팔로우하면 방송 시작 알림을 받습니다."
                    else "채널을 팔로우하면 내 정보에서 방송 중인지 볼 수 있습니다.",
            )
            refreshError?.let { Text(it, color = DuseColors.warning, style = MaterialTheme.typography.bodySmall) }
        }
    }
}

private fun won(amount: Long) = "${NumberFormat.getInstance(Locale.KOREA).format(amount)}원"

/** 라이브 댓글과 후원. 위가 오래된 것, 아래가 새 것이고 쓰기 칸은 맨 아래다. 새 후원은 위에 5초 동안 알린다 */
@Composable
fun LiveComments(broadcastId: String, modifier: Modifier = Modifier) {
    val container = LocalContainer.current
    val controller = LocalEntry.current.retain("comments-$broadcastId") {
        LiveCommentsController(broadcastId, container.comments, container.donations, container.session)
    }
    WhileVisible(controller) { controller.watch(active = true) }

    val items = controller.items
    val list = rememberLazyListState()
    LaunchedEffect(items.lastOrNull()?.key) {
        // 위로 올려 읽는 중이면 끌어내리지 않는다
        val lastVisible = list.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
        if (items.isNotEmpty() && (lastVisible <= 1 || lastVisible >= items.size - 3)) list.animateScrollToItem(items.size)
    }
    Column(modifier) {
        controller.alert?.let { DonationAlert(it) }
        LazyColumn(
            Modifier.weight(1f).fillMaxWidth().hidesKeyboardOnScroll(), list, contentPadding = PaddingValues(16.dp, 12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            item(key = "notice") { ChatNotice() }
            if (controller.comments != null && items.isEmpty()) item(key = "empty") { MutedText("아직 댓글이 없습니다.") }
            items(items, key = { it.key }) { item ->
                when (item) {
                    is ChatItem.OfComment -> LiveCommentRow(item.comment) { controller.hideComments(item.comment.author.id) }
                    is ChatItem.OfDonation -> DonationRow(item.donation)
                }
            }
        }
        if (controller.comments == null) ErrorText(controller.loadError, Modifier.padding(horizontal = 16.dp))
        Box(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) { LiveWriteBox(controller) }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun LiveCommentRow(comment: Comment, onBlocked: () -> Unit) {
    // 길게 누르면 신고·차단 (내 댓글이나 로그인 전에는 메뉴가 없다)
    val menu = LocalModeration.current.menu(ReportTarget.OfComment(comment.id), comment.author, onBlocked)
    var open by remember { mutableStateOf(false) }
    Box {
        Text(
            buildAnnotatedString {
                withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(comment.author.nickname) }
                append("  ")
                append(comment.body)
            },
            Modifier.fillMaxWidth()
                .then(
                    if (menu.isEmpty()) Modifier
                    else Modifier.combinedClickable(onLongClickLabel = "댓글 신고·차단", onLongClick = { open = true }) {},
                )
                .padding(vertical = 4.dp),
            style = MaterialTheme.typography.bodyMedium,
        )
        AppMenu(open, menu) { open = false }
    }
}

@Composable
private fun DonationRow(donation: Donation) {
    Column(Modifier.fillMaxWidth().background(DuseColors.surface, RoundedCornerShape(8.dp)).padding(10.dp)) {
        Text(
            buildAnnotatedString {
                withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(donation.donor.nickname) }
                append("  ")
                withStyle(SpanStyle(fontWeight = FontWeight.Bold, color = DuseColors.donation)) { append("${won(donation.amount)} 후원") }
            },
            style = MaterialTheme.typography.bodyMedium,
        )
        donation.message?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
    }
}

@Composable
private fun DonationAlert(donation: Donation) {
    Column(
        Modifier.fillMaxWidth().background(DuseColors.donation).padding(horizontal = 16.dp, vertical = 10.dp)
            .semantics { liveRegion = LiveRegionMode.Polite },
    ) {
        Text(emphasized("*${donation.donor.nickname.replace("*", "")}*님이 *${won(donation.amount)}* 후원했습니다"), color = DuseColors.onAccent)
        donation.message?.let { Text(it, color = DuseColors.onAccent, style = MaterialTheme.typography.bodySmall) }
    }
}

@Composable
private fun LiveWriteBox(controller: LiveCommentsController) {
    val act = rememberAct()
    val focus = LocalFocusManager.current
    val post = {
        act {
            controller.post()
            // 등록되면 키보드를 내려 단 댓글이 보이게 한다
            if (controller.postError == null) focus.clearFocus()
        }
    }
    when (controller.writePermission) {
        WritePermission.SIGNED_OUT -> MutedText("로그인하고 댓글을 남겨 보세요. (로그인 탭)")
        WritePermission.NEEDS_VERIFICATION -> MutedText("이메일 인증을 마치면 댓글을 쓸 수 있어요. (내 정보 탭)")
        WritePermission.ALLOWED -> Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AppTextField(
                    controller.draft, { controller.draft = it }, "댓글을 남겨 보세요", Modifier.weight(1f),
                    ime = ImeAction.Send, onIme = post,
                )
                Button(post, enabled = controller.canPost) { Text("등록") }
            }
            ErrorText(VideoCommentsController.lengthError(controller.draft) ?: controller.postError)
        }
    }
}

/** 원스토어 가이드라인(국가별 준수 정책 > 대한민국)에 따른 안내. 웹과 같은 문구다 */
@Composable
private fun ChatNotice() {
    Text(
        "음란물·불법촬영물 유포, 성매매 유도, 사기 등 불법행위는 관련 법에 따라 처벌받을 수 있습니다. " +
            "계좌번호·연락처 등 개인정보를 요구하거나 알려 주지 마세요. " +
            "위반하는 댓글은 신고해 주세요. 운영자가 확인해 삭제하고 이용을 제한합니다.",
        Modifier.background(DuseColors.surface, RoundedCornerShape(8.dp)).padding(10.dp),
        color = DuseColors.muted, style = MaterialTheme.typography.bodySmall,
    )
}
