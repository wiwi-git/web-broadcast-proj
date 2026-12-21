import Domain
import Controllers
import Observation
import SwiftUI
import UIKit
import UserNotifications

/// 앱에 하나뿐인 것들. 앱 델리게이트(알림)와 SwiftUI App이 같이 쓴다
@MainActor
final class AppModel {
    static let shared = AppModel()

    let dependencies = AppDependencies.live
    let session: SessionController
    let push: PushController
    let router = AppRouter()

    private init() {
        session = SessionController(repository: dependencies.auth)
        push = PushController(repository: dependencies.push, system: NotificationSystem(), session: session)
    }
}

/// 앱 밖에서 들어온 길(알림, webbroadcast:// 주소)을 탭과 화면으로 바꾼다
@MainActor
@Observable
final class AppRouter {
    enum Tab: Hashable {
        case live, videos, broadcast, account
    }

    var tab: Tab = .live
    /// 라이브 탭이 열어야 할 시청 화면. 열고 나면 nil로 돌린다
    var pendingLive: LiveTarget?

    func open(_ url: URL) {
        guard let target = AppLink.liveTarget(from: url) else { return }
        openLive(target)
    }

    func openLive(_ target: LiveTarget) {
        tab = .live
        pendingLive = target
    }
}

/// UserNotifications와 UIApplication으로 알림 권한·토큰을 다룬다
@MainActor
final class NotificationSystem: PushSystem {
    func permission() async -> PushPermission {
        switch await UNUserNotificationCenter.current().notificationSettings().authorizationStatus {
        case .notDetermined: .notAsked
        case .denied: .denied
        default: .allowed
        }
    }

    func requestPermission() async -> Bool {
        (try? await UNUserNotificationCenter.current().requestAuthorization(options: [.alert, .sound, .badge])) ?? false
    }

    func registerForRemoteNotifications() {
        UIApplication.shared.registerForRemoteNotifications()
    }

    func openSettings() {
        if let url = URL(string: UIApplication.openSettingsURLString) { UIApplication.shared.open(url) }
    }
}

/// APNs 기기 토큰과 알림 누르기를 받는다. 알림을 눌러 앱이 켜진 경우도 받으려면 앱이 뜰 때 바로 붙어 있어야 한다
final class AppDelegate: NSObject, UIApplicationDelegate, UNUserNotificationCenterDelegate {
    func application(
        _ application: UIApplication, didFinishLaunchingWithOptions launchOptions: [UIApplication.LaunchOptionsKey: Any]?
    ) -> Bool {
        UNUserNotificationCenter.current().delegate = self
        return true
    }

    func application(
        _ application: UIApplication, supportedInterfaceOrientationsFor window: UIWindow?
    ) -> UIInterfaceOrientationMask {
        OrientationLock.mask
    }

    func application(_ application: UIApplication, didRegisterForRemoteNotificationsWithDeviceToken deviceToken: Data) {
        let token = deviceToken.map { String(format: "%02x", $0) }.joined()
        Task { @MainActor in await AppModel.shared.push.tokenReceived(token) }
    }

    /// 앱이 꺼진 사이 백그라운드 업로드가 끝나면 iOS가 앱을 깨워 이걸 부른다
    func application(
        _ application: UIApplication, handleEventsForBackgroundURLSession identifier: String,
        completionHandler: @escaping () -> Void
    ) {
        guard identifier == BackgroundUploads.identifier else {
            completionHandler()
            return
        }
        nonisolated(unsafe) let completion = completionHandler
        BackgroundUploads.handleEvents { completion() }
    }

    func application(_ application: UIApplication, didFailToRegisterForRemoteNotificationsWithError error: any Error) {
        // 시뮬레이터나 푸시 권한(aps-environment)이 없는 서명에서는 토큰이 오지 않는다. 알림만 못 받는다
    }

    // 두 메서드는 async 판 대신 completionHandler 판을 쓰고, 메인 스레드에서 completionHandler를 부른다.
    // async 판은 끝난 뒤 시스템의 completionHandler가 백그라운드 스레드에서 불려 UIKit이 앱을 멈춘다
    // (TestFlight 0.2.0(1) 12-21: 알림을 누르자 크래시, UIApplication _performBlockAfterCATransactionCommitSynchronizes의 메인 스레드 검사)

    /// 앱을 보고 있을 때도 알림을 띄운다
    nonisolated func userNotificationCenter(
        _ center: UNUserNotificationCenter, willPresent notification: UNNotification,
        withCompletionHandler completionHandler: @escaping (UNNotificationPresentationOptions) -> Void
    ) {
        nonisolated(unsafe) let completion = completionHandler
        DispatchQueue.main.async { completion([.banner, .list, .sound]) }
    }

    /// 알림을 누르면 그 방송을 연다 (서버가 userInfo의 broadcastId로 보낸다)
    nonisolated func userNotificationCenter(
        _ center: UNUserNotificationCenter, didReceive response: UNNotificationResponse,
        withCompletionHandler completionHandler: @escaping () -> Void
    ) {
        let id = response.notification.request.content.userInfo["broadcastId"] as? String
        nonisolated(unsafe) let completion = completionHandler
        DispatchQueue.main.async {
            MainActor.assumeIsolated {
                if let id { AppModel.shared.router.openLive(.broadcast(id: id)) }
            }
            completion()
        }
    }
}
