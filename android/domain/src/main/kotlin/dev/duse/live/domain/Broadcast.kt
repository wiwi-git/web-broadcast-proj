package dev.duse.live.domain

import java.time.Instant

/** 회원을 짧게 나타낸 것. 채널 링크와 작성자 표시에 쓴다 */
data class UserSummary(val id: String, val nickname: String, val channelName: String)

/** Broadcast의 상태 (GLOSSARY.md) */
enum class BroadcastStatus { PENDING, LIVE, ENDED }

/** 한 번의 라이브 방송 (GLOSSARY.md의 Broadcast) */
data class Broadcast(
    val id: String,
    val title: String,
    val status: BroadcastStatus,
    val owner: UserSummary,
    val createdAt: Instant,
    val startedAt: Instant? = null,
    val endedAt: Instant? = null,
    /** 방송 중일 때만 있다. WebRTC(WHEP) 시청 주소 (ADR-0006) */
    val webRtcUrl: String? = null,
    /** Owner에게만, 유튜브 동시 송출을 켠 방송일 때만 있다 (ADR-0007) */
    val simulcastStatus: SimulcastStatus? = null,
    /** 방송 중일 때만 있다. 최근 45초 안에 시청 화면을 연 기기 수 */
    val viewerCount: Int? = null,
) {
    val isLive: Boolean get() = status == BroadcastStatus.LIVE
}

/** 계정마다 하나인 라이브 주소(/live/@닉네임)가 지금 보여 줄 것. broadcast가 없으면 오프라인이다 */
data class ChannelLive(
    val owner: UserSummary,
    /** 준비 중이거나 방송 중인 방송 */
    val broadcast: Broadcast? = null,
    /** 마지막으로 방송을 끝낸 시각 */
    val lastEndedAt: Instant? = null,
    /** 내가 차단한 회원이면 방송을 주지 않는다 */
    val blocked: Boolean = false,
)

/** 시청 화면을 여는 곳. 목록·채널은 닉네임으로, 예전 링크는 방송 id로 연다(그 방송을 한 계정의 주소로 옮긴다) */
sealed interface LiveTarget {
    data class Channel(val nickname: String) : LiveTarget
    data class ByBroadcast(val id: String) : LiveTarget
}

/** 라이브 탭에 보이는 방송: 지금 방송 중인 것과 최근 끝난 것 */
data class LiveBoard(val live: List<Broadcast>, val recentlyEnded: List<Broadcast>)

/** 방송 주인(Owner)이 바꿀 수 있는 것의 제약 (서버 Broadcast와 같다) */
object BroadcastRules {
    const val TITLE_MAX_LENGTH = 100
}

interface BroadcastRepository {
    /** 라이브 탭의 방송 목록 (GET /api/broadcasts) */
    suspend fun fetchLiveBoard(): LiveBoard

    /** 방송 하나. 방송 id로 연 시청 화면이 그 방송의 계정을 찾을 때와 방송 중 상태를 볼 때 쓴다 */
    suspend fun fetchBroadcast(id: String): Broadcast

    /** 계정의 라이브 주소가 지금 보여 줄 것. 시청 화면이 몇 초마다 다시 읽는다 */
    suspend fun fetchChannelLive(nickname: String): ChannelLive

    /** 아래 둘은 Owner만 할 수 있다 (아니면 403). 끝난 방송을 지우는 기능은 앱에 두지 않는다 (사용자 결정 12-20) */
    suspend fun rename(id: String, title: String): Broadcast
    suspend fun end(id: String)

    /** 시청 인원 하트비트. 로그인하지 않아도 된다. viewerId는 이 앱 실행의 임의 id다 */
    suspend fun sendViewerHeartbeat(id: String, viewerId: String)
}
