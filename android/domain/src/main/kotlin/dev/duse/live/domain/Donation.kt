package dev.duse.live.domain

import java.time.Instant

/**
 * 방송 화면에 공개되는 완료된 후원. 앱에서는 후원하지 않고(웹에서만 한다), 웹에서 보낸 후원을 알림과 댓글 사이에 보여 준다.
 * 스토어에 올린 0.1.9와 같다 (app/src/config.rs의 SHOW_DONATION_ALERTS)
 */
data class Donation(
    val id: String,
    val donor: UserSummary,
    val amount: Long,
    val message: String?,
    val completedAt: Instant,
)

interface DonationRepository {
    /** 최근 완료된 후원을 오래된 순으로 */
    suspend fun fetchBroadcastDonations(broadcastId: String): List<Donation>
}
