package dev.duse.live.domain

/** 유튜브 동시 송출 중계가 마지막으로 알린 상태 (ADR-0007) */
enum class SimulcastStatus { CONNECTING, LIVE, FAILED }

/** 내 유튜브 스트림 키와 동시 송출 기본값. 키는 끝 네 자리만 온다. available이 false면 화면에서 숨긴다 */
data class SimulcastSetting(val available: Boolean, val youtubeKeyLast4: String?, val onByDefault: Boolean)

/** 방송 만들기의 결과 */
sealed interface BroadcastStartResult {
    /** publishUrl에 WHIP으로 송출한다. 스트림 키가 들어 있어 기록에 남기지 않는다 */
    data class Started(val broadcast: Broadcast, val publishUrl: String) : BroadcastStartResult

    /** 진행 중인 내 방송이 있으면 새로 만들지 못한다 (서버 409) */
    data class Blocked(val activeBroadcastId: String, val message: String) : BroadcastStartResult
}

/** 방송하기 쪽 서버 일 */
interface BroadcastingRepository {
    suspend fun start(title: String, simulcast: Boolean): BroadcastStartResult
    suspend fun fetchSimulcast(): SimulcastSetting
    suspend fun saveYouTubeKey(key: String): SimulcastSetting
    suspend fun deleteYouTubeKey()
}

enum class CameraPosition { FRONT, BACK }

sealed class PublisherError(message: String) : Exception(message) {
    class CameraDenied : PublisherError("camera denied")
    class MicrophoneDenied : PublisherError("microphone denied")
    class NoCamera : PublisherError("no camera")

    /** H.264 하드웨어 인코더가 없다. HLS가 VP8·VP9를 담지 못해 H.264로만 송출한다 (ADR-0002) */
    class NoH264 : PublisherError("no h264 encoder")

    /** 미디어 서버가 송출을 거절했다 (401·403) */
    class Rejected : PublisherError("rejected")

    /** 미디어 서버에 붙지 못했다. status는 HTTP 상태 코드(있으면) */
    class ConnectionFailed(val status: Int?) : PublisherError("connection failed $status")
}

/** 카메라·마이크를 열고 WHIP으로 송출한다. 구현(WebRTC)은 app의 media에 있다. 메인 스레드에서 쓴다 */
interface LivePublisher {
    /** 송출이 끊기거나(false) 이어졌다(true). 끊긴 뒤 새로 붙지는 않지만, 짧은 끊김은 같은 연결이 스스로 이어진다 */
    var onConnectionChange: ((connected: Boolean) -> Unit)?

    /** 미리보기를 연다. 이미 열려 있으면 그 방향으로 바꾼다. 권한은 화면이 먼저 받아 둔다 */
    suspend fun openCamera(position: CameraPosition)
    fun closeCamera()

    /** 열린 카메라·마이크를 보낸다 */
    suspend fun publish(url: String)
    fun stopPublishing()
}
