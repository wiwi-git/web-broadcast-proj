import Controllers
import SwiftUI

/// 하단 탭: 라이브, 동영상, 방송하기, 로그인(로그인하면 내 정보). 지금 앱(app/src/components/shell.rs의 TabBar)과 같은 순서다.
/// 최소 iOS가 17이라 iOS 18의 `Tab` 대신 `tabItem`을 쓴다
struct RootTabView: View {
    let dependencies: AppDependencies
    let session: SessionController
    @AppStorage(ContentNoticeView.storageKey) private var acceptedNotice = false

    var body: some View {
        TabView {
            LiveListView(dependencies: dependencies, session: session)
                .tabItem { Label("라이브", systemImage: "dot.radiowaves.left.and.right") }
            VideosTab(dependencies: dependencies, session: session)
                .tabItem { Label("동영상", systemImage: "play.rectangle") }
            BroadcastTab(dependencies: dependencies, session: session)
                .tabItem { Label("방송하기", systemImage: "video") }
            AccountTab(dependencies: dependencies, session: session)
                .tabItem {
                    session.member == nil
                        ? Label("로그인", systemImage: "person.crop.circle")
                        : Label("내 정보", systemImage: "person.crop.circle.fill")
                }
        }
        .sheet(isPresented: Binding(get: { !acceptedNotice }, set: { _ in })) {
            ContentNoticeView(terms: dependencies.links.terms) { acceptedNotice = true }
        }
    }
}
