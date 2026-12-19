import Controllers
import Domain
import Foundation
import Testing

final class FakeUploads: VideoUploadRepository, @unchecked Sendable {
    var result: Result<Video, RepositoryError> = .success(
        Video(id: "v9", title: "여행", description: "", status: .processing,
              owner: UserSummary(id: "u1", nickname: "duse", channelName: "duse"), createdAt: .now))
    private(set) var sent: [VideoUpload] = []

    func upload(_ upload: VideoUpload, progress: @escaping @Sendable (Double) -> Void)
        async throws(RepositoryError) -> Video
    {
        sent.append(upload)
        progress(1)
        return try result.get()
    }
}

fileprivate final class NoAuth: AuthRepository, @unchecked Sendable {
    func currentMember() async throws(RepositoryError) -> Member? { nil }
    func logIn(email: String, password: String) async throws(RepositoryError) -> Member { throw .unauthorized }
    func signUp(_ form: SignUpForm) async throws(RepositoryError) -> Member { throw .unauthorized }
    func logOut() async throws(RepositoryError) {}
    func resendVerificationMail() async throws(RepositoryError) {}
    func changePassword(current: String, new: String) async throws(RepositoryError) {}
    func withdraw(password: String) async throws(RepositoryError) {}
}

@Suite struct UploadRulesTests {
    @Test func acceptsTheServersFormatsUpTo500MB() {
        #expect(UploadRules.problem(fileName: "clip.MOV", byteCount: 10) == nil)
        #expect(UploadRules.problem(fileName: "notes.txt", byteCount: 10)?.contains("지원하지 않는 형식") == true)
        #expect(UploadRules.problem(fileName: "noextension", byteCount: 10) != nil)
        #expect(UploadRules.problem(fileName: "big.mp4", byteCount: UploadRules.maxFileBytes + 1) == "파일은 500MB 이하여야 합니다.")
    }
}

@MainActor
@Suite struct UploadControllerTests {
    let uploads = FakeUploads()
    fileprivate let session = SessionController(repository: NoAuth())

    init() {
        session.signedIn(as: Member(id: "u1", email: "a@duse.dev", nickname: "duse", isEmailVerified: true))
    }

    func temporaryFile(_ name: String) throws -> PickedVideo {
        let url = FileManager.default.temporaryDirectory.appending(path: "\(UUID().uuidString)-\(name)")
        try Data("x".utf8).write(to: url)
        return PickedVideo(url: url, name: name, byteCount: 1)
    }

    @Test func uploadsAPickedVideoWithATrimmedTitleAndRemovesTheCopy() async throws {
        let controller = UploadController(repository: uploads, session: session)
        let picked = try temporaryFile("여행.mov")
        await controller.pick { picked }
        controller.title = "  여행  "
        #expect(controller.canUpload)
        await controller.upload()
        #expect(controller.uploadedVideoID == "v9")
        #expect(uploads.sent.first?.title == "여행")
        #expect(uploads.sent.first?.fileName == "여행.mov")
        #expect(!FileManager.default.fileExists(atPath: picked.url.path))
        #expect(controller.progress == nil)
    }

    @Test func blocksUnsupportedFilesBeforeSending() async throws {
        let controller = UploadController(repository: uploads, session: session)
        let picked = try temporaryFile("notes.txt")
        await controller.pick { picked }
        controller.title = "메모"
        #expect(controller.fileProblem != nil)
        #expect(controller.fileHint == controller.fileProblem)
        #expect(!controller.canUpload)
    }

    @Test func choosingAgainRemovesThePreviousCopy() async throws {
        let controller = UploadController(repository: uploads, session: session)
        let first = try temporaryFile("a.mp4")
        await controller.pick { first }
        let second = try temporaryFile("b.mp4")
        await controller.pick { second }
        #expect(controller.picked == second)
        #expect(!FileManager.default.fileExists(atPath: first.url.path))
    }

    @Test func cancellingThePickerKeepsTheCurrentFile() async throws {
        let controller = UploadController(repository: uploads, session: session)
        let picked = try temporaryFile("a.mp4")
        await controller.pick { picked }
        await controller.pick { nil }
        #expect(controller.picked == picked)
    }

    @Test func showsTheServerMessageAndKeepsTheFile() async throws {
        uploads.result = .failure(.server(status: 507, message: "서버 저장 공간이 부족합니다."))
        let controller = UploadController(repository: uploads, session: session)
        let picked = try temporaryFile("a.mp4")
        await controller.pick { picked }
        controller.title = "a"
        await controller.upload()
        #expect(controller.error == "서버 저장 공간이 부족합니다.")
        #expect(controller.picked == picked)
        #expect(controller.uploadedVideoID == nil)
    }

    @Test func showsTheEmptyHintWithFormatsAndLimit() {
        let controller = UploadController(repository: uploads, session: session)
        #expect(controller.fileHint == "mp4, mov, mkv, webm, avi · 최대 500MB")
    }
}
