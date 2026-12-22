package dev.duse.live.controllers

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import dev.duse.live.domain.Comment
import dev.duse.live.domain.CommentRepository
import dev.duse.live.domain.CommentRules
import dev.duse.live.domain.CommentTarget
import dev.duse.live.domain.RepositoryError
import dev.duse.live.domain.Video
import dev.duse.live.domain.VideoPage
import dev.duse.live.domain.VideoQuality
import dev.duse.live.domain.VideoRepository
import dev.duse.live.domain.VideoRules
import dev.duse.live.domain.VideoStatus
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.delay

/** 동영상 탭의 목록. 한 쪽씩 넘긴다 */
class VideoListController(private val repository: VideoRepository) {
    var phase: Loadable<VideoPage> by mutableStateOf(Loadable.Loading)
        private set

    /** 당겨서 새로 고칠 때는 지금 쪽을 다시 읽는다. 실패해도 보던 목록은 그대로 둔다 */
    suspend fun load(page: Int? = null) {
        if (phase is Loadable.Failed) phase = Loadable.Loading
        try {
            phase = Loadable.Loaded(repository.fetchPage(page ?: phase.valueOrNull?.page ?: 0))
        } catch (e: RepositoryError) {
            if (phase !is Loadable.Loaded) phase = Loadable.Failed(ErrorMessage.of(e))
        }
    }
}

/** 내 정보 → 내 동영상. 변환 중·실패한 것까지 보여 주고, 변환 중인 것이 있으면 몇 초마다 다시 읽는다 */
class MyVideosController(private val repository: VideoRepository) {
    var phase: Loadable<List<Video>> by mutableStateOf(Loadable.Loading)
        private set

    /** 첫 쪽(최신 것)만 읽는다. 실패해도 보던 목록은 그대로 둔다 */
    suspend fun load() {
        try {
            phase = Loadable.Loaded(repository.fetchMine(0).items)
        } catch (e: RepositoryError) {
            if (phase !is Loadable.Loaded) phase = Loadable.Failed(ErrorMessage.of(e))
        }
    }

    suspend fun watch(interval: Duration = 3.seconds) {
        load()
        while (phase.valueOrNull.orEmpty().any { it.status == VideoStatus.PROCESSING }) {
            delay(interval)
            load()
        }
    }
}

/** 동영상 상세: 재생할 주소와 화질, 올린 사람의 수정·삭제 */
class VideoDetailController(
    val videoId: String,
    private val repository: VideoRepository,
    private val session: SessionController,
) {
    var phase: Loadable<Video> by mutableStateOf(Loadable.Loading)
        private set

    /** 화질이 둘 이상일 때만 채운다. 높은 것부터 */
    var qualities by mutableStateOf<List<VideoQuality>>(emptyList())
        private set

    /** null이면 자동(네트워크에 맞춰 재생기가 고른다) */
    var selectedQuality by mutableStateOf<VideoQuality?>(null)

    var isEditing by mutableStateOf(false)
    var draftTitle by mutableStateOf("")
    var draftDescription by mutableStateOf("")
    var isSaving by mutableStateOf(false)
        private set
    var editError by mutableStateOf<String?>(null)
        private set

    var isDeleting by mutableStateOf(false)
        private set
    var deleteError by mutableStateOf<String?>(null)
        private set

    /** 지웠다. 화면은 목록으로 돌아간다 */
    var isDeleted by mutableStateOf(false)
        private set

    val video: Video? get() = phase.valueOrNull
    val isOwner: Boolean get() = video?.let { it.owner.id == session.member?.id } ?: false

    suspend fun load() {
        try {
            val firstPublished = video?.playbackUrl == null
            val loaded = repository.fetchVideo(videoId)
            phase = Loadable.Loaded(loaded)
            val url = loaded.playbackUrl
            // 화질 목록을 못 읽어도 자동 화질로 재생은 된다
            if (firstPublished && url != null) qualities = attempt { repository.qualities(url) }.orEmpty()
        } catch (e: RepositoryError) {
            if (e is RepositoryError.Server && e.status == 404) {
                phase = Loadable.Failed("동영상을 찾을 수 없습니다.")
            } else if (video == null) {
                phase = Loadable.Failed(ErrorMessage.of(e))
            }
        }
    }

    /** 처리 중인 동영상은 끝날 때까지 몇 초마다 다시 읽는다 */
    suspend fun waitWhileProcessing(interval: Duration = 3.seconds) {
        while (video?.status == VideoStatus.PROCESSING) {
            delay(interval)
            load()
        }
    }

    // 수정·삭제 (올린 사람만)

    fun startEditing() {
        val video = video ?: return
        draftTitle = video.title
        draftDescription = video.description.orEmpty()
        editError = null
        isEditing = true
    }

    val titleError: String?
        get() = when {
            draftTitle.isBlank() -> "제목을 입력해 주세요."
            draftTitle.trim().length > VideoRules.TITLE_MAX_LENGTH -> "제목은 ${VideoRules.TITLE_MAX_LENGTH}자까지 쓸 수 있습니다."
            else -> null
        }

    val descriptionError: String?
        get() = if (draftDescription.trim().length > VideoRules.DESCRIPTION_MAX_LENGTH) {
            "설명은 ${VideoRules.DESCRIPTION_MAX_LENGTH}자까지 쓸 수 있습니다."
        } else null

    val canSave: Boolean get() = !isSaving && titleError == null && descriptionError == null

    suspend fun save() {
        if (!canSave) return
        isSaving = true
        editError = null
        try {
            phase = Loadable.Loaded(repository.edit(videoId, draftTitle.trim(), draftDescription.trim()))
            isEditing = false
        } catch (e: RepositoryError) {
            editError = session.message(e)
        } finally {
            isSaving = false
        }
    }

    suspend fun delete() {
        isDeleting = true
        deleteError = null
        try {
            repository.delete(videoId)
            isDeleted = true
        } catch (e: RepositoryError) {
            deleteError = session.message(e)
        } finally {
            isDeleting = false
        }
    }
}

/** 동영상 댓글: 최신순 20개씩 더 보기, 쓰기, 내 댓글 고치기·지우기, 운영자가 숨긴 댓글 빼기 */
class VideoCommentsController(
    val videoId: String,
    private val repository: CommentRepository,
    private val session: SessionController,
) {
    data class RowError(val commentId: String, val message: String)

    var comments by mutableStateOf<List<Comment>?>(null)
        private set
    var totalCount by mutableIntStateOf(0)
        private set
    private var nextCursor by mutableStateOf<String?>(null)
    var isLoadingMore by mutableStateOf(false)
        private set
    var loadError by mutableStateOf<String?>(null)
        private set

    var draft by mutableStateOf("")
    var isPosting by mutableStateOf(false)
        private set
    var postError by mutableStateOf<String?>(null)
        private set

    /** 고치는 중인 댓글 */
    var editingId by mutableStateOf<String?>(null)
        private set
    var editDraft by mutableStateOf("")

    /** 고치거나 지우는 중인 댓글 */
    var busyId by mutableStateOf<String?>(null)
        private set
    var rowError by mutableStateOf<RowError?>(null)
        private set

    val hasMore: Boolean get() = nextCursor != null
    val writePermission: WritePermission get() = session.writePermission

    suspend fun load() {
        loadError = null
        try {
            val page = repository.fetchVideoComments(videoId, null)
            comments = page.items
            nextCursor = page.nextCursor
            totalCount = page.totalCount
        } catch (e: RepositoryError) {
            loadError = ErrorMessage.of(e)
        }
    }

    suspend fun loadMore() {
        val cursor = nextCursor ?: return
        if (isLoadingMore) return
        isLoadingMore = true
        loadError = null
        try {
            val page = repository.fetchVideoComments(videoId, cursor)
            // 그 사이 새로 쓴 댓글이 있어도 겹치지 않게 ID로 거른다
            comments = (comments.orEmpty() + page.items).distinctBy { it.id }
            nextCursor = page.nextCursor
            totalCount = page.totalCount
        } catch (e: RepositoryError) {
            loadError = ErrorMessage.of(e)
        } finally {
            isLoadingMore = false
        }
    }

    /** 화면이 보이는 동안 몇 초마다 운영자가 숨긴 댓글을 뺀다. 실패하면 다음 주기에 다시 한다 */
    suspend fun watchHiddenComments(interval: Duration = 3.seconds) {
        while (true) {
            delay(interval)
            val hidden = attempt { repository.fetchHiddenVideoComments(videoId) } ?: continue
            remove { it.id in hidden }
        }
    }

    /** 차단한 회원의 댓글을 뺀다 */
    fun hideComments(authorId: String) = remove { it.author.id == authorId }

    /** 위의 "댓글 n개"도 뺀 만큼 줄인다 */
    private fun remove(matching: (Comment) -> Boolean) {
        val current = comments ?: return
        val kept = current.filterNot(matching)
        if (kept.size == current.size) return
        totalCount = (totalCount - (current.size - kept.size)).coerceAtLeast(0)
        comments = kept
    }

    fun isMine(comment: Comment): Boolean = session.member?.id == comment.author.id

    val canPost: Boolean
        get() = !isPosting && writePermission == WritePermission.ALLOWED && draft.isNotBlank() && lengthError(draft) == null

    suspend fun post() {
        if (!canPost) return
        isPosting = true
        postError = null
        try {
            comments = listOf(repository.write(draft.trim(), CommentTarget.OnVideo(videoId))) + comments.orEmpty()
            totalCount++
            draft = ""
        } catch (e: RepositoryError) {
            postError = session.message(e)
        } finally {
            isPosting = false
        }
    }

    fun startEditing(comment: Comment) {
        editingId = comment.id
        editDraft = comment.body
        rowError = null
    }

    fun cancelEditing() {
        editingId = null
    }

    val canSaveEdit: Boolean get() = busyId == null && editDraft.isNotBlank() && lengthError(editDraft) == null

    suspend fun saveEdit() {
        val id = editingId ?: return
        if (!canSaveEdit) return
        change(id) {
            val saved = repository.edit(id, editDraft.trim())
            comments = comments?.map { if (it.id == id) saved else it }
            editingId = null
        }
    }

    suspend fun delete(comment: Comment) = change(comment.id) {
        repository.delete(comment.id)
        remove { it.id == comment.id }
    }

    private suspend fun change(id: String, work: suspend () -> Unit) {
        busyId = id
        rowError = null
        try {
            work()
        } catch (e: RepositoryError) {
            rowError = RowError(id, session.message(e))
        } finally {
            busyId = null
        }
    }

    companion object {
        fun lengthError(text: String): String? =
            if (text.trim().length > CommentRules.MAX_LENGTH) "댓글은 ${CommentRules.MAX_LENGTH}자까지 쓸 수 있습니다." else null
    }
}
