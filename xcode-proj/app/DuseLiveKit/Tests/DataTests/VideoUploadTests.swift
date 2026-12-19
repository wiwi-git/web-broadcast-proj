@testable import Data
import Domain
import Foundation
import Testing

/// CSRF 토큰을 주고, 업로드 요청의 헤더와 본문을 적어 둔다
final class UploadServer: HTTPTransport, @unchecked Sendable {
    private let lock = NSLock()
    private(set) var uploads: [(URLRequest, String)] = []
    var status = 201

    func send(_ request: URLRequest) async throws -> (Foundation.Data, HTTPURLResponse) {
        let response = HTTPURLResponse(
            url: request.url!, statusCode: 200, httpVersion: "HTTP/1.1",
            headerFields: ["Set-Cookie": "XSRF-TOKEN=t1; Path=/"])!
        return (Foundation.Data(#"{"user":null}"#.utf8), response)
    }

    func upload(_ request: URLRequest, fromFile file: URL, progress: @escaping @Sendable (Int64, Int64) -> Void)
        async throws -> (Foundation.Data, HTTPURLResponse)
    {
        let body = try Foundation.Data(contentsOf: file)
        lock.withLock { uploads.append((request, String(decoding: body, as: UTF8.self))) }
        progress(Int64(body.count) / 2, Int64(body.count))
        progress(Int64(body.count), Int64(body.count))
        let response = HTTPURLResponse(url: request.url!, statusCode: status, httpVersion: "HTTP/1.1", headerFields: [:])!
        let json = status == 201 ? """
            {"id":"v9","title":"여행","description":"설명","status":"PROCESSING",
            "owner":{"id":"u1","nickname":"duse","channelName":"duse"},"durationSeconds":null,
            "createdAt":"2026-12-19T09:00:00Z","playbackUrl":null,"thumbnailUrl":null}
            """ : #"{"detail":"올린 동영상이 2GB를 넘어 더 올릴 수 없습니다."}"#
        return (Foundation.Data(json.utf8), response)
    }
}

final class Fractions: @unchecked Sendable {
    private let lock = NSLock()
    private(set) var values: [Double] = []
    func add(_ value: Double) { lock.withLock { values.append(value) } }
}

@Suite struct VideoUploadTests {
    let server = UploadServer()
    var repository: RemoteVideoUploadRepository {
        RemoteVideoUploadRepository(
            client: APIClient(config: .production, cookies: CookieJar(vault: InMemoryCookieVault()), transport: server))
    }

    func movie() throws -> URL {
        let url = FileManager.default.temporaryDirectory.appending(path: "\(UUID().uuidString).mov")
        try Foundation.Data("MOVIE-BYTES".utf8).write(to: url)
        return url
    }

    @Test func sendsTitleDescriptionAndFileAsMultipartWithTheCSRFToken() async throws {
        let file = try movie()
        let fractions = Fractions()
        let video = try await repository.upload(
            VideoUpload(file: file, fileName: "여행.mov", byteCount: 11, title: "여행", description: "설명"),
            progress: fractions.add)

        #expect(video.id == "v9")
        #expect(video.status == .processing)
        #expect(fractions.values == [0.5, 1])
        let (request, body) = try #require(server.uploads.first)
        #expect(request.url?.path == "/api/videos")
        #expect(request.httpMethod == "POST")
        #expect(request.value(forHTTPHeaderField: "X-XSRF-TOKEN") == "t1")
        let contentType = try #require(request.value(forHTTPHeaderField: "Content-Type"))
        let boundary = try #require(contentType.components(separatedBy: "boundary=").last)
        #expect(contentType.hasPrefix("multipart/form-data"))
        #expect(body.contains("--\(boundary)\r\nContent-Disposition: form-data; name=\"title\"\r\n\r\n여행\r\n"))
        #expect(body.contains("name=\"description\"\r\n\r\n설명\r\n"))
        #expect(body.contains("name=\"file\"; filename=\"여행.mov\"\r\nContent-Type: video/quicktime\r\n\r\nMOVIE-BYTES\r\n"))
        #expect(body.hasSuffix("--\(boundary)--\r\n"))
    }

    @Test func showsTheServersLimitMessage() async throws {
        server.status = 413
        let file = try movie()
        await #expect(throws: RepositoryError.server(status: 413, message: "올린 동영상이 2GB를 넘어 더 올릴 수 없습니다.")) {
            _ = try await repository.upload(
                VideoUpload(file: file, fileName: "a.mov", byteCount: 11, title: "a", description: ""), progress: { _ in })
        }
    }
}
