import AVFAudio
import Controllers
import Domain
import SwiftUI

/// Duse Live iOS 앱. SwiftUI App이라 UIScene 수명주기를 쓴다 (iOS 27 SDK 요구)
@main
struct DuseLiveApp: App {
    @UIApplicationDelegateAdaptor(AppDelegate.self) private var appDelegate
    private let model = AppModel.shared
    @Environment(\.scenePhase) private var scenePhase

    init() {
        // 동영상 소리를 무음 스위치와 상관없이 내고, 앱을 나가도(PiP, 잠금 화면) 이어 간다
        try? AVAudioSession.sharedInstance().setCategory(.playback, mode: .moviePlayback)
    }

    var body: some Scene {
        WindowGroup {
            RootTabView(dependencies: model.dependencies, session: model.session, push: model.push, router: model.router)
                .preferredColorScheme(.dark)
                // 앱을 켤 때 로그인 상태를 묻는다. 이 요청으로 CSRF 토큰 쿠키도 받는다
                .task {
                    await model.session.refresh()
                    await model.push.start()
                }
                // 로그인한 회원이 바뀌면 이 기기의 알림 등록을 그 회원으로 옮긴다
                .onChange(of: model.session.member?.id) { _, _ in
                    Task { await model.push.sync() }
                }
                // 웹에서 webbroadcast://live/{id}로 앱을 열면 그 방송을 연다
                .onOpenURL { url in model.router.open(url) }
        }
        // 브라우저에서 이메일을 인증하고 돌아오는 등 앱 밖에 다녀오면 다시 묻는다.
        // 오프라인에서 알림을 꺼 서버에 남은 등록도 이때 다시 지운다
        .onChange(of: scenePhase) { _, phase in
            if phase == .active, model.session.state != .checking {
                Task {
                    await model.session.refresh()
                    await model.push.start()
                }
            }
        }
    }
}
