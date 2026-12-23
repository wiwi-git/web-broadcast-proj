package dev.duse.live.domain

import java.time.Instant

/** 동영상이나 방송에 단 댓글. updatedAt은 고친 적이 있을 때만 있다 */
data class Comment(
    val id: String,
    val body: String,
    val author: UserSummary,
    val createdAt: Instant,
    val updatedAt: Instant? = null,
)

/** 동영상 댓글의 한 묶음. 최신순 20개씩. nextCursor가 null이면 더 없다 */
data class CommentPage(val items: List<Comment>, val nextCursor: String?, val totalCount: Int)

/** 댓글을 다는 곳 */
sealed interface CommentTarget {
    data class OnVideo(val id: String) : CommentTarget
    data class OnBroadcast(val id: String) : CommentTarget
}

object CommentRules {
    const val MAX_LENGTH = 500
}

interface CommentRepository {
    /** before가 null이면 가장 최근 것부터 */
    suspend fun fetchVideoComments(videoId: String, before: String?): CommentPage

    /** 방송 댓글. 최근 100개를 오래된 순으로 준다. 숨긴 댓글은 다시 읽을 때 빠진다 */
    suspend fun fetchBroadcastComments(broadcastId: String): List<Comment>

    /** 운영자가 숨긴 동영상 댓글의 ID들. 열어 둔 화면이 주기적으로 받아 뺀다 */
    suspend fun fetchHiddenVideoComments(videoId: String): Set<String>
    suspend fun write(body: String, target: CommentTarget): Comment

    /** 쓴 사람만 고치고 지울 수 있다 */
    suspend fun edit(commentId: String, body: String): Comment
    suspend fun delete(commentId: String)
}
