import AVFAudio
import Controllers
import SwiftUI

/// Duse Live iOS 앱. SwiftUI App이라 UIScene 수명주기를 쓴다 (iOS 27 SDK 요구)
@main
struct DuseLiveApp: App {
    private let dependencies = AppDependencies.live
    @State private var session = SessionController(repository: AppDependencies.live.auth)
    @Environment(\.scenePhase) private var scenePhase

    init() {
        // 동영상 소리를 무음 스위치와 상관없이 내고, 앱을 나가도(PiP, 잠금 화면) 이어 간다
        try? AVAudioSession.sharedInstance().setCategory(.playback, mode: .moviePlayback)
    }

    var body: some Scene {
        WindowGroup {
            RootTabView(dependencies: dependencies, session: session)
                .preferredColorScheme(.dark)
                // 앱을 켤 때 로그인 상태를 묻는다. 이 요청으로 CSRF 토큰 쿠키도 받는다
                .task { await session.refresh() }
        }
        // 브라우저에서 이메일을 인증하고 돌아오는 등 앱 밖에 다녀오면 다시 묻는다
        .onChange(of: scenePhase) { _, phase in
            if phase == .active, session.state != .checking {
                Task { await session.refresh() }
            }
        }
    }
}
