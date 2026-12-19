import Domain
import Foundation

/// 서버 API(`/api`)에 요청을 보내고 JSON을 읽는다.
/// 세션 쿠키 유지와 XSRF 헤더는 이슈 02에서 넣는다 (ADR-0003). 지금은 읽기 요청만 한다.
public struct APIClient: Sendable {
    /// 서버 주소. 예: https://live.duse.dev
    public let baseURL: URL
    private let session: URLSession

    public init(baseURL: URL, session: URLSession = .shared) {
        self.baseURL = baseURL
        self.session = session
    }

    /// `/api/...` 경로에 GET을 보내고 본문을 T로 읽는다
    func get<T: Decodable>(_ path: String, as type: T.Type = T.self) async throws(RepositoryError) -> T {
        var request = URLRequest(url: resolve(path)!)
        request.setValue("application/json", forHTTPHeaderField: "Accept")

        let data: Foundation.Data
        let response: URLResponse
        do {
            (data, response) = try await session.data(for: request)
        } catch {
            throw .unreachable
        }
        guard let http = response as? HTTPURLResponse else { throw .invalidResponse }
        guard (200..<300).contains(http.statusCode) else {
            throw Self.error(status: http.statusCode, body: data)
        }
        do {
            return try JSONDecoder.api.decode(T.self, from: data)
        } catch {
            throw .invalidResponse
        }
    }

    /// 서버가 주는 상대 주소(`/hls/...`, `/whip/...`, `/media/...`)를 서버 주소에 붙인다. 절대 주소는 그대로 둔다
    public func resolve(_ path: String) -> URL? {
        if path.hasPrefix("/") {
            return URL(string: path, relativeTo: baseURL)?.absoluteURL
        }
        return URL(string: path)
    }

    /// 서버 오류 본문은 ProblemDetail이다. 사용자에게 보일 문구는 detail에 있다
    static func error(status: Int, body: Foundation.Data) -> RepositoryError {
        if status == 401 { return .unauthorized }
        let detail = (try? JSONDecoder().decode(ProblemDetail.self, from: body))?.detail
        let message = detail?.trimmingCharacters(in: .whitespacesAndNewlines)
        return .server(status: status, message: message?.isEmpty == false ? message : nil)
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
