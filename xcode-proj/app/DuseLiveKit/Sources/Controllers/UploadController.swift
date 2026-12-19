import Domain
import Foundation
import Observation

/// 화면이 고른 영상. url은 앱이 지울 수 있는 임시 복사본이다
public struct PickedVideo: Equatable, Sendable {
    public let url: URL
    public let name: String
    public let byteCount: Int64

    public init(url: URL, name: String, byteCount: Int64) {
        self.url = url
        self.name = name
        self.byteCount = byteCount
    }
}

/// 동영상 업로드 화면: 영상 고르기 → 제목·설명 → 보내기(진행률) → 다 올리면 상세로.
/// 형식·크기는 보내기 전에 막고, 사용자별 총용량과 서버 디스크는 서버의 문구를 그대로 보인다 (.scratch/upload-limits)
@MainActor
@Observable
public final class UploadController {
    public private(set) var picked: PickedVideo?
    /// 사진 보관함·파일 앱에서 영상을 복사하는 중
    public private(set) var isPreparing = false
    public var title = ""
    public var description = ""
    /// 보내는 중일 때만 있다. 0~1. 1이면 서버가 파일을 확인하는 중이다
    public private(set) var progress: Double?
    public private(set) var error: String?
    /// 다 올린 동영상. 화면이 상세로 넘어간다
    public private(set) var uploadedVideoID: String?

    @ObservationIgnored private let repository: any VideoUploadRepository
    @ObservationIgnored private let session: SessionController

    public init(repository: any VideoUploadRepository, session: SessionController) {
        self.repository = repository
        self.session = session
    }

    public var permission: WritePermission { session.writePermission }
    public var isUploading: Bool { progress != nil }

    /// 고른 파일의 문제(형식, 500MB). 없으면 nil
    public var fileProblem: String? {
        picked.flatMap { UploadRules.problem(fileName: $0.name, byteCount: $0.byteCount) }
    }

    /// 파일 칸 아래 안내: 문제, 고른 파일 크기, 또는 형식과 최대 크기
    public var fileHint: String {
        if let fileProblem { return fileProblem }
        if let picked { return ByteText.text(picked.byteCount) }
        return "\(UploadRules.allowedExtensions.joined(separator: ", ")) · 최대 500MB"
    }

    public var titleError: String? {
        title.count > VideoRules.titleMaxLength ? "제목은 \(VideoRules.titleMaxLength)자까지 쓸 수 있습니다." : nil
    }

    public var descriptionError: String? {
        description.count > VideoRules.descriptionMaxLength
            ? "설명은 \(VideoRules.descriptionMaxLength)자까지 쓸 수 있습니다." : nil
    }

    public var canUpload: Bool {
        picked != nil && fileProblem == nil && !isPreparing && !isUploading && permission == .allowed
            && !title.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
            && titleError == nil && descriptionError == nil
    }

    /// 화면이 고른 영상을 임시 파일로 가져온다. nil이면(고르기를 취소) 그대로 둔다
    public func pick(using load: () async throws -> PickedVideo?) async {
        guard !isUploading else { return }
        isPreparing = true
        error = nil
        defer { isPreparing = false }
        do {
            guard let video = try await load() else { return }
            discardPicked()
            picked = video
        } catch {
            self.error = "영상을 불러오지 못했습니다. 다시 골라 주세요."
        }
    }

    public func upload() async {
        guard canUpload, let picked else { return }
        error = nil
        progress = 0
        let upload = VideoUpload(
            file: picked.url, fileName: picked.name, byteCount: picked.byteCount,
            title: title.trimmingCharacters(in: .whitespacesAndNewlines), description: description)
        do {
            let video = try await repository.upload(upload) { [weak self] fraction in
                Task { @MainActor in
                    guard let self, let current = self.progress else { return }
                    self.progress = max(current, fraction)
                }
            }
            progress = nil
            discardPicked()
            uploadedVideoID = video.id
        } catch {
            progress = nil
            self.error = session.message(for: error)
        }
    }

    /// 화면을 떠날 때 임시 복사본을 지운다
    public func leave() {
        guard !isUploading else { return }
        discardPicked()
    }

    private func discardPicked() {
        if let picked { try? FileManager.default.removeItem(at: picked.url) }
        picked = nil
    }
}

/// 파일 크기 문구 (예: 12.3MB)
public enum ByteText {
    public static func text(_ bytes: Int64) -> String {
        ByteCountFormatter.string(fromByteCount: bytes, countStyle: .file)
    }
}
