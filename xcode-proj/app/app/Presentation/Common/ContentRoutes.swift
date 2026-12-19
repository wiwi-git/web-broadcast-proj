import Controllers
import SwiftUI

/// 채널로 가는 길. nickname은 바뀌지 않으므로 주소로 쓴다
struct ChannelRoute: Hashable {
    let nickname: String
}

extension View {
    /// 어느 탭에서든 방송·동영상·채널을 열 수 있게 한다. 탭의 NavigationStack 루트에 한 번 붙인다.
    /// 신고·차단도 함께 붙인다
    func contentDestinations(dependencies: AppDependencies, session: SessionController) -> some View {
        navigationDestination(for: LiveRoute.self) { route in
            LiveWatchView(broadcastID: route.id, dependencies: dependencies, session: session)
        }
        .navigationDestination(for: VideoRoute.self) { route in
            VideoDetailView(videoID: route.id, dependencies: dependencies, session: session)
        }
        .navigationDestination(for: ChannelRoute.self) { route in
            ChannelView(nickname: route.nickname, dependencies: dependencies, session: session)
        }
        .providesModeration(dependencies: dependencies, session: session)
    }
}

/// 공유 주소 (웹 화면). 앱이 없는 사람도 열 수 있다
extension WebLinks {
    func share(video id: String) -> URL { web.appending(path: "videos/\(id)") }
    func share(broadcast id: String) -> URL { web.appending(path: "live/\(id)") }
    func share(channel nickname: String) -> URL { web.appending(path: "@\(nickname)") }
}
