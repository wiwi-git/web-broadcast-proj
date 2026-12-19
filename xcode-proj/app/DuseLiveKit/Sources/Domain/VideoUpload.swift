import Foundation

/// 올릴 동영상. file은 앱이 읽을 수 있는 임시 파일이다 (사진 보관함·파일 앱에서 고른 것을 복사해 둔다)
public struct VideoUpload: Equatable, Sendable {
    public let file: URL
    public let fileName: String
    public let byteCount: Int64
    public let title: String
    public let description: String

    public init(file: URL, fileName: String, byteCount: Int64, title: String, description: String) {
        self.file = file
        self.fileName = fileName
        self.byteCount = byteCount
        self.title = title
        self.description = description
    }
}

/// 서버(application.properties, VideoUploadProperties)와 같은 업로드 제한 (.scratch/upload-limits/spec.md).
/// User별 총용량(2GB)과 디스크 여유는 서버만 안다. 넘으면 서버가 문구와 함께 거절한다
public enum UploadRules {
    public static let maxFileBytes: Int64 = 500 * 1024 * 1024
    public static let allowedExtensions = ["mp4", "mov", "mkv", "webm", "avi"]

    /// 서버로 보내기 전에 막을 수 있는 문제. 없으면 nil
    public static func problem(fileName: String, byteCount: Int64) -> String? {
        let ext = (fileName as NSString).pathExtension.lowercased()
        if !allowedExtensions.contains(ext) {
            return "지원하지 않는 형식입니다. (\(allowedExtensions.joined(separator: ", ")))"
        }
        if byteCount > maxFileBytes {
            return "파일은 500MB 이하여야 합니다."
        }
        return nil
    }
}

/// 동영상 올리기. progress는 보낸 비율(0~1)을 몇 번이고 알린다
public protocol VideoUploadRepository: Sendable {
    func upload(_ upload: VideoUpload, progress: @escaping @Sendable (Double) -> Void)
        async throws(RepositoryError) -> Video
}
