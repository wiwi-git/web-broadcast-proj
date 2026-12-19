@testable import Data
import Domain
import Foundation
import Testing

/// 받은 요청을 적어 두고, 정해 둔 응답을 차례로 돌려주는 가짜 서버
private final class FakeServer: HTTPTransport, @unchecked Sendable {
    struct Reply {
        var status = 200
        var headers: [String: String] = [:]
        var body = "{}"
    }

    private let lock = NSLock()
    private var replies: [Reply]
    private(set) var requests: [URLRequest] = []

    init(_ replies: Reply...) {
        self.replies = replies
    }

    func send(_ request: URLRequest) async throws -> (Foundation.Data, HTTPURLResponse) {
        let reply = lock.withLock {
            requests.append(request)
            return replies.removeFirst()
        }
        let response = HTTPURLResponse(url: request.url!, statusCode: reply.status, httpVersion: "HTTP/1.1", headerFields: reply.headers)!
        return (Foundation.Data(reply.body.utf8), response)
    }

    var paths: [String] { lock.withLock { requests.map { "\($0.httpMethod!) \($0.url!.path())" } } }
    func header(_ name: String, at index: Int) -> String? { lock.withLock { requests[index].value(forHTTPHeaderField: name) } }
}

private struct Empty: Codable {}

@Suite struct APIClientTests {
    private let vault = InMemoryCookieVault()

    private func client(_ server: FakeServer) -> APIClient {
        APIClient(config: .production, cookies: CookieJar(vault: vault), transport: server)
    }

    @Test func sendsBackTheSessionCookieAndKeepsItAfterARestart() async throws {
        let server = FakeServer(
            .init(headers: ["Set-Cookie": "SESSION=abc; Path=/; Secure; HttpOnly; SameSite=Lax"]),
            .init()
        )
        let api = client(server)

        let _: Empty = try await api.get("/api/auth/me")
        let _: Empty = try await api.get("/api/broadcasts")

        #expect(server.header("Cookie", at: 0) == nil)
        #expect(server.header("Cookie", at: 1) == "SESSION=abc")

        // 앱을 다시 켠 것처럼 같은 vault로 새 CookieJar를 만든다. 만료 시각 없는 세션 쿠키도 남아 있어야 한다
        let restarted = CookieJar(vault: vault)
        #expect(restarted.value(named: "SESSION", for: URL(string: "https://live.duse.dev/api")!) == "abc")
    }

    @Test func fetchesAnXSRFTokenBeforeTheFirstStateChangingRequest() async throws {
        let server = FakeServer(
            .init(headers: ["Set-Cookie": "XSRF-TOKEN=t1; Path=/"], body: #"{"user":null}"#),
            .init(status: 204, body: "")
        )
        let api = client(server)

        try await api.send(.post, "/api/auth/logout", json: Optional<Empty>.none)

        #expect(server.paths == ["GET /api/auth/me", "POST /api/auth/logout"])
        #expect(server.header("X-XSRF-TOKEN", at: 1) == "t1")
        #expect(server.header("X-XSRF-TOKEN", at: 0) == nil)
    }

    @Test func retriesOnceWithAFreshTokenWhenTheServerRejectsIt() async throws {
        let server = FakeServer(
            .init(status: 403, body: #"{"detail":"요청이 거부되었습니다. 페이지를 새로고침한 뒤 다시 시도해 주세요."}"#),
            .init(headers: ["Set-Cookie": "XSRF-TOKEN=new; Path=/"]),
            .init(body: #"{}"#)
        )
        let api = client(server)
        api.cookies.store(
            from: HTTPURLResponse(url: URL(string: "https://live.duse.dev/")!, statusCode: 200, httpVersion: nil,
                                  headerFields: ["Set-Cookie": "XSRF-TOKEN=old; Path=/"])!,
            url: URL(string: "https://live.duse.dev/")!
        )

        let _: Empty = try await api.send(.patch, "/api/channels/me", json: ["name": "새 이름"])

        #expect(server.paths == ["PATCH /api/channels/me", "GET /api/auth/me", "PATCH /api/channels/me"])
        #expect(server.header("X-XSRF-TOKEN", at: 0) == "old")
        #expect(server.header("X-XSRF-TOKEN", at: 2) == "new")
    }

    @Test func givesUpAfterOneRetryAndReturnsTheServerMessage() async {
        let forbidden = FakeServer.Reply(status: 403, body: #"{"detail":"방송한 사람만 할 수 있습니다."}"#)
        let server = FakeServer(
            .init(headers: ["Set-Cookie": "XSRF-TOKEN=t; Path=/"]),
            forbidden,
            .init(),
            forbidden
        )
        let api = client(server)

        await #expect(throws: RepositoryError.server(status: 403, message: "방송한 사람만 할 수 있습니다.")) {
            try await api.send(.post, "/api/broadcasts/b1/end", json: Optional<Empty>.none)
        }
        #expect(server.paths.count == 4)
    }

    @Test func forgetsACookieTheServerExpires() async throws {
        let server = FakeServer(
            .init(headers: ["Set-Cookie": "SESSION=abc; Path=/"]),
            .init(headers: ["Set-Cookie": "SESSION=; Path=/; Max-Age=0"]),
            .init()
        )
        let api = client(server)

        let _: Empty = try await api.get("/api/auth/me")
        let _: Empty = try await api.get("/api/auth/me")
        let _: Empty = try await api.get("/api/auth/me")

        #expect(server.header("Cookie", at: 2) == nil)
        #expect(CookieJar(vault: vault).value(named: "SESSION", for: URL(string: "https://live.duse.dev/")!) == nil)
    }

    @Test func reportsAnUnreachableServer() async {
        struct Offline: HTTPTransport {
            func send(_ request: URLRequest) async throws -> (Foundation.Data, HTTPURLResponse) {
                throw URLError(.notConnectedToInternet)
            }
        }
        let api = APIClient(config: .production, cookies: CookieJar(vault: vault), transport: Offline())

        await #expect(throws: RepositoryError.unreachable) {
            let _: Empty = try await api.get("/api/broadcasts")
        }
    }
}

@Suite struct ServerConfigTests {
    private let local = ServerConfig(infoDictionary: [
        "DuseAPIOrigin": "http://localhost:8180",
        "DuseHLSOrigin": "http://localhost:8888",
        "DuseWHIPOrigin": "http://localhost:8889",
        "DuseWebOrigin": "http://localhost:5173",
    ])

    @Test func sendsMediaPathsToMediaMTXWithoutThePrefixLocally() {
        #expect(local.resolve("/api/broadcasts")?.absoluteString == "http://localhost:8180/api/broadcasts")
        #expect(local.resolve("/media/v1/master.m3u8")?.absoluteString == "http://localhost:8180/media/v1/master.m3u8")
        #expect(local.resolve("/hls/live/b1/index.m3u8")?.absoluteString == "http://localhost:8888/live/b1/index.m3u8")
        #expect(local.resolve("/whip/live/b1/whep")?.absoluteString == "http://localhost:8889/live/b1/whep")
    }

    @Test func keepsOnePathOnTheProductionServer() {
        let production = ServerConfig.production
        #expect(production.resolve("/hls/live/b1/index.m3u8")?.absoluteString == "https://live.duse.dev/hls/live/b1/index.m3u8")
        #expect(production.resolve("/whip/live/b1/whep")?.absoluteString == "https://live.duse.dev/whip/live/b1/whep")
        #expect(production.resolve("https://cdn.example.com/a.jpg")?.absoluteString == "https://cdn.example.com/a.jpg")
        #expect(production.resolve("/hlsx/a")?.absoluteString == "https://live.duse.dev/hlsx/a")
    }

    @Test func fallsBackToProductionWhenTheBuildSettingIsMissing() {
        #expect(ServerConfig(infoDictionary: [:]) == .production)
        #expect(ServerConfig(infoDictionary: ["DuseAPIOrigin": "$(DUSE_API_ORIGIN)"]) == .production)
    }
}
