package dev.duse.live.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import dev.duse.live.controllers.BlockController
import dev.duse.live.controllers.ReportController
import dev.duse.live.domain.ReportReason
import dev.duse.live.domain.ReportRules
import dev.duse.live.domain.ReportTarget
import dev.duse.live.domain.UserSummary

/** 신고·차단. 메뉴는 여기에 부탁하고, 신고 창과 차단 확인은 화면마다 붙는 ModerationHost가 띄운다 */
class Moderation(
    private val blocker: BlockController,
    private val report: (ReportTarget) -> Unit,
    private val block: (UserSummary, () -> Unit) -> Unit,
) {
    /** 남의 콘텐츠에 붙는 메뉴 항목. 로그인하지 않았거나 내 것이면 없다. 차단하면 onBlocked로 화면에서 뺀다 */
    fun menu(target: ReportTarget, owner: UserSummary, onBlocked: () -> Unit): List<MenuItem> =
        if (!blocker.canModerate(owner)) emptyList() else listOf(
            MenuItem("신고") { report(target) },
            MenuItem("${owner.nickname}님 차단", danger = true) { block(owner, onBlocked) },
        )
}

val LocalModeration = staticCompositionLocalOf<Moderation> { error("ModerationHost가 없다") }

@Composable
fun ModerationHost(content: @Composable () -> Unit) {
    val container = LocalContainer.current
    val act = rememberAct()
    var reporting by remember { mutableStateOf<ReportTarget?>(null) }
    var blocking by remember { mutableStateOf<Pair<UserSummary, () -> Unit>?>(null) }
    var blockError by remember { mutableStateOf<String?>(null) }
    val blocker = remember { BlockController(container.moderation, container.session) }
    val moderation = remember { Moderation(blocker, { reporting = it }, { user, then -> blocking = user to then }) }

    CompositionLocalProvider(LocalModeration provides moderation, content = content)

    reporting?.let { target ->
        ReportDialog(remember(target) { ReportController(target, container.moderation, container.session) }) { reporting = null }
    }
    blocking?.let { (user, then) ->
        ConfirmDialog(
            title = "${user.nickname}님 차단", text = BlockController.confirmation(user), confirm = "차단",
            onDismiss = { blocking = null },
        ) { act { if (blocker.block(user)) then() else blockError = blocker.error } }
    }
    blockError?.let { message ->
        AlertDialog(
            onDismissRequest = { blockError = null },
            title = { Text("차단하지 못했습니다") }, text = { Text(message) },
            confirmButton = { TextButton({ blockError = null }) { Text("확인") } },
        )
    }
}

/** 신고 사유 고르기와 자세한 내용 */
@Composable
private fun ReportDialog(controller: ReportController, onClose: () -> Unit) {
    val act = rememberAct()
    val done = controller.doneMessage
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("신고하기") },
        text = {
            if (done != null) {
                Text(done)
            } else {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    MutedText("신고 사유를 골라 주세요")
                    ReportReason.entries.forEach { reason ->
                        Row(
                            Modifier.fillMaxWidth()
                                .selectable(controller.reason == reason, role = Role.RadioButton) { controller.reason = reason }
                                .padding(vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            RadioButton(controller.reason == reason, onClick = null)
                            Text(reason.label)
                        }
                    }
                    AppTextField(controller.detail, { controller.detail = it }, "자세한 내용 (선택)", lines = 2..5)
                    FieldHint(
                        controller.detailError ?: controller.error, "${controller.detail.length} / ${ReportRules.DETAIL_MAX_LENGTH}",
                    )
                }
            }
        },
        confirmButton = {
            if (done == null) {
                TextButton({ act { controller.send() } }, enabled = controller.canSend) {
                    Text(if (controller.isSending) "보내는 중…" else "신고")
                }
            } else {
                TextButton(onClose) { Text("닫기") }
            }
        },
        dismissButton = { if (done == null) TextButton(onClose) { Text("취소") } },
    )
}
