import Controllers
import SwiftUI

/// 네 번째 탭. 로그인하지 않았으면 로그인 화면, 했으면 내 계정 화면이다
struct AccountTab: View {
    let dependencies: AppDependencies
    let session: SessionController
    @State private var path = NavigationPath()

    var body: some View {
        NavigationStack(path: $path) {
            Group {
                switch session.state {
                case .checking:
                    ProgressView()
                case .signedOut:
                    LoginView(session: session, links: dependencies.links)
                case .signedIn:
                    AccountView(session: session, links: dependencies.links)
                }
            }
            .contentDestinations(dependencies: dependencies, session: session)
            .navigationDestination(for: BlockedUsersRoute.self) { _ in
                BlockedUsersView(moderation: dependencies.moderation, session: session)
            }
            .navigationDestination(for: FollowedChannelsRoute.self) { _ in
                FollowedChannelsView(channels: dependencies.channels, session: session)
            }
        }
        // 로그아웃·탈퇴로 로그인이 풀리면 열어 둔 하위 화면(회원 탈퇴 등)을 닫고 로그인 화면으로 돌아간다
        .onChange(of: session.member == nil) { _, signedOut in
            if signedOut { path = NavigationPath() }
        }
    }
}

/// 내 정보 → 차단한 회원
struct BlockedUsersRoute: Hashable {}

/// 내 정보 → 팔로우한 채널
struct FollowedChannelsRoute: Hashable {}

/// 앱 밖(기본 브라우저)에서 여는 웹 화면. 웹(web/)의 페이지다
struct WebLinks {
    /// 웹 화면의 주소 (공유 링크)
    let web: URL
    let terms: URL
    let privacy: URL
    let forgotPassword: URL
    /// 계정 문제로 로그인할 수 없을 때 (config.rs의 CONTACT_EMAIL)
    let contactEmail = "contact@duse.dev"
}
