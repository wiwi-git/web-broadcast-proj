import Controllers
import Domain
import SwiftUI

/// 내 정보 → 내 동영상. 변환 중·실패한 것까지 최신순으로 보여 준다 (실기기 확인 12-20: 올린 영상이 변환 중일 때 볼 곳이 없었다)
struct MyVideosView: View {
    @State private var controller: MyVideosController

    init(videos: any VideoRepository) {
        _controller = State(initialValue: MyVideosController(repository: videos))
    }

    var body: some View {
        Group {
            switch controller.phase {
            case .loading:
                ProgressView().frame(maxWidth: .infinity, maxHeight: .infinity)
            case .failed(let message):
                ContentUnavailableView {
                    Label(message, systemImage: "film")
                } actions: {
                    Button("다시 시도") { Task { await controller.load() } }
                }
            case .loaded(let videos) where videos.isEmpty:
                ContentUnavailableView(
                    "올린 동영상이 없습니다", systemImage: "film",
                    description: Text("동영상 탭의 올리기 버튼으로 올릴 수 있습니다."))
            case .loaded(let videos):
                List(videos) { video in
                    if video.status == .published {
                        NavigationLink(value: VideoRoute(id: video.id)) { MyVideoRow(video: video) }
                    } else {
                        MyVideoRow(video: video)
                    }
                }
                .refreshable { await controller.load() }
            }
        }
        .navigationTitle("내 동영상")
        .navigationBarTitleDisplayMode(.inline)
        .task { await controller.watch() }
    }
}

private struct MyVideoRow: View {
    let video: Video

    var body: some View {
        HStack(spacing: 12) {
            ZStack {
                Color(.secondarySystemBackground)
                if let thumbnail = video.thumbnailURL {
                    AsyncImage(url: thumbnail) { image in
                        image.resizable().scaledToFill()
                    } placeholder: {
                        Color.clear
                    }
                }
                if video.status == .processing {
                    ProgressView()
                }
            }
            .frame(width: 96, height: 54)
            .clipShape(.rect(cornerRadius: 6))

            VStack(alignment: .leading, spacing: 4) {
                Text(video.title).font(.subheadline.bold()).lineLimit(2)
                HStack(spacing: 6) {
                    status
                    Text(video.createdAt.formatted(date: .abbreviated, time: .shortened))
                        .foregroundStyle(.secondary)
                }
                .font(.caption)
            }
        }
        .accessibilityElement(children: .combine)
    }

    @ViewBuilder
    private var status: some View {
        switch video.status {
        case .processing:
            Text("변환 중").bold().foregroundStyle(.orange)
        case .failed:
            Text("변환 실패").bold().foregroundStyle(.red)
        case .published:
            Text("게시됨").foregroundStyle(.secondary)
        }
    }
}
