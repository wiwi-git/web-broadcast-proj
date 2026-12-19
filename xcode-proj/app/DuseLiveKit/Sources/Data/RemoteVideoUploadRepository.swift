import Domain
import Foundation
import UniformTypeIdentifiers

/// POST /api/videos (multipart: file, title, description). 웹 api.ts의 uploadVideo, 앱 api/upload.rs와 같다
public struct RemoteVideoUploadRepository: VideoUploadRepository {
    private let client: APIClient

    public init(client: APIClient) {
        self.client = client
    }

    public func upload(_ upload: VideoUpload, progress: @escaping @Sendable (Double) -> Void)
        async throws(RepositoryError) -> Video
    {
        let multipart = MultipartBody()
        let ext = (upload.fileName as NSString).pathExtension
        let mimeType = UTType(filenameExtension: ext)?.preferredMIMEType ?? "application/octet-stream"
        let body: URL
        do {
            body = try multipart.write(
                fields: [("title", upload.title), ("description", upload.description)],
                fileField: "file", fileName: upload.fileName, mimeType: mimeType, file: upload.file)
        } catch {
            throw .server(status: 0, message: "영상 파일을 읽지 못했습니다.")
        }
        defer { try? FileManager.default.removeItem(at: body) }

        let data = try await client.upload("/api/videos", file: body, contentType: multipart.contentType) { sent, total in
            guard total > 0 else { return }
            progress(min(1, Double(sent) / Double(total)))
        }
        guard let dto = try? JSONDecoder.api.decode(VideoDTO.self, from: data) else { throw .invalidResponse }
        return dto.toEntity(client)
    }
}
