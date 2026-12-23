package dev.duse.live.app.ui

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.RequestMultiplePermissions
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LifecycleStartEffect
import dev.duse.live.app.Notices
import dev.duse.live.app.R
import dev.duse.live.app.Tab
import dev.duse.live.app.media.VideoSurface
import dev.duse.live.controllers.BroadcastController
import dev.duse.live.controllers.BroadcastController.Phase
import dev.duse.live.controllers.SessionController
import dev.duse.live.controllers.TimeText
import dev.duse.live.controllers.WritePermission
import dev.duse.live.controllers.text
import dev.duse.live.domain.SimulcastStatus
import kotlinx.coroutines.launch

/** 세 번째 탭. 로그인 → 이메일 인증 → 접근권한 안내를 거쳐 방송하기 화면이 열린다 */
@Composable
fun BroadcastScreen() {
    val container = LocalContainer.current
    var noticed by remember { mutableStateOf(container.notices.isAccepted(Notices.PERMISSION)) }
    when {
        container.session.state == SessionController.State.Checking -> Screen("방송하기", null) { LoadingView() }
        // 방송 중에 세션이 끝나도 방송을 끝낼 수 있게 화면을 남긴다
        container.broadcast.isTransmitting -> Broadcaster()
        container.broadcast.permission == WritePermission.SIGNED_OUT -> LoginScreen()
        container.broadcast.permission == WritePermission.NEEDS_VERIFICATION -> Screen("방송하기", null) {
            MessageView("이메일 인증이 필요합니다", "방송하려면 이메일 인증을 마쳐 주세요. 인증 메일은 내 정보 탭에서 다시 보낼 수 있습니다.")
        }
        !noticed -> PermissionNotice(cancel = { container.router.select(Tab.LIVE) }) {
            container.notices.accept(Notices.PERMISSION)
            noticed = true
        }
        else -> Broadcaster()
    }
}

/**
 * 접근권한을 미리 알리는 화면. 정보통신망법(접근권한 동의)과 원스토어 가이드라인에 따라, 운영체제의 권한 창을 띄우기 전에
 * 필수/선택을 나눠 어떤 권한을 왜 쓰는지 알린다. 카메라와 마이크 둘뿐이고, 둘 다 방송하기에만 쓰는 선택 권한이다
 */
@Composable
private fun PermissionNotice(cancel: () -> Unit, next: () -> Unit) {
    Screen("방송하기", null) {
        FormColumn(
            bottom = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    WideButton("다음", onClick = next)
                    LinkText("취소", cancel)
                }
            },
        ) {
            Text("방송하려면 접근권한이 필요합니다", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Text("다음을 누르면 기기에서 권한을 허용할지 묻습니다.")
            Text("카메라 (선택)", fontWeight = FontWeight.Bold)
            MutedText("방송할 화면을 찍어 송출합니다.")
            Text("마이크 (선택)", fontWeight = FontWeight.Bold)
            MutedText("방송 소리를 송출합니다.")
            Text(
                emphasized(
                    "두 권한 모두 *방송하기에만* 씁니다. 허용하지 않아도 방송·동영상 보기, 댓글 등 다른 기능은 그대로 쓸 수 있습니다.",
                ),
            )
            MutedText("허용한 뒤에도 기기의 설정 > 애플리케이션 > Duse Live > 권한에서 언제든 바꿀 수 있습니다.")
        }
    }
}

private val permissions = arrayOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO)

private fun Context.canCapture() =
    permissions.all { ContextCompat.checkSelfPermission(this, it) == PackageManager.PERMISSION_GRANTED }

/** 카메라 미리보기와 방송 시작·종료. 가로로 넓으면 미리보기 옆에 조작을 둔다 */
@Composable
private fun Broadcaster() {
    val container = LocalContainer.current
    val window = LocalWindow.current
    val context = LocalContext.current
    val controller = container.broadcast
    val act = rememberAct()
    val scope = rememberCoroutineScope()
    var asked by rememberSaveable { mutableStateOf(false) }
    var confirmsEnd by remember { mutableStateOf(false) }

    // 거절했어도 openCamera가 이유를 문구로 알린다
    val ask = rememberLauncherForActivityResult(RequestMultiplePermissions()) { scope.launch { controller.openCamera() } }
    LifecycleStartEffect(controller) {
        val opening = if (!context.canCapture() && !asked) {
            asked = true
            ask.launch(permissions)
            null
        } else {
            scope.launch { controller.openCamera() }
        }
        onStopOrDispose {
            opening?.cancel()
            controller.leave()
        }
    }
    LaunchedEffect(controller.permission) { controller.loadSimulcast() }
    DisposableEffect(window) {
        window.allowRotation(true)
        onDispose { window.allowRotation(false) }
    }
    DisposableEffect(controller.isTransmitting) {
        window.keepScreenOn(controller, controller.isTransmitting)
        onDispose { window.keepScreenOn(controller, false) }
    }
    // 방송 중 뒤로 가기는 한 번 더 묻는다 (테스터 의견 12-10)
    BackHandler(enabled = controller.isTransmitting) { confirmsEnd = true }

    Screen("방송하기", null) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            if (maxWidth > maxHeight) {
                Row {
                    Stage(controller, Modifier.weight(1.2f).fillMaxHeight())
                    Controls(controller, Modifier.weight(1f).fillMaxHeight()) { confirmsEnd = true }
                }
            } else {
                val stageHeight = maxHeight * 0.5f
                Column {
                    Stage(controller, Modifier.fillMaxWidth().height(stageHeight))
                    Controls(controller, Modifier.fillMaxWidth().weight(1f)) { confirmsEnd = true }
                }
            }
        }
    }
    if (confirmsEnd && controller.isTransmitting) {
        ConfirmDialog(
            "방송을 종료할까요?", "방송 종료", dismiss = "계속 방송", onDismiss = { confirmsEnd = false },
        ) { act { controller.end() } }
    }
}

@Composable
private fun Stage(controller: BroadcastController, modifier: Modifier) {
    val container = LocalContainer.current
    val context = LocalContext.current
    val act = rememberAct()
    Box(modifier.background(Color.Black), contentAlignment = Alignment.Center) {
        if (controller.phase !is Phase.Ended) {
            VideoSurface(
                container.publisher.video, container.rtc.egl, Modifier.fillMaxSize(), mirror = container.publisher.mirrorsPreview,
            )
        }
        controller.cameraError?.let {
            Column(
                Modifier.background(Color.Black).padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(it, color = Color.White, textAlign = TextAlign.Center)
                if (!context.canCapture()) {
                    SmallButton("설정 열기") {
                        context.startActivity(
                            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)),
                        )
                    }
                }
            }
        }
        val phase = controller.phase
        if (phase is Phase.Starting || phase is Phase.OnAir) {
            val started = controller.broadcast?.takeIf { it.isLive }?.startedAt
            if (phase is Phase.OnAir && started != null) {
                Tag("LIVE ${TimeText.elapsed(started, rememberNow())}", modifier = Modifier.align(Alignment.TopStart).padding(12.dp))
            } else {
                Tag("연결 중…", Color(0x99000000), Modifier.align(Alignment.TopStart).padding(12.dp))
            }
        }
        if (controller.isCameraReady && phase !is Phase.Starting && phase !is Phase.Ended) {
            AppIconButton(
                R.drawable.ic_switch_camera, "카메라 전환",
                Modifier.align(Alignment.TopEnd).padding(8.dp).background(Color(0x80000000), RoundedCornerShape(50)),
            ) { act { controller.switchCamera() } }
        }
    }
}

@Composable
private fun Controls(controller: BroadcastController, modifier: Modifier, askEnd: () -> Unit) {
    when (val phase = controller.phase) {
        Phase.Preview, Phase.Starting -> StartForm(controller, modifier)
        is Phase.OnAir -> Column(modifier) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                controller.broadcast?.let { broadcast ->
                    Text(broadcast.title, fontWeight = FontWeight.Bold)
                    broadcast.viewerCount?.let { MutedText(viewerCountText(it)) }
                    broadcast.simulcastStatus?.let {
                        if (it == SimulcastStatus.FAILED) ErrorText("유튜브: ${it.text}") else MutedText("유튜브: ${it.text}")
                    }
                }
                ErrorText(controller.error)
                WideButton(if (controller.isEnding) "종료하는 중…" else "방송 종료", !controller.isEnding, danger = true, onClick = askEnd)
            }
            LiveComments(phase.id, Modifier.fillMaxWidth().weight(1f))
        }
        is Phase.Ended -> Column(modifier) {
            MessageView(
                if (phase.dropped) "송출이 끊겼거나 다른 화면에서 종료해 방송이 끝났습니다." else "방송을 종료했습니다.",
                action = "새 방송 시작", onAction = controller::reset,
            )
        }
    }
}

@Composable
private fun StartForm(controller: BroadcastController, modifier: Modifier) {
    val act = rememberAct()
    var confirmsEndBlocking by remember { mutableStateOf(false) }
    val starting = controller.phase == Phase.Starting
    Column(modifier) {
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            AppTextField(
                controller.title, { controller.title = it }, "방송 제목", enabled = !starting, isError = controller.titleError != null,
                ime = ImeAction.Done,
            )
            ErrorText(controller.titleError)
            if (controller.simulcastSetting?.available == true) SimulcastSection(controller)
        }
        // 동시 송출 칸이 길어도 시작 버튼과 오류는 늘 보이게 스크롤 밖에 둔다
        Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            ErrorText(controller.error)
            if (controller.blockingBroadcastId != null) {
                SmallButton("이전 방송 종료", danger = true) { confirmsEndBlocking = true }
            }
            WideButton(if (starting) "연결 중…" else "방송 시작", controller.canStart) { act { controller.start() } }
        }
    }
    if (confirmsEndBlocking) {
        ConfirmDialog("진행 중인 이전 방송을 종료할까요?", "종료", onDismiss = { confirmsEndBlocking = false }) {
            act { controller.endBlockingBroadcast() }
        }
    }
}

/** 유튜브 동시 송출 (ADR-0007). 키가 없으면 등록 칸, 있으면 끝 네 자리와 켜기 스위치 */
@Composable
private fun SimulcastSection(controller: BroadcastController) {
    val act = rememberAct()
    var editing by remember { mutableStateOf(false) }
    var confirmsDelete by remember { mutableStateOf(false) }
    val last4 = controller.simulcastSetting?.youtubeKeyLast4
    Column(
        Modifier.fillMaxWidth().background(DuseColors.surface, RoundedCornerShape(10.dp)).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (last4 != null && !editing) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("유튜브에도 송출")
                    MutedText("키 ····$last4")
                }
                Switch(controller.simulcast, { controller.simulcast = it })
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SmallButton("키 바꾸기", !controller.isSavingKey) { editing = true }
                SmallButton("키 지우기", !controller.isSavingKey, danger = true) { confirmsDelete = true }
            }
        } else {
            Text("유튜브에도 송출", fontWeight = FontWeight.Bold)
            AppTextField(
                controller.youtubeKeyDraft, { controller.youtubeKeyDraft = it }, "유튜브 스트림 키",
                keyboard = KeyboardType.Password, ime = ImeAction.Done,
            )
            MutedText("유튜브 스튜디오 → 만들기 → 라이브 스트리밍 시작 → 스트림 설정의 \"스트림 키\"를 복사해 붙여넣으세요.")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SmallButton(if (controller.isSavingKey) "등록 중…" else "키 등록", controller.canSaveKey) {
                    act {
                        controller.saveYouTubeKey()
                        if (controller.keyError == null) editing = false
                    }
                }
                if (editing) SmallButton("취소") { editing = false }
            }
        }
        ErrorText(controller.keyError)
    }
    if (confirmsDelete) {
        ConfirmDialog("유튜브 키를 지울까요?", "지우기", onDismiss = { confirmsDelete = false }) { act { controller.deleteYouTubeKey() } }
    }
}
