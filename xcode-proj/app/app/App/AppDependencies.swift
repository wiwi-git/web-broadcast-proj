import Controllers
import Data
import Domain
import Foundation
import LiveMedia

/// Data 층의 구현을 만들어 Controller에 넘긴다. 앱에서 Data를 import하는 곳은 여기뿐이다
@MainActor
final class AppDependencies {
    let broadcasts: any BroadcastRepository
    let videos: any VideoRepository
    let comments: any CommentRepository
    let auth: any AuthRepository
    let broadcasting: any BroadcastingRepository
    let uploads: any VideoUploadRepository
    let channels: any ChannelRepository
    let moderation: any ModerationRepository
    let push: any PushRepository
    let links: WebLinks
    /// 송출기는 앱에 하나다. 방송 중에 다른 탭을 봐도 송출이 이어진다
    let publisher = WHIPPublisher()

    init(
        broadcasts: any BroadcastRepository, videos: any VideoRepository, comments: any CommentRepository,
        auth: any AuthRepository, broadcasting: any BroadcastingRepository,
        uploads: any VideoUploadRepository, channels: any ChannelRepository, moderation: any ModerationRepository,
        push: any PushRepository, links: WebLinks
    ) {
        self.broadcasts = broadcasts
        self.videos = videos
        self.comments = comments
        self.auth = auth
        self.broadcasting = broadcasting
        self.uploads = uploads
        self.channels = channels
        self.moderation = moderation
        self.push = push
        self.links = links
    }

    /// 라이브 시청 화면마다 새 재생기를 만든다 (WebRTC WHEP, ADR-0006)
    func makeLivePlayer() -> WHEPPlayer {
        WHEPPlayer()
    }

    func makeBroadcastController(session: SessionController) -> BroadcastController {
        BroadcastController(broadcasting: broadcasting, broadcasts: broadcasts, publisher: publisher, session: session)
    }

    /// 빌드 설정의 서버(Debug는 로컬, Release는 운영, Config/Info.plist)에 붙는다.
    /// 로그인 쿠키는 키체인에 서버별로 둔다. 로컬 서버와 운영 서버의 로그인이 섞이지 않게 한다
    static let live: AppDependencies = {
        let config = ServerConfig(infoDictionary: Bundle.main.infoDictionary)
        let cookies = CookieJar(vault: KeychainCookieVault(account: config.apiOrigin.absoluteString))
        let client = APIClient(config: config, cookies: cookies)
        let web = config.webOrigin
        return AppDependencies(
            broadcasts: RemoteBroadcastRepository(client: client),
            videos: RemoteVideoRepository(client: client),
            comments: RemoteCommentRepository(client: client),
            auth: RemoteAuthRepository(client: client),
            broadcasting: RemoteBroadcastingRepository(client: client),
            uploads: RemoteVideoUploadRepository(client: client),
            channels: RemoteChannelRepository(client: client),
            moderation: RemoteModerationRepository(client: client),
            push: RemotePushRepository(client: client),
            links: WebLinks(
                web: web,
                terms: web.appending(path: "terms"),
                privacy: web.appending(path: "privacy"),
                forgotPassword: web.appending(path: "forgot-password")
            )
        )
    }()
}

/// 백그라운드 업로드(BackgroundUploader)의 앱 쪽 입구. Data를 import하는 곳이 여기뿐이라 AppDelegate가 이걸 부른다
enum BackgroundUploads {
    static let identifier = BackgroundUploader.identifier

    /// iOS가 "앱이 꺼진 사이 업로드가 끝났다"고 앱을 깨웠을 때. 남은 알림을 다 받으면 completion을 부른다
    static func handleEvents(completion: @escaping @Sendable () -> Void) {
        BackgroundUploader.shared.handleEvents(completion: completion)
    }
}
