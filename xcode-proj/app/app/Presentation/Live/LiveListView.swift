import Controllers
import Domain
import SwiftUI

/// 라이브 탭. 지금 방송 중인 방송과 최근 끝난 방송을 카드로 보여 준다.
/// 상태와 불러오기는 LiveListController가 맡고, 이 View는 그리기만 한다
struct LiveListView: View {
    let dependencies: AppDependencies
    let session: SessionController
    @State private var controller: LiveListController

    init(dependencies: AppDependencies, session: SessionController) {
        self.dependencies = dependencies
        self.session = session
        _controller = State(initialValue: LiveListController(repository: dependencies.broadcasts))
    }

    var body: some View {
        NavigationStack {
            content
                .navigationTitle("라이브")
                .task { await controller.load() }
                .navigationDestination(for: LiveRoute.self) { route in
                    LiveWatchView(broadcastID: route.id, dependencies: dependencies, session: session)
                }
        }
    }

    @ViewBuilder private var content: some View {
        switch controller.phase {
        case .loading:
            ProgressView()
                .frame(maxWidth: .infinity, maxHeight: .infinity)
        case .failed(let message):
            ContentUnavailableView {
                Label("방송 목록을 불러오지 못했습니다", systemImage: "wifi.exclamationmark")
            } description: {
                Text(message)
            } actions: {
                Button("다시 시도") { Task { await controller.load() } }
                    .buttonStyle(.borderedProminent)
            }
        case .loaded(let board):
            LiveBoardView(board: board)
                .refreshable { await controller.load() }
        }
    }
}

/// 불러온 방송 목록. 카드 열 수는 화면 폭에 맞춘다 (접은 듀오는 1열, 펼친 듀오는 여러 열)
private struct LiveBoardView: View {
    let board: LiveBoard

    private let columns = [GridItem(.adaptive(minimum: 260), spacing: 16, alignment: .top)]

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 24) {
                if board.live.isEmpty {
                    NoLiveBroadcastView()
                } else {
                    BroadcastGrid(broadcasts: board.live, columns: columns)
                }

                if !board.recentlyEnded.isEmpty {
                    Text("종료된 방송")
                        .font(.title3.bold())
                        .foregroundStyle(.secondary)
                    BroadcastGrid(broadcasts: board.recentlyEnded, columns: columns)
                }
            }
            .padding()
        }
    }
}

private struct BroadcastGrid: View {
    let broadcasts: [Broadcast]
    let columns: [GridItem]

    var body: some View {
        LazyVGrid(columns: columns, spacing: 20) {
            ForEach(broadcasts) { broadcast in
                NavigationLink(value: LiveRoute(id: broadcast.id)) {
                    BroadcastCard(broadcast: broadcast)
                }
                .buttonStyle(.plain)
            }
        }
    }
}

private struct NoLiveBroadcastView: View {
    var body: some View {
        VStack(spacing: 16) {
            Text("지금 방송 중인 방송이 없습니다.")
                .foregroundStyle(.secondary)
        }
        .frame(maxWidth: .infinity)
        .padding(.vertical, 48)
    }
}

/// 라이브 시청 화면으로 가는 길
struct LiveRoute: Hashable {
    let id: String
}
