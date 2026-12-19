import Data
import Domain
import Foundation

/// Data 층의 구현을 만들어 Controller에 넘긴다. 앱에서 Data를 import하는 곳은 여기뿐이다
@MainActor
final class AppDependencies {
    let broadcasts: any BroadcastRepository

    init(broadcasts: any BroadcastRepository) {
        self.broadcasts = broadcasts
    }

    /// 빌드 설정의 서버(Debug는 로컬, Release는 운영, Config/Info.plist)에 붙는다.
    /// 로그인 쿠키는 키체인에 서버별로 둔다. 로컬 서버와 운영 서버의 로그인이 섞이지 않게 한다
    static let live: AppDependencies = {
        let config = ServerConfig(infoDictionary: Bundle.main.infoDictionary)
        let cookies = CookieJar(vault: KeychainCookieVault(account: config.apiOrigin.absoluteString))
        let client = APIClient(config: config, cookies: cookies)
        return AppDependencies(broadcasts: RemoteBroadcastRepository(client: client))
    }()
}
