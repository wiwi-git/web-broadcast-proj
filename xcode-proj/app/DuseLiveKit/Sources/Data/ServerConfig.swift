import Foundation

/// 서버 주소. 규칙은 Dioxus 앱(app/src/config.rs)과 같다.
///
/// 서버는 미디어 주소를 `/hls/...`, `/whip/...`, `/media/...` 같은 상대 경로로 준다.
/// `/hls`·`/whip`은 MediaMTX로, 나머지는 Spring으로 보낸다. 앞 접두사는 떼고 각 origin 뒤에 붙인다.
/// 운영에서는 Caddy가 한 주소 아래에서 나눠 주므로 `hlsOrigin`이 `https://live.duse.dev/hls`처럼 접두사를 다시 갖는다.
public struct ServerConfig: Equatable, Sendable {
    /// Spring 서버 (`/api`, `/media`)
    public let apiOrigin: URL
    /// MediaMTX HLS (`/hls`)
    public let hlsOrigin: URL
    /// MediaMTX WHIP·WHEP (`/whip`)
    public let whipOrigin: URL
    /// 웹(React). 약관·비밀번호 찾기·후원 결제를 기본 브라우저로 연다
    public let webOrigin: URL

    public init(apiOrigin: URL, hlsOrigin: URL, whipOrigin: URL, webOrigin: URL) {
        self.apiOrigin = apiOrigin
        self.hlsOrigin = hlsOrigin
        self.whipOrigin = whipOrigin
        self.webOrigin = webOrigin
    }

    /// 운영 서버
    public static let production = ServerConfig(
        apiOrigin: URL(string: "https://live.duse.dev")!,
        hlsOrigin: URL(string: "https://live.duse.dev/hls")!,
        whipOrigin: URL(string: "https://live.duse.dev/whip")!,
        webOrigin: URL(string: "https://live.duse.dev")!
    )

    /// 앱 Info.plist의 DuseAPIOrigin, DuseHLSOrigin, DuseWHIPOrigin, DuseWebOrigin으로 만든다.
    /// 값은 빌드 설정(Debug는 로컬 서버, Release는 운영 서버)에서 온다. 하나라도 없거나 틀리면 운영 서버를 쓴다
    public init(infoDictionary: [String: Any]?) {
        func url(_ key: String) -> URL? {
            (infoDictionary?[key] as? String).flatMap { URL(string: $0) }.flatMap { $0.scheme == nil ? nil : $0 }
        }
        guard let api = url("DuseAPIOrigin"), let hls = url("DuseHLSOrigin"),
              let whip = url("DuseWHIPOrigin"), let web = url("DuseWebOrigin")
        else {
            self = .production
            return
        }
        self.init(apiOrigin: api, hlsOrigin: hls, whipOrigin: whip, webOrigin: web)
    }

    /// 서버가 준 경로를 요청할 수 있는 주소로 바꾼다. 이미 절대 주소면 그대로 둔다
    public func resolve(_ path: String) -> URL? {
        guard path.hasPrefix("/") else { return URL(string: path) }
        if let rest = Self.strip("/hls", from: path) { return Self.join(hlsOrigin, rest) }
        if let rest = Self.strip("/whip", from: path) { return Self.join(whipOrigin, rest) }
        return Self.join(apiOrigin, path)
    }

    /// `/hls/a`는 `/a`로, `/hls`는 빈 문자열로. `/hlsx`처럼 접두사만 같은 경로는 nil
    private static func strip(_ prefix: String, from path: String) -> String? {
        guard path.hasPrefix(prefix) else { return nil }
        let rest = path.dropFirst(prefix.count)
        guard rest.isEmpty || rest.hasPrefix("/") || rest.hasPrefix("?") else { return nil }
        return String(rest)
    }

    private static func join(_ origin: URL, _ rest: String) -> URL? {
        var base = origin.absoluteString
        while base.hasSuffix("/") { base.removeLast() }
        return URL(string: base + rest)
    }
}
