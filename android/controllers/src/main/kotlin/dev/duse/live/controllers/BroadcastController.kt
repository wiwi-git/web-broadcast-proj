package dev.duse.live.controllers

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import dev.duse.live.domain.Broadcast
import dev.duse.live.domain.BroadcastRepository
import dev.duse.live.domain.BroadcastRules
import dev.duse.live.domain.BroadcastStatus
import dev.duse.live.domain.BroadcastingRepository
import dev.duse.live.domain.CameraPosition
import dev.duse.live.domain.LivePublisher
import dev.duse.live.domain.PublisherError
import dev.duse.live.domain.RepositoryError
import dev.duse.live.domain.SimulcastSetting
import dev.duse.live.domain.SimulcastStatus
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.delay

/**
 * 방송하기 화면: 카메라 미리보기 → 제목·유튜브 동시 송출을 정해 시작 → 방송 중(시간, 동시 송출 상태) → 종료.
 * 순서는 GoLive가 지키고, 이 Controller는 화면 상태와 문구를 맡는다. 앱에 하나뿐이라 다른 탭을 봐도 방송이 이어진다
 */
class BroadcastController(
    private val broadcasting: BroadcastingRepository,
    private val broadcasts: BroadcastRepository,
    private val publisher: LivePublisher,
    private val session: SessionController,
) {
    sealed interface Phase {
        data object Preview : Phase
        data object Starting : Phase
        data class OnAir(val id: String) : Phase

        /** dropped면 송출이 끊겼거나 다른 화면에서 끝내 서버가 먼저 끝냈다 */
        data class Ended(val dropped: Boolean) : Phase
    }

    var phase: Phase by mutableStateOf(Phase.Preview)
        private set
    var cameraPosition by mutableStateOf(CameraPosition.FRONT)
        private set
    var isCameraReady by mutableStateOf(false)
        private set
    var cameraError by mutableStateOf<String?>(null)
        private set
    var title by mutableStateOf("")

    /** 유튜브에도 송출할지 (ADR-0007). 방송 중에는 바꾸지 않는다 */
    var simulcast by mutableStateOf(false)
    var error by mutableStateOf<String?>(null)
        private set

    /** 진행 중인 이전 방송이 있어 시작하지 못했다. 이것을 끝내면 다시 시작할 수 있다 */
    var blockingBroadcastId by mutableStateOf<String?>(null)
        private set

    /** 방송 중에 3초마다 다시 읽은 내 방송 (방송 시간, 동시 송출 상태) */
    var broadcast by mutableStateOf<Broadcast?>(null)
        private set
    var isEnding by mutableStateOf(false)
        private set

    var simulcastSetting by mutableStateOf<SimulcastSetting?>(null)
        private set
    var youtubeKeyDraft by mutableStateOf("")
    var isSavingKey by mutableStateOf(false)
        private set
    var keyError by mutableStateOf<String?>(null)
        private set

    /** 연결하는 동안 종료를 눌렀거나 앱을 밀어 껐다 */
    private var cancelsStart = false
    private val goLive = GoLive(broadcasting, broadcasts, publisher)

    init {
        publisher.onConnectionChange = { connected ->
            if (phase is Phase.OnAir) error = if (connected) null else "송출이 끊겼습니다. 네트워크 연결을 확인해 주세요."
        }
    }

    val permission: WritePermission get() = session.writePermission

    /** 송출 중 (화면이 꺼지지 않게 하고, 뒤로 가기에 한 번 더 묻는다) */
    val isTransmitting: Boolean get() = phase is Phase.Starting || phase is Phase.OnAir

    // 카메라

    suspend fun openCamera() {
        isCameraReady = false
        try {
            publisher.openCamera(cameraPosition)
            cameraError = null
            isCameraReady = true
        } catch (e: PublisherError) {
            cameraError = text(e)
        }
    }

    suspend fun switchCamera() {
        cameraPosition = if (cameraPosition == CameraPosition.FRONT) CameraPosition.BACK else CameraPosition.FRONT
        openCamera()
    }

    /** 화면을 떠날 때. 방송 중이 아니면 카메라를 닫는다. 방송 중이면 다른 탭을 봐도 송출을 이어 간다 */
    fun leave() {
        if (isTransmitting) return
        publisher.closeCamera()
        isCameraReady = false
    }

    // 시작·종료

    val titleError: String?
        get() = if (title.trim().length > BroadcastRules.TITLE_MAX_LENGTH) {
            "제목은 ${BroadcastRules.TITLE_MAX_LENGTH}자까지 쓸 수 있습니다."
        } else null

    val canStart: Boolean
        get() = phase == Phase.Preview && isCameraReady && permission == WritePermission.ALLOWED &&
            title.isNotBlank() && titleError == null

    suspend fun start() {
        if (!canStart) return
        error = null
        blockingBroadcastId = null
        cancelsStart = false
        phase = Phase.Starting
        val wantsSimulcast = simulcast && simulcastSetting?.youtubeKeyLast4 != null
        when (val result = goLive.start(title.trim(), wantsSimulcast) { cancelsStart }) {
            is GoLive.Result.OnAir -> {
                broadcast = result.broadcast
                phase = Phase.OnAir(result.broadcast.id)
            }
            is GoLive.Result.Blocked -> {
                blockingBroadcastId = result.activeBroadcastId
                fail(result.message)
            }
            is GoLive.Result.ServerFailed -> fail(session.message(result.error))
            is GoLive.Result.PublishFailed -> fail(text(result.error))
            GoLive.Result.Cancelled -> phase = Phase.Ended(dropped = false)
        }
    }

    private fun fail(message: String) {
        error = message
        phase = Phase.Preview
    }

    suspend fun endBlockingBroadcast() {
        val id = blockingBroadcastId ?: return
        try {
            goLive.endBlocking(id)
            blockingBroadcastId = null
            error = null
        } catch (e: RepositoryError) {
            error = session.message(e)
        }
    }

    /** 연결하는 중이면 연결이 끝나는 대로 그만둔다 ([start]) */
    suspend fun end() {
        if (phase == Phase.Starting) cancelsStart = true
        val id = (phase as? Phase.OnAir)?.id ?: return
        if (isEnding) return
        isEnding = true
        try {
            goLive.end(id)
            phase = Phase.Ended(dropped = false)
        } finally {
            isEnding = false
        }
    }

    /** 방송 중에 몇 초마다 내 방송을 다시 읽는다. 서버가 먼저 끝냈으면(송출 끊김, 다른 화면에서 종료) 송출을 멈춘다 */
    suspend fun watchOnAir(interval: Duration = 3.seconds) {
        while (true) {
            val id = (phase as? Phase.OnAir)?.id ?: return
            val latest = attempt { broadcasts.fetchBroadcast(id) }
            // 읽는 동안 사용자가 끝냈으면 그 결과를 덮어쓰지 않는다
            if (latest != null && phase == Phase.OnAir(id) && !isEnding) {
                broadcast = latest
                if (latest.status == BroadcastStatus.ENDED) {
                    publisher.stopPublishing()
                    phase = Phase.Ended(dropped = true)
                    return
                }
            }
            delay(interval)
        }
    }

    /** 끝난 화면에서 "새 방송 시작" */
    fun reset() {
        title = ""
        error = null
        broadcast = null
        phase = Phase.Preview
    }

    // 유튜브 동시 송출 (ADR-0007)

    suspend fun loadSimulcast() {
        if (permission != WritePermission.ALLOWED) return
        val setting = attempt { broadcasting.fetchSimulcast() } ?: return
        simulcastSetting = setting
        simulcast = setting.onByDefault && setting.youtubeKeyLast4 != null
    }

    val canSaveKey: Boolean get() = !isSavingKey && youtubeKeyDraft.isNotBlank()

    suspend fun saveYouTubeKey() {
        if (!canSaveKey) return
        changeKey {
            simulcastSetting = broadcasting.saveYouTubeKey(youtubeKeyDraft.trim())
            youtubeKeyDraft = ""
            simulcast = true
        }
    }

    suspend fun deleteYouTubeKey() = changeKey {
        broadcasting.deleteYouTubeKey()
        simulcastSetting = simulcastSetting?.copy(youtubeKeyLast4 = null, onByDefault = false)
        simulcast = false
    }

    private suspend fun changeKey(work: suspend () -> Unit) {
        isSavingKey = true
        keyError = null
        try {
            work()
        } catch (e: RepositoryError) {
            keyError = session.message(e)
        } finally {
            isSavingKey = false
        }
    }

    internal companion object {
        fun text(error: PublisherError): String = when (error) {
            is PublisherError.CameraDenied -> "카메라 권한이 없습니다. 휴대폰 설정의 Duse Live 권한에서 카메라를 허용해 주세요."
            is PublisherError.MicrophoneDenied -> "마이크 권한이 없습니다. 휴대폰 설정의 Duse Live 권한에서 마이크를 허용해 주세요."
            is PublisherError.NoCamera -> "이 기기에서 카메라를 열지 못했습니다."
            is PublisherError.NoH264 -> "이 기기는 방송에 필요한 영상 형식(H.264)을 지원하지 않습니다."
            is PublisherError.Rejected -> "미디어 서버가 송출을 거부했습니다."
            is PublisherError.ConnectionFailed -> error.status?.let { "미디어 서버 연결에 실패했습니다. ($it)" }
                ?: "미디어 서버 연결에 실패했습니다. 네트워크 연결을 확인해 주세요."
        }
    }
}

/** 방송 중 화면의 "유튜브: …" 문구 */
val SimulcastStatus.text: String
    get() = when (this) {
        SimulcastStatus.CONNECTING -> "연결 중…"
        SimulcastStatus.LIVE -> "송출 중"
        SimulcastStatus.FAILED -> "연결 실패 (방송은 계속됩니다)"
    }
