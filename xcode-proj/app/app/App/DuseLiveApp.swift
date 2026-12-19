import SwiftUI

/// Duse Live iOS 앱. SwiftUI App이라 UIScene 수명주기를 쓴다 (iOS 27 SDK 요구)
@main
struct DuseLiveApp: App {
    private let dependencies = AppDependencies.live

    var body: some Scene {
        WindowGroup {
            RootTabView(dependencies: dependencies)
                .preferredColorScheme(.dark)
        }
    }
}
