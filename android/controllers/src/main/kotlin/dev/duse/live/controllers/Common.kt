package dev.duse.live.controllers

import dev.duse.live.domain.RepositoryError
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** 한 번 읽어 보여 주는 화면의 상태 */
sealed interface Loadable<out T> {
    /** 처음 불러오는 중 (아직 보여 줄 것이 없다) */
    data object Loading : Loadable<Nothing>
    data class Loaded<T>(val value: T) : Loadable<T>

    /** 불러오지 못했다. message는 사용자에게 보일 문구 */
    data class Failed(val message: String) : Loadable<Nothing>
}

val <T> Loadable<T>.valueOrNull: T? get() = (this as? Loadable.Loaded)?.value

/** 실패해도 괜찮은 요청. 코루틴 취소는 그대로 던진다 */
internal suspend fun <T> attempt(work: suspend () -> T): T? = try {
    work()
} catch (_: RepositoryError) {
    null
}

/** RepositoryError를 사용자 문구로 바꾼다. 문구는 iOS 앱과 같다 */
object ErrorMessage {
    fun of(error: RepositoryError): String = when (error) {
        is RepositoryError.Unreachable -> "서버에 연결하지 못했습니다. 인터넷 연결을 확인해 주세요."
        is RepositoryError.Unauthorized -> "로그인이 필요합니다."
        is RepositoryError.InvalidResponse -> "서버 응답을 읽지 못했습니다. 앱을 업데이트해 주세요."
        is RepositoryError.UnreadableFile -> "영상을 불러오지 못했습니다. 다시 골라 주세요."
        is RepositoryError.Server -> error.detail ?: when (error.status) {
            429 -> "요청이 너무 많습니다. 잠시 뒤 다시 시도해 주세요."
            in 502..504 -> "지금 서버에 사람이 많거나 점검 중입니다. 잠시 뒤 다시 시도해 주세요."
            in 500..599 -> "서버에 문제가 생겼습니다. 잠시 뒤 다시 시도해 주세요."
            else -> "요청을 처리하지 못했습니다. (${error.status})"
        }
    }
}

/** 화면에 보이는 시간 글자 */
object TimeText {
    private val dateTime = DateTimeFormatter.ofPattern("yyyy. M. d. a h:mm", Locale.KOREA)
    private val date = DateTimeFormatter.ofPattern("yyyy. M. d.", Locale.KOREA)

    /** 156.27초 → "2:36", 1시간이 넘으면 "1:02:03" */
    fun duration(seconds: Double): String {
        val total = seconds.coerceAtLeast(0.0).toLong()
        val (h, m, s) = Triple(total / 3600, total % 3600 / 60, total % 60)
        return if (h > 0) "%d:%02d:%02d".format(Locale.ROOT, h, m, s) else "%d:%02d".format(Locale.ROOT, m, s)
    }

    /** "방금 전", "5분 전", "3시간 전", 하루가 넘으면 날짜 */
    fun relative(at: Instant, now: Instant = Instant.now(), zone: ZoneId = ZoneId.systemDefault()): String {
        val minutes = Duration.between(at, now).toMinutes()
        return when {
            minutes < 1 -> "방금 전"
            minutes < 60 -> "${minutes}분 전"
            minutes < 1440 -> "${minutes / 60}시간 전"
            else -> dateTime.format(at.atZone(zone))
        }
    }

    /** 방송 시작부터 지금까지 ("12:34", "1:02:03") */
    fun elapsed(since: Instant, now: Instant = Instant.now()): String =
        duration(Duration.between(since, now).toMillis() / 1000.0)

    fun date(at: Instant, zone: ZoneId = ZoneId.systemDefault()): String = date.format(at.atZone(zone))
}

/** 파일 크기 문구 (예: 12.3MB). 업로드 한도(500MB)와 같이 1024 단위로 센다 */
object ByteText {
    fun of(bytes: Long): String {
        val units = listOf("KB", "MB", "GB")
        var value = bytes / 1024.0
        var unit = 0
        while (value >= 1024 && unit < units.lastIndex) {
            value /= 1024
            unit++
        }
        return if (unit == 0) "%.0fKB".format(Locale.ROOT, value) else "%.1f%s".format(Locale.ROOT, value, units[unit])
    }
}
