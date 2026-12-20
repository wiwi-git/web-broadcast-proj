import AVKit
import Controllers
import Domain
import SwiftUI

/// 동영상 상세: 플레이어, 화질, 제목과 설명, 올린 사람의 수정·삭제, 공유·신고·차단, 댓글
struct VideoDetailView: View {
    @State private var controller: VideoDetailController
    @State private var comments: VideoCommentsController
    @State private var player = AVPlayer()
    @State private var confirmsDelete = false
    @Environment(\.dismiss) private var dismiss
    private let links: WebLinks

    init(videoID: String, dependencies: AppDependencies, session: SessionController) {
        _controller = State(initialValue: VideoDetailController(
            videoID: videoID, repository: dependencies.videos, session: session))
        _comments = State(initialValue: VideoCommentsController(
            videoID: videoID, repository: dependencies.comments, session: session))
        links = dependencies.links
    }

    var body: some View {
        Group {
            switch controller.phase {
            case .loading:
                ProgressView().frame(maxWidth: .infinity, maxHeight: .infinity)
            case .failed(let message):
                ContentUnavailableView {
                    Label(message, systemImage: "play.slash")
                } actions: {
                    Button("다시 시도") { Task { await controller.load() } }
                }
            case .loaded(let video):
                detail(video)
            }
        }
        .navigationBarTitleDisplayMode(.inline)
        // 목록을 아래로 끌면 키보드가 따라 내려간다
        .scrollDismissesKeyboard(.interactively)
        .toolbar {
            if let video = controller.video {
                ToolbarItem(placement: .primaryAction) {
                    Menu {
                        ShareLink(item: links.share(video: video.id)) {
                            Label("공유", systemImage: "square.and.arrow.up")
                        }
                        // 차단하면 그 회원의 동영상이 보이지 않으므로 상세를 닫는다
                        ModerationButtons(target: .video(id: video.id), owner: video.owner) { dismiss() }
                    } label: {
                        // 공유 아이콘이면 신고·차단이 그 안에 있는 줄 모른다 (실기기 확인 12-20)
                        Image(systemName: "ellipsis.circle")
                    }
                    .accessibilityLabel("더보기: 공유·신고·차단")
                }
            }
        }
        .task {
            await controller.load()
            await controller.waitWhileProcessing()
        }
        .onChange(of: controller.video?.playbackURL, initial: true) { _, url in
            guard let url, (player.currentItem?.asset as? AVURLAsset)?.url != url else { return }
            let item = AVPlayerItem(url: url)
            item.limit(to: controller.selectedQuality)
            player.replaceCurrentItem(with: item)
        }
        .onChange(of: controller.selectedQuality) { _, quality in
            player.currentItem?.limit(to: quality)
        }
        .onChange(of: controller.isDeleted) { _, deleted in
            if deleted { dismiss() }
        }
        .onDisappear { player.pause() }
        .sheet(isPresented: $controller.isEditing) {
            VideoEditSheet(controller: controller)
        }
    }

    private func detail(_ video: Video) -> some View {
        GeometryReader { proxy in
            ScrollView {
                VStack(alignment: .leading, spacing: 16) {
                    // 플레이어는 16:9로 그리되, 화면 높이의 65%를 넘지 않는다.
                    // 듀오를 펼쳐 가로가 넓어져도 플레이어가 화면을 다 차지해 탭 바·제목을 가리지 않게 한다
                    playerArea(video)
                        .frame(maxWidth: .infinity)
                        .frame(height: min(proxy.size.width * 9 / 16, proxy.size.height * 0.65))
                        .background(.black)

                    VStack(alignment: .leading, spacing: 12) {
                        header(video)
                        if let description = video.description {
                            Text(description)
                                .font(.body)
                                .textSelection(.enabled)
                        }
                        Divider()
                        VideoCommentsView(controller: comments)
                    }
                    .padding(.horizontal)
                }
                .padding(.bottom)
            }
        }
    }

    @ViewBuilder
    private func playerArea(_ video: Video) -> some View {
        switch video.status {
        case .published:
            VideoPlayerView(player: player)
        case .processing:
            VStack(spacing: 8) {
                ProgressView()
                Text("동영상을 처리하고 있습니다.")
                Text("처리가 끝나면 자동으로 재생할 수 있게 됩니다.")
                    .font(.subheadline)
                    .foregroundStyle(.secondary)
            }
        case .failed:
            Text("동영상 처리에 실패했습니다.")
                .foregroundStyle(.red)
        }
    }

    private func header(_ video: Video) -> some View {
        VStack(alignment: .leading, spacing: 6) {
            HStack(alignment: .firstTextBaseline) {
                Text(video.title)
                    .font(.title2.bold())
                    .frame(maxWidth: .infinity, alignment: .leading)
                if !controller.qualities.isEmpty {
                    qualityMenu
                }
                if controller.isOwner {
                    ownerMenu
                }
            }
            HStack(spacing: 0) {
                NavigationLink(value: ChannelRoute(nickname: video.owner.nickname)) {
                    Text(video.owner.channelName).bold()
                }
                Text(" · " + meta(video))
            }
            .font(.subheadline)
            .foregroundStyle(.secondary)
            if let message = controller.deleteError {
                Text(message).font(.subheadline).foregroundStyle(.red)
            }
        }
    }

    private func meta(_ video: Video) -> String {
        var parts = [video.createdAt.formatted(date: .abbreviated, time: .shortened)]
        if let duration = video.duration { parts.append(TimeText.duration(duration)) }
        return parts.joined(separator: " · ")
    }

    private var qualityMenu: some View {
        Menu {
            Picker("화질", selection: $controller.selectedQuality) {
                Text("자동").tag(VideoQuality?.none)
                ForEach(controller.qualities, id: \.self) { quality in
                    Text(quality.label).tag(VideoQuality?.some(quality))
                }
            }
        } label: {
            Label(controller.selectedQuality?.label ?? "자동", systemImage: "gearshape")
                .font(.subheadline)
        }
        .accessibilityLabel("화질")
    }

    private var ownerMenu: some View {
        Menu {
            Button("수정", systemImage: "pencil") { controller.startEditing() }
            Button("삭제", systemImage: "trash", role: .destructive) { confirmsDelete = true }
        } label: {
            Image(systemName: "ellipsis.circle")
                .font(.title3)
        }
        .accessibilityLabel("동영상 관리")
        .disabled(controller.isDeleting)
        .confirmationDialog(
            "동영상을 삭제할까요? 댓글도 함께 삭제되며 되돌릴 수 없습니다.", isPresented: $confirmsDelete,
            titleVisibility: .visible
        ) {
            Button("삭제", role: .destructive) { Task { await controller.delete() } }
        }
    }
}

/// 올린 사람이 제목과 설명을 고친다
private struct VideoEditSheet: View {
    @Bindable var controller: VideoDetailController
    @Environment(\.dismiss) private var dismiss

    var body: some View {
        NavigationStack {
            Form {
                Section {
                    AppTextField("제목", text: $controller.draftTitle)
                } header: {
                    Text("제목")
                } footer: {
                    if let error = controller.titleError { Text(error).foregroundStyle(.red) }
                }
                Section {
                    AppTextField("설명", text: $controller.draftDescription, axis: .vertical)
                        .lineLimit(4...12)
                } header: {
                    Text("설명")
                } footer: {
                    if let error = controller.descriptionError ?? controller.editError {
                        Text(error).foregroundStyle(.red)
                    }
                }
            }
            .navigationTitle("동영상 수정")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("취소") { dismiss() }
                }
                ToolbarItem(placement: .confirmationAction) {
                    Button(controller.isSaving ? "저장 중…" : "저장") { Task { await controller.save() } }
                        .disabled(!controller.canSave)
                }
            }
        }
    }
}
