package dev.duse.live.domain

import java.time.Instant

/** 신고할 수 있는 것 */
sealed interface ReportTarget {
    data class OfBroadcast(val id: String) : ReportTarget
    data class OfVideo(val id: String) : ReportTarget
    data class OfComment(val id: String) : ReportTarget
}

/** 화면에 보이는 순서대로다 (웹 api.ts의 REPORT_REASONS와 같다). 이름을 그대로 서버에 보낸다 */
enum class ReportReason(val label: String) {
    SPAM("스팸·광고"),
    HATE("욕설·혐오"),
    SEXUAL("성적인 콘텐츠"),
    VIOLENCE("폭력·위험한 행동"),
    COPYRIGHT("저작권 침해"),
    OTHER("기타"),
}

/** 서버(Report)와 같은 제약 */
object ReportRules {
    const val DETAIL_MAX_LENGTH = 200
}

/** ALREADY_REPORTED: 같은 대상을 이미 신고했다 (서버 409) */
enum class ReportOutcome { FILED, ALREADY_REPORTED }

/** 내가 차단한 회원 */
data class BlockedUser(val user: UserSummary, val blockedAt: Instant)

/** 신고와 차단. 차단하면 그 회원의 방송·동영상·댓글이 내게 보이지 않고, 그 회원은 내 방송·동영상에 댓글을 쓸 수 없다 */
interface ModerationRepository {
    suspend fun report(target: ReportTarget, reason: ReportReason, detail: String): ReportOutcome

    /** 최근에 차단한 순 */
    suspend fun fetchBlocks(): List<BlockedUser>

    /** 이미 차단했어도 성공한다 */
    suspend fun block(userId: String)

    /** 차단하지 않았어도 성공한다 */
    suspend fun unblock(userId: String)
}
