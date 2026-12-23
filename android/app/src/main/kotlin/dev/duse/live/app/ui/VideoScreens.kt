package dev.duse.live.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.duse.live.app.R
import dev.duse.live.app.Route
import dev.duse.live.controllers.TimeText
import dev.duse.live.controllers.VideoCommentsController
import dev.duse.live.controllers.VideoDetailController
import dev.duse.live.controllers.VideoListController
import dev.duse.live.controllers.WritePermission
import dev.duse.live.domain.Comment
import dev.duse.live.domain.ReportTarget
import dev.duse.live.domain.Video
import dev.duse.live.domain.VideoStatus

/** 동영상 탭. 보일 때마다 다시 읽어, 다른 화면에서 차단하거나 올린 것이 바로 반영된다. 읽는 동안 보던 목록은 그대로다 */
@Composable
fun VideoListScreen() {
    val container = LocalContainer.current
    val act = rememberAct()
    val controller = retained { VideoListController(container.videos) }
    WhileVisible(controller) { controller.load() }
    Screen(
        "동영상", onBack = null,
        actions = {
            if (container.session.member != null) {
                AppIconButton(R.drawable.ic_upload, "동영상 업로드") { container.router.push(Route.Upload) }
            }
        },
    ) {
        LoadableView(controller.phase, "동영상을 불러오지 못했습니다", controller::load) { page ->
            Refreshable(controller::load) {
                CardGrid {
                    if (page.items.isEmpty() && page.page == 0) fullRow { MutedText("아직 공개된 동영상이 없습니다.") }
                    videoPage(page, { container.router.push(Route.VideoDetail(it.id)) }) { act { controller.load(it) } }
                }
            }
        }
    }
}

/** 동영상 상세: 플레이어, 화질, 제목과 설명, 올린 사람의 수정·삭제, 공유·신고·차단, 댓글 */
@Composable
fun VideoDetailScreen(id: String, close: () -> Unit) {
    val container = LocalContainer.current
    val window = LocalWindow.current
    val context = LocalContext.current
    val controller = retained { VideoDetailController(id, container.videos, container.session) }
    val comments = retained { VideoCommentsController(id, container.comments, container.session) }
    WhileVisible(controller) {
        controller.load()
        controller.waitWhileProcessing()
    }
    WhileVisible(comments) {
        if (comments.comments == null) comments.load()
        comments.watchHiddenComments()
    }
    LaunchedEffect(controller.isDeleted) { if (controller.isDeleted) close() }

    val video = controller.video
    val player = rememberVideoPlayer(video?.playbackUrl, controller.selectedQuality, retained { PlaybackPosition() })
    if (window.isInPip || window.fullscreen != null) {
        BackHandler(enabled = window.fullscreen != null) { window.showFullscreen(null) }
        VideoPlayer(player, Modifier.fillMaxSize().background(Color.Black))
        return
    }

    val moderation = LocalModeration.current
    Screen(
        "동영상", close,
        actions = {
            if (video != null) {
                OverflowMenu(
                    "더보기: 공유·신고·차단",
                    listOf(MenuItem("공유") { context.shareLink(container.links.video(video.id)) }) +
                        // 차단하면 그 회원의 동영상이 보이지 않으므로 상세를 닫는다
                        moderation.menu(ReportTarget.OfVideo(video.id), video.owner, close),
                )
            }
        },
    ) {
        LoadableView(controller.phase, retry = controller::load) { loaded ->
            BoxWithConstraints(Modifier.fillMaxSize()) {
                // 펼친 폴드처럼 넓어도 플레이어가 화면을 다 차지하지 않게 한다
                val stage = Modifier.fillMaxWidth().height(minOf(maxWidth * 9 / 16, maxHeight * 0.65f)).background(Color.Black)
                Column(Modifier.fillMaxSize()) {
                    if (loaded.status == VideoStatus.PUBLISHED) VideoPlayer(player, stage) else ProcessingStage(loaded.status, stage)
                    LazyColumn(
                        Modifier.weight(1f).fillMaxWidth().hidesKeyboardOnScroll(),
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        item(key = "header") { VideoHeader(controller, loaded) }
                        loaded.description?.let { item(key = "description") { SelectionContainer { Text(it) } } }
                        item(key = "divider") { HorizontalDivider() }
                        item(key = "write") { CommentsHeader(comments) }
                        items(comments.comments.orEmpty(), key = { it.id }) { CommentRow(it, comments) }
                        item(key = "more") { CommentsFooter(comments) }
                    }
                }
            }
        }
    }
    if (controller.isEditing) VideoEditDialog(controller)
}

@Composable
private fun ProcessingStage(status: VideoStatus, modifier: Modifier) {
    Column(
        modifier, horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically),
    ) {
        if (status == VideoStatus.PROCESSING) {
            CircularProgressIndicator()
            Text("동영상을 처리하고 있습니다.")
            MutedText("처리가 끝나면 자동으로 재생할 수 있게 됩니다.")
        } else {
            Text("동영상 처리에 실패했습니다.", color = DuseColors.danger)
        }
    }
}

@Composable
private fun VideoHeader(controller: VideoDetailController, video: Video) {
    val router = LocalContainer.current.router
    val act = rememberAct()
    var confirmsDelete by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(video.title, Modifier.weight(1f), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            if (controller.qualities.isNotEmpty()) QualityMenu(controller)
            if (controller.isOwner) {
                OverflowMenu(
                    "동영상 관리",
                    listOf(MenuItem("수정") { controller.startEditing() }, MenuItem("삭제", danger = true) { confirmsDelete = true }),
                    enabled = !controller.isDeleting,
                )
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            ChannelLink(video.owner.channelName) { router.push(Route.ChannelHome(video.owner.nickname)) }
            MutedText(
                listOfNotNull("", TimeText.relative(video.createdAt), video.durationSeconds?.let(TimeText::duration)).joinToString(" · "),
            )
        }
        ErrorText(controller.deleteError)
    }
    if (confirmsDelete) {
        ConfirmDialog(
            "동영상을 삭제할까요? 댓글도 함께 삭제되며 되돌릴 수 없습니다.", "삭제", onDismiss = { confirmsDelete = false },
        ) { act { controller.delete() } }
    }
}

@Composable
private fun QualityMenu(controller: VideoDetailController) {
    var open by remember { mutableStateOf(false) }
    val mark = { selected: Boolean -> if (selected) "✓ " else "" }
    Box {
        SmallButton("화질 ${controller.selectedQuality?.label ?: "자동"}") { open = true }
        AppMenu(
            open,
            listOf(MenuItem(mark(controller.selectedQuality == null) + "자동") { controller.selectedQuality = null }) +
                controller.qualities.map { quality ->
                    MenuItem(mark(controller.selectedQuality == quality) + quality.label) { controller.selectedQuality = quality }
                },
        ) { open = false }
    }
}

/** 올린 사람이 제목과 설명을 고친다 */
@Composable
private fun VideoEditDialog(controller: VideoDetailController) {
    val act = rememberAct()
    AlertDialog(
        onDismissRequest = { controller.isEditing = false },
        title = { Text("동영상 수정") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                AppTextField(controller.draftTitle, { controller.draftTitle = it }, "제목")
                ErrorText(controller.titleError)
                AppTextField(controller.draftDescription, { controller.draftDescription = it }, "설명", lines = 4..8)
                ErrorText(controller.descriptionError ?: controller.editError)
            }
        },
        confirmButton = {
            TextButton({ act { controller.save() } }, enabled = controller.canSave) {
                Text(if (controller.isSaving) "저장 중…" else "저장")
            }
        },
        dismissButton = { TextButton({ controller.isEditing = false }) { Text("취소") } },
    )
}

// 댓글

@Composable
private fun CommentsHeader(controller: VideoCommentsController) {
    val act = rememberAct()
    val focus = LocalFocusManager.current
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            if (controller.comments == null) "댓글" else "댓글 ${controller.totalCount}개",
            style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold,
        )
        when (controller.writePermission) {
            WritePermission.SIGNED_OUT -> MutedText("로그인하고 댓글을 남겨 보세요. (로그인 탭)")
            WritePermission.NEEDS_VERIFICATION -> MutedText("이메일 인증을 마치면 댓글을 쓸 수 있어요. (내 정보 탭)")
            WritePermission.ALLOWED -> {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AppTextField(
                        controller.draft, { controller.draft = it }, "댓글을 남겨 보세요", Modifier.weight(1f), lines = 1..5,
                    )
                    Button(
                        {
                            act {
                                controller.post()
                                if (controller.postError == null) focus.clearFocus()
                            }
                        },
                        enabled = controller.canPost,
                    ) { Text(if (controller.isPosting) "등록 중…" else "등록") }
                }
                ErrorText(VideoCommentsController.lengthError(controller.draft) ?: controller.postError)
            }
        }
    }
}

@Composable
private fun CommentRow(comment: Comment, controller: VideoCommentsController) {
    val router = LocalContainer.current.router
    val act = rememberAct()
    val focus = LocalFocusManager.current
    var confirmsDelete by remember { mutableStateOf(false) }
    val busy = controller.busyId == comment.id
    val editing = controller.editingId == comment.id
    Column(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                comment.author.nickname,
                Modifier.clickable { router.push(Route.ChannelHome(comment.author.nickname)) }.padding(vertical = 8.dp),
                fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyMedium,
            )
            MutedText(TimeText.relative(comment.createdAt) + if (comment.updatedAt == null) "" else " (수정됨)", Modifier.weight(1f))
            if (controller.isMine(comment)) {
                if (!editing) {
                    OverflowMenu(
                        "내 댓글 관리",
                        listOf(MenuItem("수정") { controller.startEditing(comment) }, MenuItem("삭제", danger = true) { confirmsDelete = true }),
                        enabled = !busy,
                    )
                }
            } else {
                OverflowMenu(
                    "댓글 신고·차단",
                    LocalModeration.current.menu(ReportTarget.OfComment(comment.id), comment.author) {
                        controller.hideComments(comment.author.id)
                    },
                )
            }
        }
        if (editing) {
            AppTextField(controller.editDraft, { controller.editDraft = it }, "댓글", lines = 1..5)
            ErrorText(VideoCommentsController.lengthError(controller.editDraft))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
                TextButton({ controller.cancelEditing() }) { Text("취소") }
                TextButton(
                    {
                        act {
                            controller.saveEdit()
                            focus.clearFocus()
                        }
                    },
                    enabled = controller.canSaveEdit,
                ) { Text(if (busy) "저장 중…" else "저장") }
            }
        } else {
            SelectionContainer { Text(comment.body) }
        }
        controller.rowError?.takeIf { it.commentId == comment.id }?.let { ErrorText(it.message) }
    }
    if (confirmsDelete) {
        ConfirmDialog("댓글을 삭제할까요?", "삭제", onDismiss = { confirmsDelete = false }) { act { controller.delete(comment) } }
    }
}

@Composable
private fun CommentsFooter(controller: VideoCommentsController) {
    val act = rememberAct()
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        val error = controller.loadError
        when {
            error != null -> {
                ErrorText(error)
                TextButton({ act { controller.load() } }) { Text("다시 시도") }
            }
            controller.comments == null -> CircularProgressIndicator()
            controller.comments!!.isEmpty() -> MutedText("첫 댓글을 남겨 보세요.")
            controller.hasMore -> TextButton({ act { controller.loadMore() } }, enabled = !controller.isLoadingMore) {
                Text(if (controller.isLoadingMore) "불러오는 중…" else "댓글 더 보기")
            }
        }
    }
}
