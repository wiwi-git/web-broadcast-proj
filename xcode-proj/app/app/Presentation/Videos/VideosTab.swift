import Controllers
import Domain
import SwiftUI

/// 두 번째 탭. 목록에서 동영상을 누르면 같은 스택에 상세가 열린다
struct VideosTab: View {
    let dependencies: AppDependencies
    let session: SessionController

    @State private var path = NavigationPath()
    /// 업로드한 뒤 목록을 다시 읽게 한다
    @State private var listVersion = 0

    var body: some View {
        NavigationStack(path: $path) {
            VideoListView(repository: dependencies.videos, session: session)
                .id(listVersion)
                .toolbar {
                    if session.member != nil {
                        ToolbarItem(placement: .primaryAction) {
                            NavigationLink(value: UploadRoute()) {
                                Label("업로드", systemImage: "square.and.arrow.up")
                            }
                        }
                    }
                }
                .contentDestinations(dependencies: dependencies, session: session)
                .navigationDestination(for: UploadRoute.self) { _ in
                    UploadView(repository: dependencies.uploads, session: session) { id in
                        // 업로드 화면을 새 동영상의 상세로 바꾼다. 변환이 끝날 때까지 상세가 기다린다
                        path.removeLast()
                        path.append(VideoRoute(id: id))
                        listVersion += 1
                    }
                }
        }
    }
}

/// 동영상 상세로 가는 길
struct VideoRoute: Hashable {
    let id: String
}

struct VideoListView: View {
    @State private var controller: VideoListController
    let session: SessionController

    init(repository: any VideoRepository, session: SessionController) {
        _controller = State(initialValue: VideoListController(repository: repository))
        self.session = session
    }

    var body: some View {
        content
            .navigationTitle("동영상")
            .task { if case .loading = controller.phase { await controller.load() } }
            .refreshable { await controller.load() }
            // 차단·해제하면 그 회원의 동영상을 빼거나 되돌린다
            .onChange(of: session.blocksVersion) { Task { await controller.load() } }
    }

    @ViewBuilder
    private var content: some View {
        switch controller.phase {
        case .loading:
            ProgressView().frame(maxWidth: .infinity, maxHeight: .infinity)
        case .failed(let message):
            ContentUnavailableView {
                Label("동영상을 불러오지 못했습니다", systemImage: "wifi.exclamationmark")
            } description: {
                Text(message)
            } actions: {
                Button("다시 시도") { Task { await controller.load() } }
            }
        case .loaded(let page) where page.items.isEmpty && page.page == 0:
            ContentUnavailableView("아직 공개된 동영상이 없습니다.", systemImage: "play.rectangle")
        case .loaded(let page):
            ScrollView {
                LazyVGrid(columns: [GridItem(.adaptive(minimum: 260), spacing: 16)], spacing: 20) {
                    ForEach(page.items) { video in
                        NavigationLink(value: VideoRoute(id: video.id)) {
                            VideoCard(video: video)
                        }
                        .buttonStyle(.plain)
                    }
                }
                .padding()
                if page.totalPages > 1 {
                    pager(page)
                }
            }
        }
    }

    private func pager(_ page: VideoPage) -> some View {
        HStack(spacing: 24) {
            Button("이전") { Task { await controller.load(page: page.page - 1) } }
                .disabled(!page.hasPrevious)
            Text("\(page.page + 1) / \(page.totalPages)")
                .monospacedDigit()
                .foregroundStyle(.secondary)
            Button("다음") { Task { await controller.load(page: page.page + 1) } }
                .disabled(!page.hasNext)
        }
        .buttonStyle(.bordered)
        .padding(.bottom)
    }
}

/// 목록의 동영상 한 칸: 썸네일, 길이, 제목, 올린 사람과 날짜
struct VideoCard: View {
    let video: Video

    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            Color.secondary.opacity(0.15)
                .aspectRatio(16 / 9, contentMode: .fit)
                .overlay {
                    AsyncImage(url: video.thumbnailURL) { image in
                        image.resizable().scaledToFill()
                    } placeholder: {
                        Image(systemName: video.status == .published ? "play.rectangle" : "hourglass")
                            .font(.largeTitle)
                            .foregroundStyle(.secondary)
                    }
                }
                .overlay(alignment: .bottomTrailing) {
                    if let duration = video.duration {
                        Text(TimeText.duration(duration))
                            .font(.caption.monospacedDigit().bold())
                            .padding(.horizontal, 6)
                            .padding(.vertical, 2)
                            .background(.black.opacity(0.75), in: .rect(cornerRadius: 4))
                            .padding(6)
                    }
                }
                .clipShape(.rect(cornerRadius: 10))

            Text(video.title)
                .font(.headline)
                .lineLimit(2)
            Text("\(video.owner.nickname) · \(video.createdAt.formatted(date: .abbreviated, time: .omitted))")
                .font(.subheadline)
                .foregroundStyle(.secondary)
        }
        .contentShape(.rect)
    }
}
