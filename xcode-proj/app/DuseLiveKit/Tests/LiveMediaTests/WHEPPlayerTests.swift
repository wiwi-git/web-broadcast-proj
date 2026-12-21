import Domain
import Foundation
@testable import LiveMedia
import Testing

/// 가짜 미디어 서버. WHEP POST를 받으면 정해 둔 상태 코드로 답한다
private final class RejectingServer: URLProtocol, @unchecked Sendable {
    nonisolated(unsafe) static var requests: [URLRequest] = []

    override class func canInit(with request: URLRequest) -> Bool { true }
    override class func canonicalRequest(for request: URLRequest) -> URLRequest { request }
    override func startLoading() {
        Self.requests.append(request)
        let response = HTTPURLResponse(url: request.url!, statusCode: 404, httpVersion: nil, headerFields: nil)!
        client?.urlProtocol(self, didReceive: response, cacheStoragePolicy: .notAllowed)
        client?.urlProtocol(self, didLoad: Data())
        client?.urlProtocolDidFinishLoading(self)
    }
    override func stopLoading() {}
}

@MainActor
@Suite(.serialized) struct WHEPPlayerTests {
    /// 방송 직후처럼 미디어 서버에 스트림이 없으면(404) 다시 붙는 상태로 간다. SDP는 받기 전용 offer다
    @Test func retriesWhenTheServerHasNoStreamYet() async throws {
        let configuration = URLSessionConfiguration.ephemeral
        configuration.protocolClasses = [RejectingServer.self]
        let player = WHEPPlayer(session: URLSession(configuration: configuration))
        var states: [LivePlaybackState] = []
        player.onStateChange = { states.append($0) }

        player.play(URL(string: "https://live.duse.dev/whip/live/b1/whep")!)
        for _ in 0..<100 where !states.contains(.reconnecting) {
            try await Task.sleep(for: .milliseconds(50))
        }
        player.stop()

        #expect(states.first == .connecting)
        #expect(states.contains(.reconnecting))
        let request = try #require(RejectingServer.requests.first)
        #expect(request.httpMethod == "POST")
        #expect(request.value(forHTTPHeaderField: "Content-Type") == "application/sdp")
        let sdp = String(data: request.httpBody ?? request.bodyStreamData, encoding: .utf8) ?? ""
        #expect(sdp.contains("a=recvonly"))
        #expect(sdp.contains("m=video") && sdp.contains("m=audio"))
    }
}

private extension URLRequest {
    /// URLProtocol은 본문을 스트림으로 넘긴다
    var bodyStreamData: Data {
        guard let stream = httpBodyStream else { return Data() }
        stream.open()
        defer { stream.close() }
        var data = Data()
        var buffer = [UInt8](repeating: 0, count: 4096)
        while stream.hasBytesAvailable {
            let count = stream.read(&buffer, maxLength: buffer.count)
            if count <= 0 { break }
            data.append(buffer, count: count)
        }
        return data
    }
}
