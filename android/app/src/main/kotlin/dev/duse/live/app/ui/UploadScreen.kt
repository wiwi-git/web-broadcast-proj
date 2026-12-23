package dev.duse.live.app.ui

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts.OpenDocument
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.duse.live.app.Route
import dev.duse.live.controllers.WritePermission
import dev.duse.live.domain.VideoRules
import dev.duse.live.domain.VideoSource
import java.io.FileNotFoundException
import java.io.InputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 동영상 업로드. 갤러리나 파일에서 영상을 고르고 제목·설명을 적어 올린다.
 * 올리는 동안 화면이나 앱을 나가도 이어지고(UploadService), 다 올리면 이 화면이 새 동영상의 상세로 바뀐다
 */
@Composable
fun UploadScreen(close: () -> Unit) {
    val container = LocalContainer.current
    val controller = container.upload
    DisposableEffect(controller) {
        // 이 화면을 안 보는 사이 끝난 업로드로는 넘어가지 않는다. 그 영상은 내 동영상에 있다
        controller.uploadShown()
        onDispose { controller.leave() }
    }
    LaunchedEffect(controller.uploadedVideoId) {
        val id = controller.uploadedVideoId ?: return@LaunchedEffect
        controller.uploadShown()
        container.router.replaceTop(Route.VideoDetail(id))
    }
    Screen("동영상 업로드", close) {
        when (controller.permission) {
            WritePermission.SIGNED_OUT -> MessageView("로그인이 필요합니다", "동영상을 올리려면 로그인해 주세요. (로그인 탭)")
            WritePermission.NEEDS_VERIFICATION -> MessageView(
                "이메일 인증이 필요합니다", "동영상을 올리려면 이메일 인증을 마쳐 주세요. 인증 메일은 내 정보 탭에서 다시 보낼 수 있습니다.",
            )
            WritePermission.ALLOWED -> UploadForm()
        }
    }
}

@Composable
private fun UploadForm() {
    val controller = LocalContainer.current.upload
    val context = LocalContext.current
    val act = rememberAct()
    val pick = { uri: Uri? ->
        if (uri != null) act { controller.pick(withContext(Dispatchers.IO) { ContentVideo.open(context, uri) }) }
    }
    val gallery = rememberLauncherForActivityResult(PickVisualMedia()) { pick(it) }
    val files = rememberLauncherForActivityResult(OpenDocument()) { pick(it) }
    val editable = !controller.isUploading
    FormColumn {
        SectionTitle("영상 파일")
        controller.picked?.let { Text(it.name, maxLines = 1, overflow = TextOverflow.MiddleEllipsis) }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SmallButton("갤러리에서 고르기", editable) { gallery.launch(PickVisualMediaRequest(PickVisualMedia.VideoOnly)) }
            SmallButton("파일에서 고르기", editable) { files.launch(arrayOf("video/*")) }
        }
        FieldHint(controller.fileProblem, controller.fileHint)

        AppTextField(controller.title, { controller.title = it }, "제목", enabled = editable, isError = controller.titleError != null)
        FieldHint(controller.titleError, "${controller.title.trim().length} / ${VideoRules.TITLE_MAX_LENGTH}")
        AppTextField(
            controller.description, { controller.description = it }, "설명 (선택)", enabled = editable, lines = 4..10,
            isError = controller.descriptionError != null,
        )
        FieldHint(controller.descriptionError, "${controller.description.length} / ${VideoRules.DESCRIPTION_MAX_LENGTH}")

        val progress = controller.progress
        if (progress != null) {
            LinearProgressIndicator({ progress.toFloat() }, Modifier.fillMaxWidth())
            MutedText(if (progress < 1) "업로드 중 ${(progress * 100).toInt()}%" else "파일 확인 중…")
            MutedText("다른 화면이나 앱을 봐도 계속 올라갑니다.")
        } else {
            WideButton("업로드", controller.canUpload) { act { controller.upload() } }
        }
        ErrorText(controller.error)
    }
}

/** 갤러리·파일에서 고른 영상. 앱으로 복사하지 않고 올릴 때 바로 읽는다 (500MB 영상도 저장 공간이 더 들지 않는다) */
private class ContentVideo(
    private val context: Context, private val uri: Uri, override val name: String, override val byteCount: Long,
    override val mimeType: String?,
) : VideoSource {
    override fun open(): InputStream = context.contentResolver.openInputStream(uri) ?: throw FileNotFoundException()

    companion object {
        /** 이름·크기를 읽지 못하면 null */
        fun open(context: Context, uri: Uri): VideoSource? = runCatching {
            val resolver = context.contentResolver
            val mimeType = resolver.getType(uri)
            var name: String? = null
            var size = -1L
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use {
                if (it.moveToFirst()) {
                    name = it.getString(0)
                    if (!it.isNull(1)) size = it.getLong(1)
                }
            }
            if (size <= 0) size = resolver.openAssetFileDescriptor(uri, "r")?.use { it.length } ?: -1
            if (size <= 0) return null
            // 갤러리가 확장자 없는 이름을 주기도 한다. 서버는 확장자로 형식을 본다
            val extension = MimeTypeMap.getSingleton().getExtensionFromMimeType(mimeType)
            val base = name ?: "video"
            val full = if ('.' in base || extension == null) base else "$base.$extension"
            ContentVideo(context.applicationContext, uri, full, size, mimeType)
        }.getOrNull()
    }
}
