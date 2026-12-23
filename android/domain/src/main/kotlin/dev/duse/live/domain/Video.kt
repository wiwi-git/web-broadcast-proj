package dev.duse.live.domain

import java.io.InputStream
import java.time.Instant

/** 업로드한 동영상의 처리 상태. PROCESSING은 ffmpeg가 HLS로 바꾸는 중이다 */
enum class VideoStatus { PROCESSING, PUBLISHED, FAILED }

/** 회원이 올린 동영상 */
data class Video(
    val id: String,
    val title: String,
    val description: String? = null,
    val status: VideoStatus,
    val owner: UserSummary,
    /** 처리가 끝나야 안다 */
    val durationSeconds: Double? = null,
    val createdAt: Instant,
    /** 공개 상태일 때만 있다 */
    val playbackUrl: String? = null,
    val thumbnailUrl: String? = null,
)

/** 동영상 목록의 한 쪽. page는 0부터 센다 */
data class VideoPage(val items: List<Video>, val page: Int, val totalPages: Int) {
    val hasPrevious: Boolean get() = page > 0
    val hasNext: Boolean get() = page + 1 < totalPages
}

/** 서버(Video, VideoService)와 같은 제약 */
object VideoRules {
    const val TITLE_MAX_LENGTH = 100
    const val DESCRIPTION_MAX_LENGTH = 5000
}

/** HLS 마스터 재생목록에 있는 화질 하나 */
data class VideoQuality(val width: Int, val height: Int, val bandwidth: Int) : Comparable<VideoQuality> {
    /** 짧은 변으로 부른다. 세로 영상도 1080p처럼 부르기 위해서다 */
    val shortSide: Int get() = minOf(width, height)
    val label: String get() = "${shortSide}p"

    override fun compareTo(other: VideoQuality): Int = compareValuesBy(this, other, { it.shortSide }, { it.bandwidth })
}

/** 동영상을 읽고 고치고 지운다 */
interface VideoRepository {
    suspend fun fetchPage(page: Int): VideoPage
    suspend fun fetchVideo(id: String): Video

    /** 로그인한 회원의 동영상. 변환 중·실패한 것까지 최신순 */
    suspend fun fetchMine(page: Int): VideoPage

    /** 올린 사람만 할 수 있다 (아니면 403) */
    suspend fun edit(id: String, title: String, description: String): Video
    suspend fun delete(id: String)

    /** HLS 마스터 재생목록을 읽어 화질 목록을 준다. 화질이 하나뿐이면 빈 목록이다 */
    suspend fun qualities(playbackUrl: String): List<VideoQuality>
}

/** 고른 영상 파일. 복사하지 않고 올릴 때 바로 읽는다. open은 여러 번 부를 수 있다(다시 보낼 때) */
interface VideoSource {
    val name: String
    val byteCount: Long
    val mimeType: String?
    fun open(): InputStream
}

data class VideoUpload(val source: VideoSource, val title: String, val description: String)

/**
 * 서버(application.properties, VideoUploadProperties)와 같은 업로드 제한 (.scratch/upload-limits/spec.md).
 * User별 총용량(2GB)과 디스크 여유는 서버만 안다. 넘으면 서버가 문구와 함께 거절한다
 */
object UploadRules {
    const val MAX_FILE_BYTES = 500L * 1024 * 1024
    val allowedExtensions = listOf("mp4", "mov", "mkv", "webm", "avi")

    /** 서버로 보내기 전에 막을 수 있는 문제. 없으면 null */
    fun problem(fileName: String, byteCount: Long): String? = when {
        fileName.substringAfterLast('.', "").lowercase() !in allowedExtensions ->
            "지원하지 않는 형식입니다. (${allowedExtensions.joinToString()})"
        byteCount > MAX_FILE_BYTES -> "파일은 500MB 이하여야 합니다."
        else -> null
    }
}

/** 동영상 올리기. progress는 보낸 비율(0~1)을 몇 번이고 알린다 (부르는 스레드는 정해져 있지 않다) */
interface VideoUploadRepository {
    suspend fun upload(upload: VideoUpload, progress: (Double) -> Unit): Video
}
