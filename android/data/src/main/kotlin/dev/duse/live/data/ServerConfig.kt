package dev.duse.live.data

/**
 * 서버 주소. 규칙은 iOS 앱(ServerConfig.swift)과 같다.
 *
 * 서버는 미디어 주소를 `/hls/...`, `/whip/...`, `/media/...` 같은 상대 경로로 준다.
 * `/hls`·`/whip`은 MediaMTX로, 나머지는 Spring으로 보낸다. 앞 접두사는 떼고 각 origin 뒤에 붙인다.
 * 운영에서는 Caddy가 한 주소 아래에서 나눠 주므로 hlsOrigin이 `https://live.duse.dev/hls`처럼 접두사를 다시 갖는다.
 */
data class ServerConfig(val apiOrigin: String, val hlsOrigin: String, val whipOrigin: String) {
    /** 서버가 준 경로를 요청할 수 있는 주소로 바꾼다. 이미 절대 주소면 그대로 둔다 */
    fun resolve(path: String): String {
        if (!path.startsWith("/")) return path
        strip("/hls", path)?.let { return hlsOrigin.trimEnd('/') + it }
        strip("/whip", path)?.let { return whipOrigin.trimEnd('/') + it }
        return apiOrigin.trimEnd('/') + path
    }

    /** `/hls/a`는 `/a`로. `/hlsx`처럼 접두사만 같은 경로는 null */
    private fun strip(prefix: String, path: String): String? {
        if (!path.startsWith(prefix)) return null
        val rest = path.removePrefix(prefix)
        return rest.takeIf { it.isEmpty() || it[0] == '/' || it[0] == '?' }
    }
}
