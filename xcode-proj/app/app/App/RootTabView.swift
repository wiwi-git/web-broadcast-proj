import Controllers
import SwiftUI

/// 하단 탭: 라이브, 동영상, 방송하기, 로그인(로그인하면 내 정보). 지금 앱(app/src/components/shell.rs의 TabBar)과 같은 순서다.
/// 최소 iOS가 17이라 iOS 18의 `Tab` 대신 `tabItem`을 쓴다
struct RootTabView: View {
    let dependencies: AppDependencies
    let session: SessionController
    let push: PushController
    @Bindable var router: AppRouter
    @AppStorage(ContentNoticeView.storageKey) private var acceptedNotice = false

    var body: some View {
        TabView(selection: $router.tab) {
            LiveListView(dependencies: dependencies, session: session, router: router)
                .tabItem { Label("라이브", systemImage: "dot.radiowaves.left.and.right") }
                .tag(AppRouter.Tab.live)
            VideosTab(dependencies: dependencies, session: session)
                .tabItem { Label("동영상", systemImage: "play.rectangle") }
                .tag(AppRouter.Tab.videos)
            BroadcastTab(dependencies: dependencies, session: session)
                .tabItem { Label("방송하기", systemImage: "video") }
                .tag(AppRouter.Tab.broadcast)
            AccountTab(dependencies: dependencies, session: session)
                .tabItem {
                    session.member == nil
                        ? Label("로그인", systemImage: "person.crop.circle")
                        : Label("내 정보", systemImage: "person.crop.circle.fill")
                }
                .tag(AppRouter.Tab.account)
        }
        .environment(push)
        .sheet(isPresented: Binding(get: { !acceptedNotice }, set: { _ in })) {
            ContentNoticeView(terms: dependencies.links.terms) { acceptedNotice = true }
        }
    }
}
