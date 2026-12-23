package dev.duse.live.data

import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response

/**
 * WHIP·WHEP의 SDP 주고받기. 미디어 서버(MediaMTX)에 offer를 POST하고 answer를 받는다.
 * 로그인 쿠키는 보내지 않는다. 주소에 스트림 키가 들어 있을 수 있어 오류에 주소를 적지 않는다
 */
class SdpClient(base: OkHttpClient = OkHttpClient()) {
    private val http = base.newBuilder().callTimeout(15, TimeUnit.SECONDS).build()

    class Answer(val status: Int, val sdp: String)

    /** 서버에 닿지 못하면 null */
    suspend fun exchange(url: String, offer: String): Answer? {
        // 글자로 넘기면 OkHttp가 charset을 붙인다. MediaMTX는 정확히 application/sdp만 받는다
        val body = offer.toByteArray().toRequestBody("application/sdp".toMediaType())
        return try {
            http.newCall(Request.Builder().url(url).post(body).build()).answer()
        } catch (_: IOException) {
            null
        }
    }
}

private suspend fun Call.answer(): SdpClient.Answer = suspendCancellableCoroutine { continuation ->
    continuation.invokeOnCancellation { cancel() }
    enqueue(object : Callback {
        override fun onFailure(call: Call, e: IOException) {
            if (continuation.isActive) continuation.resumeWithException(e)
        }

        override fun onResponse(call: Call, response: Response) {
            val result = runCatching { response.use { SdpClient.Answer(it.code, it.body.string()) } }
            if (!continuation.isActive) return
            result.fold({ continuation.resume(it) }, { continuation.resumeWithException(it) })
        }
    })
}
