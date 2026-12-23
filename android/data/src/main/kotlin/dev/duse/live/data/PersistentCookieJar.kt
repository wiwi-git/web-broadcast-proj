package dev.duse.live.data

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl

/** 쿠키를 앱 밖에 적어 두는 곳. null이면 지운다 */
interface CookieVault {
    fun load(): String?
    fun save(text: String?)
}

/**
 * 서버가 준 쿠키(세션 `SESSION`, `XSRF-TOKEN`)를 갖고 있다가 요청에 붙인다 (ADR-0003).
 *
 * Spring의 세션 쿠키는 만료 시각이 없는 쿠키라서 메모리에만 두면 앱을 켤 때마다 로그인이 풀린다.
 * 그래서 바뀔 때마다 CookieVault에 적어 둔다. 서버 세션은 마지막 요청 뒤 30분이 지나면 끝나므로
 * 그 뒤에는 쿠키가 있어도 다시 로그인해야 한다.
 */
class PersistentCookieJar(private val vault: CookieVault) : CookieJar {
    private val lock = Any()
    private var cookies: List<Cookie> = decode(vault.load())

    override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
        if (cookies.isEmpty()) return
        synchronized(lock) {
            var kept = this.cookies
            for (cookie in cookies) {
                kept = kept.filterNot { it.name == cookie.name && it.domain == cookie.domain && it.path == cookie.path }
                // Max-Age=0 등으로 지우라고 한 쿠키는 다시 넣지 않는다
                if (cookie.expiresAt > System.currentTimeMillis()) kept = kept + cookie
            }
            this.cookies = kept
            vault.save(encode(kept))
        }
    }

    override fun loadForRequest(url: HttpUrl): List<Cookie> = synchronized(lock) {
        val now = System.currentTimeMillis()
        cookies.filter { it.expiresAt > now && it.matches(url) }
    }

    fun value(name: String, url: HttpUrl): String? = loadForRequest(url).firstOrNull { it.name == name }?.value

    /** 로그아웃할 때 서버 세션과 함께 앱의 쿠키도 버린다 */
    fun clear() = synchronized(lock) {
        cookies = emptyList()
        vault.save(null)
    }

    @Serializable
    private data class Stored(
        val name: String, val value: String, val domain: String, val path: String, val expiresAt: Long,
        val persistent: Boolean, val hostOnly: Boolean, val secure: Boolean, val httpOnly: Boolean,
    )

    private fun encode(cookies: List<Cookie>): String = Json.encodeToString(cookies.map {
        Stored(it.name, it.value, it.domain, it.path, it.expiresAt, it.persistent, it.hostOnly, it.secure, it.httpOnly)
    })

    private fun decode(text: String?): List<Cookie> {
        val stored = runCatching { Json.decodeFromString<List<Stored>>(text ?: return emptyList()) }.getOrDefault(emptyList())
        return stored.map {
            Cookie.Builder().name(it.name).value(it.value).path(it.path).apply {
                if (it.hostOnly) hostOnlyDomain(it.domain) else domain(it.domain)
                if (it.persistent) expiresAt(it.expiresAt)
                if (it.secure) secure()
                if (it.httpOnly) httpOnly()
            }.build()
        }
    }
}
