import SwiftUI

/// 첫 실행 안내. 회원이 올린 콘텐츠를 보여 준다는 것을 알리고 확인을 받는다 (지금 앱 components/content_notice.rs와 같은 문구).
/// 확인하면 기기에 기록하고 다시 묻지 않는다. 안내 내용을 바꾸면 키의 버전을 올려 다시 묻는다
struct ContentNoticeView: View {
    static let storageKey = "content-notice-v1"
    let terms: URL
    let accept: () -> Void

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 16) {
                Text("Duse Live를 시작하기 전에").font(.title2.bold())
                Text("Duse Live는 회원이 직접 올린 **라이브 방송, 동영상, 채팅**을 보여 줍니다.")
                Text("운영자가 미리 검토하지 않으므로 일부 콘텐츠가 불쾌하거나 어린이에게 적합하지 않을 수 있습니다.")
                Text("이용약관이나 커뮤니티 가이드라인을 어기는 콘텐츠는 **신고**로 알려 주세요. 운영자가 확인하고 내립니다. 불쾌한 회원은 **차단**할 수 있습니다.")
                Link("이용약관 보기", destination: terms)
                Button {
                    accept()
                } label: {
                    Text("확인하고 시작").frame(maxWidth: .infinity)
                }
                .buttonStyle(.borderedProminent)
                .controlSize(.large)
                .padding(.top, 8)
            }
            .padding(24)
        }
        .interactiveDismissDisabled()
        .presentationDetents([.medium, .large])
    }
}
