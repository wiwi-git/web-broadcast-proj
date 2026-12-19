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

    /// 운영 서버. 로컬 서버와 빌드 설정별 주소는 이슈 02에서 정한다
    static let live: AppDependencies = {
        let client = APIClient(baseURL: URL(string: "https://live.duse.dev")!)
        return AppDependencies(broadcasts: RemoteBroadcastRepository(client: client))
    }()
}
