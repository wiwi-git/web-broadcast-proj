package dev.duse.live.data

import dev.duse.live.domain.RepositoryError
import java.io.IOException
import java.net.URLDecoder
import java.net.URLEncoder
import java.time.Instant
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.encodeToString
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.Json
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response

/**
 * 서버 API(`/api`)에 요청을 보내고 JSON을 읽는다.
 *
 * 로그인은 세션 쿠키로 유지한다 (ADR-0003). 상태를 바꾸는 요청(GET이 아닌 것)에는 서버가 `XSRF-TOKEN` 쿠키로 준
 * CSRF 토큰을 `X-XSRF-TOKEN` 헤더로 돌려보낸다. 서버는 그 쿠키를 `GET /api/auth/me`에서만 내려 주므로,
 * 토큰이 없으면 먼저 그 요청을 보낸다. 로그아웃하면 토큰도 지워지는데 이 규칙 덕에 다음 로그인이 바로 된다
 * (Dioxus판 0.1.8·0.1.9에서 고친 문제, .scratch/android-store/issues/08).
 */
class ApiClient(val config: ServerConfig, val cookies: PersistentCookieJar, base: OkHttpClient = OkHttpClient()) {
    private val http = base.newBuilder().cookieJar(cookies)
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .writeTimeout(20, TimeUnit.SECONDS)
        .build()

    /** 큰 파일을 느린 회선으로 올려도 끊지 않는다. 다 받은 뒤 서버가 파일을 확인하는 시간도 기다린다 */
    private val uploads = http.newBuilder()
        .readTimeout(3, TimeUnit.MINUTES)
        .writeTimeout(60, TimeUnit.SECONDS)
        .build()

    /** 응답의 상태와 본문 */
    class Reply(val status: Int, val body: String) {
        val isSuccess: Boolean get() = status in 200..299
    }

    suspend inline fun <reified T> get(path: String): T = decode(check(exchange("GET", path)))

    suspend inline fun <reified T> send(method: String, path: String, json: String? = null): T =
        decode(check(exchange(method, path, json)))

    /** 응답 본문을 쓰지 않는 요청 (로그아웃, 삭제, 204를 돌려주는 요청) */
    suspend fun run(method: String, path: String, json: String? = null) {
        check(exchange(method, path, json))
    }

    /** 요청을 보내고, 실패 응답도 그대로 돌려준다. 닿지 못한 것만 오류다 */
    suspend fun exchange(method: String, path: String, json: String? = null): Reply {
        val body = when {
            method == "GET" -> null
            json != null -> json.toRequestBody(JSON)
            else -> EMPTY
        }
        return exchange(http, method, path, body)
    }

    /** multipart 등 큰 본문을 POST한다. 403이면 토큰을 새로 받아 한 번 더 보내므로 body는 여러 번 쓸 수 있어야 한다 */
    suspend fun upload(path: String, body: RequestBody): String = check(exchange(uploads, "POST", path, body))

    private suspend fun exchange(client: OkHttpClient, method: String, path: String, body: RequestBody?): Reply {
        val url = config.resolve(path)
        val changesState = method != "GET"
        if (changesState && xsrfToken(url) == null) refreshXsrfToken()
        val reply = perform(client, method, url, body)
        // 토큰이 맞지 않으면(다른 기기에서 로그인해 세션이 바뀌는 등) 403이 온다. 토큰을 새로 받아 한 번만 다시 보낸다.
        // 서비스가 권한 때문에 거절한 403이면 다시 보내도 같은 403이 오고, 그 답을 그대로 돌려준다
        if (changesState && reply.status == 403) {
            refreshXsrfToken()
            return perform(client, method, url, body)
        }
        return reply
    }

    private suspend fun refreshXsrfToken() {
        check(perform(http, "GET", config.resolve("/api/auth/me"), null))
    }

    private suspend fun perform(client: OkHttpClient, method: String, url: String, body: RequestBody?): Reply {
        val target = url.toHttpUrlOrNull() ?: throw RepositoryError.InvalidResponse()
        val request = Request.Builder().url(target).method(method, body).header("Accept", "application/json")
        if (method != "GET") xsrfToken(url)?.let { request.header("X-XSRF-TOKEN", it) }
        return try {
            client.newCall(request.build()).await()
        } catch (e: UnreadableFileException) {
            throw RepositoryError.UnreadableFile()
        } catch (e: IOException) {
            throw RepositoryError.Unreachable()
        }
    }

    private fun xsrfToken(url: String): String? {
        val target = url.toHttpUrlOrNull() ?: return null
        return cookies.value("XSRF-TOKEN", target)?.let { runCatching { URLDecoder.decode(it, "UTF-8") }.getOrDefault(it) }
    }

    fun check(reply: Reply): String {
        if (reply.isSuccess) return reply.body
        if (reply.status == 401) throw RepositoryError.Unauthorized()
        // 서버 오류 본문은 ProblemDetail이다. 사용자에게 보일 문구는 detail에 있다
        val detail = runCatching { json.decodeFromString<ProblemDetail>(reply.body).detail?.trim() }.getOrNull()
        throw RepositoryError.Server(reply.status, detail?.ifEmpty { null })
    }

    inline fun <reified T> decode(body: String): T = try {
        json.decodeFromString<T>(body)
    } catch (e: IllegalArgumentException) {
        // SerializationException도 IllegalArgumentException이다
        throw RepositoryError.InvalidResponse()
    }

    inline fun <reified T> encode(value: T): String = json.encodeToString(value)

    companion object {
        val json = Json {
            ignoreUnknownKeys = true
            explicitNulls = false
        }
        private val JSON = "application/json".toMediaType()
        private val EMPTY = ByteArray(0).toRequestBody()
    }
}

@Serializable
private data class ProblemDetail(val detail: String? = null)

/** 응답 본문까지 다 읽고 돌려준다. 코루틴이 취소되면 요청도 취소한다 */
private suspend fun Call.await(): ApiClient.Reply = suspendCancellableCoroutine { continuation ->
    continuation.invokeOnCancellation { cancel() }
    enqueue(object : Callback {
        override fun onFailure(call: Call, e: IOException) {
            if (continuation.isActive) continuation.resumeWithException(e)
        }

        override fun onResponse(call: Call, response: Response) {
            val reply = try {
                response.use { ApiClient.Reply(it.code, it.body.string()) }
            } catch (e: IOException) {
                if (continuation.isActive) continuation.resumeWithException(e)
                return
            }
            if (continuation.isActive) continuation.resume(reply)
        }
    })
}

/** 서버의 시간은 ISO 8601이다. 소수 초가 붙기도 하고 안 붙기도 한다 */
internal object InstantSerializer : KSerializer<Instant> {
    override val descriptor = PrimitiveSerialDescriptor("Instant", PrimitiveKind.STRING)
    override fun serialize(encoder: Encoder, value: Instant) = encoder.encodeString(value.toString())
    override fun deserialize(decoder: Decoder): Instant = try {
        Instant.parse(decoder.decodeString())
    } catch (e: java.time.format.DateTimeParseException) {
        throw SerializationException("날짜가 아님", e)
    }
}

/** 주소의 경로 한 칸이나 query 값에 넣을 수 있게 바꾼다 */
internal val String.urlEncoded: String get() = URLEncoder.encode(this, "UTF-8").replace("+", "%20")
