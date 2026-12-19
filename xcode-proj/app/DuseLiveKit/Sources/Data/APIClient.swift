import Domain
import Foundation

/// 서버 API(`/api`)에 요청을 보내고 JSON을 읽는다.
///
/// 로그인은 세션 쿠키로 유지한다 (ADR-0003). 쿠키는 CookieJar가 들고 요청마다 붙인다.
/// 상태를 바꾸는 요청(GET이 아닌 것)에는 서버가 `XSRF-TOKEN` 쿠키로 준 CSRF 토큰을 `X-XSRF-TOKEN` 헤더로 돌려보낸다.
/// 서버는 그 쿠키를 `GET /api/auth/me`에서만 내려 주므로(AuthController.me), 토큰이 없으면 먼저 그 요청을 보낸다.
public struct APIClient: Sendable {
    public let config: ServerConfig
    public let cookies: CookieJar
    private let transport: any HTTPTransport

    public init(config: ServerConfig, cookies: CookieJar, transport: any HTTPTransport = URLSessionTransport()) {
        self.config = config
        self.cookies = cookies
        self.transport = transport
    }

    // MARK: - 요청

    /// GET을 보내고 본문을 T로 읽는다
    func get<T: Decodable>(_ path: String, as type: T.Type = T.self) async throws(RepositoryError) -> T {
        try Self.decode(T.self, from: try await send(.get, path))
    }

    /// JSON 본문을 보내고 응답 본문을 T로 읽는다
    func send<T: Decodable>(_ method: HTTPMethod, _ path: String, json body: some Encodable, as type: T.Type = T.self)
        async throws(RepositoryError) -> T
    {
        try Self.decode(T.self, from: try await send(method, path, body: Self.encode(body)))
    }

    /// 응답 본문을 쓰지 않는 요청 (로그아웃, 삭제, 204를 돌려주는 요청)
    func send(_ method: HTTPMethod, _ path: String, json body: (some Encodable)?) async throws(RepositoryError) {
        let data: Foundation.Data? = if let body { Self.encode(body) } else { nil }
        _ = try await send(method, path, body: data)
    }

    /// 요청을 보내고 성공한 응답의 본문을 돌려준다. 실패는 RepositoryError로 바꾼다
    @discardableResult
    func send(_ method: HTTPMethod, _ path: String, body: Foundation.Data? = nil) async throws(RepositoryError) -> Foundation.Data {
        let (data, response) = try await exchange(method, path, body: body)
        return try Self.check(data, response)
    }

    /// JSON 본문을 보내고, 실패 응답도 그대로 돌려준다. ProblemDetail의 detail 밖의 값(방송 충돌의 activeBroadcastId 등)을 읽을 때 쓴다
    func exchange(_ method: HTTPMethod, _ path: String, json body: some Encodable)
        async throws(RepositoryError) -> (Foundation.Data, HTTPURLResponse)
    {
        try await exchange(method, path, body: Self.encode(body))
    }

    /// 요청을 보내고 응답을 그대로 돌려준다. 닿지 못한 것만 오류다. CSRF 토큰 받기와 403 뒤 한 번 다시 보내기를 한다
    private func exchange(_ method: HTTPMethod, _ path: String, body: Foundation.Data?)
        async throws(RepositoryError) -> (Foundation.Data, HTTPURLResponse)
    {
        guard let url = config.resolve(path) else { throw .invalidResponse }
        let changesState = method != .get

        if changesState, xsrfToken(for: url) == nil {
            try await refreshXSRFToken()
        }
        let (data, response) = try await perform(method, url, body: body, changesState: changesState)

        // 토큰이 맞지 않으면(다른 기기에서 로그인해 세션이 바뀌는 등) 403이 온다. 토큰을 새로 받아 한 번만 다시 보낸다.
        // 서비스가 권한 때문에 거절한 403이면 다시 보내도 같은 403이 오고, 그 답을 그대로 돌려준다
        if changesState, response.statusCode == 403 {
            try await refreshXSRFToken()
            return try await perform(method, url, body: body, changesState: true)
        }
        return (data, response)
    }

    /// 파일을 본문으로 POST한다 (multipart 업로드). CSRF는 다른 요청과 같다. 403이면 토큰을 새로 받아 한 번 더 보낸다
    func upload(
        _ path: String, file: URL, contentType: String, progress: @escaping @Sendable (Int64, Int64) -> Void
    ) async throws(RepositoryError) -> Foundation.Data {
        guard let url = config.resolve(path) else { throw .invalidResponse }
        if xsrfToken(for: url) == nil {
            try await refreshXSRFToken()
        }
        var (data, response) = try await performUpload(url, file: file, contentType: contentType, progress: progress)
        if response.statusCode == 403 {
            try await refreshXSRFToken()
            (data, response) = try await performUpload(url, file: file, contentType: contentType, progress: progress)
        }
        return try Self.check(data, response)
    }

    private func performUpload(
        _ url: URL, file: URL, contentType: String, progress: @escaping @Sendable (Int64, Int64) -> Void
    ) async throws(RepositoryError) -> (Foundation.Data, HTTPURLResponse) {
        var request = URLRequest(url: url)
        request.httpMethod = HTTPMethod.post.rawValue
        request.setValue("application/json", forHTTPHeaderField: "Accept")
        request.setValue(contentType, forHTTPHeaderField: "Content-Type")
        // 느린 회선에서도 끊지 않는다. 멈춘 채 오래 있으면 URLSession의 요청 제한 시간에 걸린다
        request.timeoutInterval = 60
        for (name, value) in cookies.requestHeaders(for: url) {
            request.setValue(value, forHTTPHeaderField: name)
        }
        if let token = xsrfToken(for: url) {
            request.setValue(token, forHTTPHeaderField: "X-XSRF-TOKEN")
        }
        do {
            let (data, response) = try await transport.upload(request, fromFile: file, progress: progress)
            cookies.store(from: response, url: url)
            return (data, response)
        } catch {
            throw .unreachable
        }
    }

    /// 이미 완성된 주소(미디어 파일 등)를 GET으로 받는다
    func get(absolute url: URL) async throws(RepositoryError) -> Foundation.Data {
        let (data, response) = try await perform(.get, url, body: nil, changesState: false)
        return try Self.check(data, response)
    }

    private func perform(_ method: HTTPMethod, _ url: URL, body: Foundation.Data?, changesState: Bool)
        async throws(RepositoryError) -> (Foundation.Data, HTTPURLResponse)
    {
        var request = URLRequest(url: url)
        request.httpMethod = method.rawValue
        request.setValue("application/json", forHTTPHeaderField: "Accept")
        // 조회가 응답 없이 멈춰 있지 않게 한다. 넘으면 unreachable이 되어 다시 시도 버튼이 나온다
        request.timeoutInterval = changesState ? 60 : 20
        for (name, value) in cookies.requestHeaders(for: url) {
            request.setValue(value, forHTTPHeaderField: name)
        }
        if changesState, let token = xsrfToken(for: url) {
            request.setValue(token, forHTTPHeaderField: "X-XSRF-TOKEN")
        }
        if let body {
            request.httpBody = body
            request.setValue("application/json", forHTTPHeaderField: "Content-Type")
        }

        let data: Foundation.Data
        let response: HTTPURLResponse
        do {
            (data, response) = try await transport.send(request)
        } catch {
            throw .unreachable
        }
        // 응답이 쿠키를 바꿨을 수 있다 (로그인, 로그아웃, 새 XSRF-TOKEN)
        cookies.store(from: response, url: url)
        return (data, response)
    }

    /// 서버가 XSRF-TOKEN 쿠키를 내려 주게 한다. 로그인 상태도 함께 오지만 여기서는 쓰지 않는다
    private func refreshXSRFToken() async throws(RepositoryError) {
        guard let url = config.resolve("/api/auth/me") else { throw .invalidResponse }
        let (data, response) = try await perform(.get, url, body: nil, changesState: false)
        _ = try Self.check(data, response)
    }

    private func xsrfToken(for url: URL) -> String? {
        // 쿠키 값은 URL 인코딩되어 있을 수 있다 (Spring은 UUID라 대개 그대로다)
        cookies.value(named: "XSRF-TOKEN", for: url).map { $0.removingPercentEncoding ?? $0 }
    }

    // MARK: - 응답

    static func check(_ data: Foundation.Data, _ response: HTTPURLResponse) throws(RepositoryError) -> Foundation.Data {
        guard (200..<300).contains(response.statusCode) else {
            throw error(status: response.statusCode, body: data)
        }
        return data
    }

    /// 서버 오류 본문은 ProblemDetail이다. 사용자에게 보일 문구는 detail에 있다
    static func error(status: Int, body: Foundation.Data) -> RepositoryError {
        if status == 401 { return .unauthorized }
        let detail = (try? JSONDecoder().decode(ProblemDetail.self, from: body))?.detail
        let message = detail?.trimmingCharacters(in: .whitespacesAndNewlines)
        return .server(status: status, message: message?.isEmpty == false ? message : nil)
    }

    private static func decode<T: Decodable>(_ type: T.Type, from data: Foundation.Data) throws(RepositoryError) -> T {
        do {
            return try JSONDecoder.api.decode(T.self, from: data)
        } catch {
            throw .invalidResponse
        }
    }

    private static func encode(_ body: some Encodable) -> Foundation.Data {
        // 앱이 만든 값이라 실패하지 않는다
        (try? JSONEncoder().encode(body)) ?? Foundation.Data()
    }
}

public enum HTTPMethod: String, Sendable {
    case get = "GET"
    case post = "POST"
    case put = "PUT"
    case patch = "PATCH"
    case delete = "DELETE"
}

/// 요청을 실제로 보내는 곳. 테스트는 가짜를 넣는다
public protocol HTTPTransport: Sendable {
    func send(_ request: URLRequest) async throws -> (Foundation.Data, HTTPURLResponse)
    /// 파일을 본문으로 보낸다. progress에 보낸 바이트와 전체 바이트를 알린다
    func upload(_ request: URLRequest, fromFile file: URL, progress: @escaping @Sendable (Int64, Int64) -> Void)
        async throws -> (Foundation.Data, HTTPURLResponse)
}

extension HTTPTransport {
    /// 테스트용 가짜 서버는 파일을 읽어 send로 보낸다
    public func upload(_ request: URLRequest, fromFile file: URL, progress: @escaping @Sendable (Int64, Int64) -> Void)
        async throws -> (Foundation.Data, HTTPURLResponse)
    {
        var request = request
        request.httpBody = try Foundation.Data(contentsOf: file)
        let total = Int64(request.httpBody?.count ?? 0)
        progress(total, total)
        return try await send(request)
    }
}

/// URLSession으로 보낸다. 쿠키는 CookieJar가 다루므로 URLSession은 쿠키를 저장하지도 붙이지도 않는다
public struct URLSessionTransport: HTTPTransport {
    private let session: URLSession

    public init() {
        let configuration = URLSessionConfiguration.ephemeral
        configuration.httpCookieStorage = nil
        configuration.httpShouldSetCookies = false
        configuration.httpCookieAcceptPolicy = .never
        // 서버가 꺼져 있거나 닿지 않을 때 끝없이 기다리지 않는다
        configuration.timeoutIntervalForRequest = 20
        session = URLSession(configuration: configuration)
    }

    public func send(_ request: URLRequest) async throws -> (Foundation.Data, HTTPURLResponse) {
        let (data, response) = try await session.data(for: request)
        guard let http = response as? HTTPURLResponse else { throw URLError(.badServerResponse) }
        return (data, http)
    }

    /// 파일을 조금씩 읽어 보낸다. 500MB 영상을 메모리에 올리지 않는다
    public func upload(_ request: URLRequest, fromFile file: URL, progress: @escaping @Sendable (Int64, Int64) -> Void)
        async throws -> (Foundation.Data, HTTPURLResponse)
    {
        let (data, response) = try await session.upload(
            for: request, fromFile: file, delegate: UploadProgressDelegate(progress: progress))
        guard let http = response as? HTTPURLResponse else { throw URLError(.badServerResponse) }
        return (data, http)
    }
}

/// URLSession이 본문을 보낼 때마다 알린다
private final class UploadProgressDelegate: NSObject, URLSessionTaskDelegate, Sendable {
    let progress: @Sendable (Int64, Int64) -> Void

    init(progress: @escaping @Sendable (Int64, Int64) -> Void) {
        self.progress = progress
    }

    func urlSession(
        _ session: URLSession, task: URLSessionTask, didSendBodyData bytesSent: Int64, totalBytesSent: Int64,
        totalBytesExpectedToSend: Int64
    ) {
        progress(totalBytesSent, totalBytesExpectedToSend)
    }
}

private struct ProblemDetail: Decodable {
    let detail: String?
}

extension JSONDecoder {
    /// 서버의 시간은 ISO 8601이다. 소수 초가 붙기도 하고 안 붙기도 한다
    static let api: JSONDecoder = {
        let decoder = JSONDecoder()
        decoder.dateDecodingStrategy = .custom { decoder in
            let text = try decoder.singleValueContainer().decode(String.self)
            if let date = parseISODate(text) { return date }
            throw DecodingError.dataCorrupted(.init(codingPath: decoder.codingPath, debugDescription: "날짜가 아님: \(text)"))
        }
        return decoder
    }()
}

func parseISODate(_ text: String) -> Date? {
    let withFraction = Date.ISO8601FormatStyle(includingFractionalSeconds: true)
    let plain = Date.ISO8601FormatStyle()
    return (try? withFraction.parse(text)) ?? (try? plain.parse(text))
}
