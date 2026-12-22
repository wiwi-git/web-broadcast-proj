package dev.duse.live.controllers

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import dev.duse.live.domain.RepositoryError
import dev.duse.live.domain.UploadRules
import dev.duse.live.domain.VideoRules
import dev.duse.live.domain.VideoSource
import dev.duse.live.domain.VideoUpload
import dev.duse.live.domain.VideoUploadRepository

/**
 * 동영상 업로드 화면: 영상 고르기 → 제목·설명 → 보내기(진행률) → 다 올리면 상세로.
 * 형식·크기는 보내기 전에 막고, 사용자별 총용량과 서버 디스크는 서버의 문구를 그대로 보인다 (.scratch/upload-limits).
 * 앱에 하나뿐이라 올리는 동안 화면을 떠나도 이어진다
 */
class UploadController(private val repository: VideoUploadRepository, private val session: SessionController) {
    var picked by mutableStateOf<VideoSource?>(null)
        private set
    var title by mutableStateOf("")
    var description by mutableStateOf("")

    /** 보내는 중일 때만 있다. 0~1. 1이면 서버가 파일을 확인하는 중이다 */
    var progress by mutableStateOf<Double?>(null)
        private set
    var error by mutableStateOf<String?>(null)
        private set

    /** 다 올린 동영상. 화면이 상세로 넘어간다 */
    var uploadedVideoId by mutableStateOf<String?>(null)
        private set

    val permission: WritePermission get() = session.writePermission
    val isUploading: Boolean get() = progress != null

    /** 고른 파일의 문제(형식, 500MB). 없으면 null */
    val fileProblem: String? get() = picked?.let { UploadRules.problem(it.name, it.byteCount) }

    /** 파일 칸 아래 안내: 문제, 고른 파일 크기, 또는 형식과 최대 크기 */
    val fileHint: String
        get() = fileProblem ?: picked?.let { ByteText.of(it.byteCount) }
            ?: "${UploadRules.allowedExtensions.joinToString()} · 최대 500MB"

    val titleError: String?
        get() = if (title.trim().length > VideoRules.TITLE_MAX_LENGTH) {
            "제목은 ${VideoRules.TITLE_MAX_LENGTH}자까지 쓸 수 있습니다."
        } else null

    val descriptionError: String?
        get() = if (description.length > VideoRules.DESCRIPTION_MAX_LENGTH) {
            "설명은 ${VideoRules.DESCRIPTION_MAX_LENGTH}자까지 쓸 수 있습니다."
        } else null

    val canUpload: Boolean
        get() = picked != null && fileProblem == null && !isUploading && permission == WritePermission.ALLOWED &&
            title.isNotBlank() && titleError == null && descriptionError == null

    /** null이면 고른 것을 읽지 못했다 */
    fun pick(source: VideoSource?) {
        if (isUploading) return
        error = if (source == null) "영상을 불러오지 못했습니다. 다시 골라 주세요." else null
        if (source != null) picked = source
    }

    suspend fun upload() {
        val source = picked ?: return
        if (!canUpload) return
        error = null
        uploadedVideoId = null
        progress = 0.0
        try {
            val video = repository.upload(VideoUpload(source, title.trim(), description)) { fraction ->
                // 스냅샷 상태라 다른 스레드에서 바꿔도 된다. 토큰 때문에 다시 보내도 막대가 뒤로 가지 않는다
                progress = progress?.let { maxOf(it, fraction) }
            }
            clear()
            uploadedVideoId = video.id
        } catch (e: RepositoryError) {
            error = session.message(e)
        } finally {
            progress = null
        }
    }

    /** 화면을 떠날 때. 올리는 중이면 그대로 둔다 */
    fun leave() {
        if (!isUploading) clear()
    }

    /** 상세로 넘어갔다 */
    fun uploadShown() {
        uploadedVideoId = null
    }

    private fun clear() {
        picked = null
        title = ""
        description = ""
        error = null
    }
}
