package dev.duse.live.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import dev.duse.live.app.Route
import dev.duse.live.controllers.BlockController
import dev.duse.live.controllers.ChannelController
import dev.duse.live.controllers.TimeText
import dev.duse.live.domain.Channel
import dev.duse.live.domain.ChannelRules

/** 한 회원의 채널: 이름, @닉네임, 팔로워, 가입일, 지금 방송, 동영상 */
@Composable
fun ChannelScreen(nickname: String, close: () -> Unit) {
    val container = LocalContainer.current
    val context = LocalContext.current
    val act = rememberAct()
    val controller = retained { ChannelController(nickname, container.channels, container.moderation, container.session) }
    var confirmsBlock by remember { mutableStateOf(false) }
    // 이 채널에서 들어간 화면에서 차단하고 돌아와도 맞게 다시 읽는다
    WhileVisible(controller) { controller.load() }
    val channel = controller.channel
    Screen(
        channel?.owner?.channelName ?: "채널", close,
        actions = {
            if (channel != null) {
                val canBlock = controller.isSignedIn && !controller.isOwner && !channel.blocked
                OverflowMenu(
                    "채널 메뉴",
                    listOfNotNull(
                        MenuItem("공유") { context.shareLink(container.links.channel(nickname)) },
                        if (canBlock) MenuItem("${nickname}님 차단", danger = true) { confirmsBlock = true } else null,
                    ),
                )
            }
        },
    ) {
        LoadableView(controller.phase, retry = controller::load) { loaded ->
            Refreshable(controller::load) {
                CardGrid {
                    fullRow { ChannelHeader(controller, loaded) }
                    if (loaded.blocked) {
                        fullRow { MutedText("차단한 회원입니다. 이 회원의 방송과 동영상은 보이지 않습니다.") }
                    } else {
                        val live = loaded.live
                        if (live != null) {
                            item(key = live.id) { BroadcastCard(live) { container.router.push(Route.Live(live.owner.nickname)) } }
                        } else {
                            fullRow { MutedText("지금은 방송 중이 아닙니다.") }
                        }
                        fullRow { SectionTitle("동영상") }
                        if (loaded.videos.items.isEmpty() && loaded.videos.page == 0) {
                            fullRow { MutedText("아직 공개된 동영상이 없습니다.") }
                        }
                        videoPage(loaded.videos, { container.router.push(Route.VideoDetail(it.id)) }) { act { controller.load(it) } }
                    }
                }
            }
        }
    }
    if (confirmsBlock && channel != null) {
        ConfirmDialog(
            title = "${nickname}님 차단", text = BlockController.confirmation(channel.owner), confirm = "차단",
            onDismiss = { confirmsBlock = false },
        ) { act { controller.block() } }
    }
    if (controller.isRenaming) RenameChannelDialog(controller)
}

@Composable
private fun ChannelHeader(controller: ChannelController, channel: Channel) {
    val push = LocalContainer.current.push
    val act = rememberAct()
    val enabled = !controller.isBusy
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(channel.owner.channelName, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        MutedText("@${channel.owner.nickname} · 팔로워 ${channel.followerCount}명 · ${TimeText.date(channel.createdAt)} 가입")
        Row {
            when {
                controller.isOwner -> SmallButton("이름 바꾸기", enabled) { controller.startRenaming() }
                channel.blocked -> SmallButton("차단 해제", enabled) { act { controller.unblock() } }
                !controller.isSignedIn -> MutedText(
                    if (push.isAvailable) "로그인하면 팔로우하고 방송 시작 알림을 받을 수 있어요." else "로그인하면 이 채널을 팔로우할 수 있어요.",
                )
                channel.following -> SmallButton("팔로잉", enabled) { act { controller.toggleFollow() } }
                else -> Button({
                    act {
                        controller.toggleFollow()
                        // 처음 팔로우하면 방송 시작 알림을 받을지 묻는다
                        if (controller.channel?.following == true) push.followed()
                    }
                }, enabled = enabled) { Text("팔로우") }
            }
        }
        if (!controller.isRenaming) ErrorText(controller.actionError)
    }
}

@Composable
private fun RenameChannelDialog(controller: ChannelController) {
    val act = rememberAct()
    AlertDialog(
        onDismissRequest = { controller.isRenaming = false },
        title = { Text("채널 이름 바꾸기") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                AppTextField(controller.draftName, { controller.draftName = it }, "채널 이름", ime = ImeAction.Done)
                FieldHint(controller.nameError ?: controller.actionError, "${ChannelRules.NAME_MAX_LENGTH}자까지 쓸 수 있습니다.")
            }
        },
        confirmButton = {
            TextButton({ act { controller.rename() } }, enabled = controller.nameError == null && !controller.isBusy) { Text("저장") }
        },
        dismissButton = { TextButton({ controller.isRenaming = false }) { Text("취소") } },
    )
}
