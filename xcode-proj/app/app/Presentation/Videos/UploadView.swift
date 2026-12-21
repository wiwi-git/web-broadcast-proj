import Controllers
import Domain
import PhotosUI
import SwiftUI
import UniformTypeIdentifiers

/// 동영상 업로드로 가는 길
struct UploadRoute: Hashable {}

/// 동영상 업로드. 사진 보관함이나 파일 앱에서 영상을 고르고 제목·설명을 적어 올린다.
/// 다 올리면 onUploaded로 새 동영상의 ID를 넘긴다(상세로 바꿔 연다)
struct UploadView: View {
    @State private var controller: UploadController
    @State private var photo: PhotosPickerItem?
    @State private var importsFile = false
    let onUploaded: (String) -> Void

    init(repository: any VideoUploadRepository, session: SessionController, onUploaded: @escaping (String) -> Void) {
        _controller = State(initialValue: UploadController(repository: repository, session: session))
        self.onUploaded = onUploaded
    }

    var body: some View {
        content
            .navigationTitle("동영상 업로드")
            .navigationBarTitleDisplayMode(.inline)
            .onDisappear { controller.leave() }
            .onChange(of: controller.uploadedVideoID) { _, id in
                if let id { onUploaded(id) }
            }
            .onChange(of: photo) { _, item in
                guard let item else { return }
                Task {
                    await controller.pick { try await Self.load(item) }
                    photo = nil
                }
            }
            .fileImporter(isPresented: $importsFile, allowedContentTypes: Self.fileTypes) { result in
                Task { await controller.pick { try Self.copy(try result.get()) } }
            }
            .onChange(of: controller.isUploading, initial: true) { _, uploading in
                // 큰 파일을 보내는 동안 화면이 꺼져 앱이 멈추지 않게 한다
                UIApplication.shared.isIdleTimerDisabled = uploading
            }
    }

    @ViewBuilder
    private var content: some View {
        switch controller.permission {
        case .signedOut:
            ContentUnavailableView(
                "로그인이 필요합니다", systemImage: "person.crop.circle",
                description: Text("동영상을 올리려면 로그인해 주세요. (로그인 탭)"))
        case .needsVerification:
            ContentUnavailableView(
                "이메일 인증이 필요합니다", systemImage: "envelope.badge",
                description: Text("동영상을 올리려면 이메일 인증을 마쳐 주세요. 인증 메일은 내 정보 탭에서 다시 보낼 수 있습니다."))
        case .allowed:
            form
        }
    }

    private var form: some View {
        Form {
            Section {
                if let picked = controller.picked {
                    Label(picked.name, systemImage: "film").lineLimit(1).truncationMode(.middle)
                }
                PhotosPicker(selection: $photo, matching: .videos, preferredItemEncoding: .current) {
                    Label("사진 보관함에서 고르기", systemImage: "photo.on.rectangle")
                }
                Button {
                    importsFile = true
                } label: {
                    Label("파일에서 고르기", systemImage: "folder")
                }
                if controller.isPreparing {
                    HStack {
                        ProgressView()
                        Text("영상을 불러오는 중…").foregroundStyle(.secondary)
                    }
                }
            } header: {
                Text("영상 파일")
            } footer: {
                Text(controller.fileHint).foregroundStyle(controller.fileProblem == nil ? Color.secondary : .red)
            }
            .disabled(controller.isUploading || controller.isPreparing)

            Section {
                AppTextField("동영상 제목", text: $controller.title)
            } header: {
                Text("제목")
            } footer: {
                counter(controller.title.count, VideoRules.titleMaxLength, error: controller.titleError)
            }
            .disabled(controller.isUploading)

            Section {
                AppTextField("동영상에 대한 설명", text: $controller.description, axis: .vertical)
                    .lineLimit(4...10)
            } header: {
                Text("설명 (선택)")
            } footer: {
                counter(controller.description.count, VideoRules.descriptionMaxLength, error: controller.descriptionError)
            }
            .disabled(controller.isUploading)

            Section {
                if let progress = controller.progress {
                    VStack(alignment: .leading, spacing: 8) {
                        ProgressView(value: progress)
                        Text(progress < 1 ? "업로드 중 \(Int(progress * 100))%" : "파일 확인 중…")
                            .font(.footnote).monospacedDigit().foregroundStyle(.secondary)
                    }
                } else {
                    Button {
                        Task { await controller.upload() }
                    } label: {
                        Text("업로드").frame(maxWidth: .infinity)
                    }
                    .disabled(!controller.canUpload)
                }
            } footer: {
                if let error = controller.error {
                    Text(error).foregroundStyle(.red)
                }
            }
        }
    }

    private func counter(_ count: Int, _ max: Int, error: String?) -> some View {
        Text(error ?? "\(count) / \(max)")
            .foregroundStyle(error == nil ? Color.secondary : .red)
            .monospacedDigit()
    }

    // MARK: 영상 가져오기

    /// 서버가 받는 형식(mp4, mov, mkv, webm, avi)
    private static let fileTypes: [UTType] =
        [.mpeg4Movie, .quickTimeMovie, .avi, .movie]
        + ["mkv", "webm"].compactMap { UTType(filenameExtension: $0) }

    private static func load(_ item: PhotosPickerItem) async throws -> PickedVideo? {
        try await item.loadTransferable(type: PickedMovie.self)?.video
    }

    /// 파일 앱에서 고른 파일은 앱 밖에 있어 잠깐 열어 임시 폴더로 복사한다
    private static func copy(_ url: URL) throws -> PickedVideo {
        let scoped = url.startAccessingSecurityScopedResource()
        defer { if scoped { url.stopAccessingSecurityScopedResource() } }
        return try PickedMovie.copyToTemporary(url).video
    }
}

/// 사진 보관함의 영상을 파일로 받는다. 받은 파일은 곧 사라지므로 임시 폴더로 복사해 둔다
private struct PickedMovie: Transferable {
    let video: PickedVideo

    static var transferRepresentation: some TransferRepresentation {
        FileRepresentation(importedContentType: .movie) { received in
            try copyToTemporary(received.file)
        }
    }

    static func copyToTemporary(_ source: URL) throws -> PickedMovie {
        let name = source.lastPathComponent
        let copy = FileManager.default.temporaryDirectory.appending(path: "\(UUID().uuidString)-\(name)")
        try FileManager.default.copyItem(at: source, to: copy)
        let size = try copy.resourceValues(forKeys: [.fileSizeKey]).fileSize ?? 0
        return PickedMovie(video: PickedVideo(url: copy, name: name, byteCount: Int64(size)))
    }
}
