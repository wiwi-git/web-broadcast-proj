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
        // 방송·동영상·채널 화면은 신고·차단 환경과 함께 ModerationProvider가 만든다
        providesModeration(dependencies: dependencies, session: session)
    }
}

/// 공유 주소 (웹 화면). 앱이 없는 사람도 열 수 있다
extension WebLinks {
    func share(video id: String) -> URL { web.appending(path: "videos/\(id)") }
    /// 계정마다 하나인 라이브 주소 (/live/@닉네임)
    func share(live nickname: String) -> URL { web.appending(path: "live/@\(nickname)") }
    func share(channel nickname: String) -> URL { web.appending(path: "@\(nickname)") }
}
