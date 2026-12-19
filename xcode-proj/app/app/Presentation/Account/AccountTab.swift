import Controllers
import SwiftUI

/// 네 번째 탭. 로그인하지 않았으면 로그인 화면, 했으면 내 계정 화면이다
struct AccountTab: View {
    let session: SessionController
    let links: WebLinks

    var body: some View {
        NavigationStack {
            switch session.state {
            case .checking:
                ProgressView()
            case .signedOut:
                LoginView(session: session, links: links)
            case .signedIn:
                AccountView(session: session, links: links)
            }
        }
    }
}

/// 앱 밖(기본 브라우저)에서 여는 웹 화면. 웹(web/)의 페이지다
struct WebLinks {
    let terms: URL
    let privacy: URL
    let forgotPassword: URL
    /// 계정 문제로 로그인할 수 없을 때 (config.rs의 CONTACT_EMAIL)
    let contactEmail = "contact@duse.dev"
}
