package dev.duse.live.data

import dev.duse.live.domain.Video
import dev.duse.live.domain.VideoPage
import dev.duse.live.domain.VideoQuality
import dev.duse.live.domain.VideoRepository
import dev.duse.live.domain.VideoSource
import dev.duse.live.domain.VideoUpload
import dev.duse.live.domain.VideoUploadRepository
import java.io.IOException
import okhttp3.MediaType
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.MultipartBody
import okhttp3.RequestBody
import okio.BufferedSink
import okio.source

class RemoteVideoRepository(private val api: ApiClient) : VideoRepository {
    override suspend fun fetchPage(page: Int): VideoPage = api.get<VideoPageDto>("/api/videos?page=$page").toEntity(api.config)

    override suspend fun fetchMine(page: Int): VideoPage =
        api.get<VideoPageDto>("/api/videos/mine?page=$page").toEntity(api.config)

    override suspend fun fetchVideo(id: String): Video =
        api.get<VideoDto>("/api/videos/${id.urlEncoded}").toEntity(api.config)

    override suspend fun edit(id: String, title: String, description: String): Video =
        api.send<VideoDto>("PATCH", "/api/videos/${id.urlEncoded}", api.encode(VideoEditBody(title, description)))
            .toEntity(api.config)

    override suspend fun delete(id: String) = api.run("DELETE", "/api/videos/${id.urlEncoded}")

    override suspend fun qualities(playbackUrl: String): List<VideoQuality> =
        MasterPlaylist.qualities(api.check(api.exchange("GET", playbackUrl)))
}

/** HLS 마스터 재생목록(m3u8)에서 화질을 읽는다 */
internal object MasterPlaylist {
    private const val TAG = "#EXT-X-STREAM-INF:"

    /** 이름=값. 따옴표 안의 쉼표는 나누지 않는다 */
    private val attribute = Regex("""([A-Z0-9-]+)=("[^"]*"|[^,]*)""")

    /** 짧은 변이 같은 화질은 하나로 합치고, 화질이 둘 이상일 때만 높은 것부터 돌려준다 (하나면 고를 것이 없다) */
    fun qualities(text: String): List<VideoQuality> {
        val all = text.lineSequence().filter { it.startsWith(TAG) }.mapNotNull { line ->
            val attributes = attribute.findAll(line.removePrefix(TAG)).associate { it.groupValues[1] to it.groupValues[2] }
            val (width, height) = attributes["RESOLUTION"]?.split("x")?.mapNotNull(String::toIntOrNull)
                ?.takeIf { it.size == 2 } ?: return@mapNotNull null
            VideoQuality(width, height, attributes["BANDWIDTH"]?.toIntOrNull() ?: 0)
        }
        val best = all.groupBy { it.shortSide }.values.map { it.max() }.sortedDescending()
        return if (best.size > 1) best else emptyList()
    }
}

/** POST /api/videos (multipart: title, description, file) */
class RemoteVideoUploadRepository(private val api: ApiClient) : VideoUploadRepository {
    override suspend fun upload(upload: VideoUpload, progress: (Double) -> Unit): Video {
        val body = MultipartBody.Builder().setType(MultipartBody.FORM)
            .addFormDataPart("title", upload.title)
            .addFormDataPart("description", upload.description)
            .addFormDataPart("file", upload.source.name, SourceBody(upload.source, progress))
            .build()
        return api.decode<VideoDto>(api.upload("/api/videos", body)).toEntity(api.config)
    }
}

/**
 * 보내는 중에 파일을 읽지 못했다. OkHttp는 요청 본문에서 IOException이 아닌 오류(권한이 없어진 SecurityException 등)가 나면
 * 앱을 죽이므로 이것으로 바꿔 던진다
 */
internal class UnreadableFileException(cause: Exception) : IOException(cause)

private inline fun <T> readingFile(work: () -> T): T = try {
    work()
} catch (e: IOException) {
    throw UnreadableFileException(e)
} catch (e: RuntimeException) {
    throw UnreadableFileException(e)
}

/** 파일을 조금씩 읽어 보낸다. 500MB 영상을 메모리에 올리지 않는다 */
private class SourceBody(private val source: VideoSource, private val progress: (Double) -> Unit) : RequestBody() {
    override fun contentType(): MediaType = source.mimeType?.toMediaTypeOrNull() ?: "application/octet-stream".toMediaType()

    override fun contentLength(): Long = source.byteCount

    override fun writeTo(sink: BufferedSink) {
        readingFile { source.open() }.source().use { input ->
            var sent = 0L
            while (true) {
                val read = readingFile { input.read(sink.buffer, CHUNK) }
                if (read == -1L) break
                sink.emitCompleteSegments()
                sent += read
                if (source.byteCount > 0) progress((sent.toDouble() / source.byteCount).coerceAtMost(1.0))
            }
        }
    }

    private companion object {
        const val CHUNK = 64L * 1024
    }
}
