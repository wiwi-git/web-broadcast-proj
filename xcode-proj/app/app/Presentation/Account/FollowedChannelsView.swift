import Controllers
import Domain
import SwiftUI

/// 내 정보 → 팔로우한 채널. 누르면 그 채널, 방송 중이면 LIVE. 웹 내 계정의 "팔로우한 채널"과 같다
struct FollowedChannelsView: View {
    @State private var controller: FollowedChannelsController

    init(channels: any ChannelRepository, session: SessionController) {
        _controller = State(initialValue: FollowedChannelsController(channels: channels, session: session))
    }

    var body: some View {
        List {
            Section {
                switch controller.phase {
                case .loading:
                    ProgressView()
                case .failed(let message):
                    Text(message).foregroundStyle(.red)
                    Button("다시 시도") { Task { await controller.load() } }
                case .loaded(let list) where list.isEmpty:
                    Text("팔로우한 채널이 없습니다. 채널 화면에서 팔로우할 수 있습니다.").foregroundStyle(.secondary)
                case .loaded(let list):
                    ForEach(list) { followed in
                        NavigationLink(value: ChannelRoute(nickname: followed.channel.nickname)) {
                            row(followed)
                        }
                        .swipeActions {
                            Button("팔로우 취소", role: .destructive) {
                                Task { await controller.unfollow(followed.channel) }
                            }
                            .disabled(controller.unfollowingID != nil)
                        }
                    }
                }
            } footer: {
                VStack(alignment: .leading) {
                    Text("팔로우한 채널이 방송을 시작하면 알림이 옵니다. 밀어서 팔로우를 취소할 수 있습니다.")
                    if let error = controller.error {
                        Text(error).foregroundStyle(.red)
                    }
                }
            }
        }
        .navigationTitle("팔로우한 채널")
        // 채널에 들어가 팔로우를 끊고 돌아와도 맞게 다시 읽는다
        .task { await controller.load() }
        .refreshable { await controller.load() }
    }

    private func row(_ followed: FollowedChannel) -> some View {
        HStack {
            VStack(alignment: .leading) {
                Text(followed.channel.channelName)
                Text("@\(followed.channel.nickname)")
                    .font(.caption).foregroundStyle(.secondary)
            }
            Spacer()
            if followed.isLive {
                Text("LIVE")
                    .font(.caption.bold())
                    .padding(.horizontal, 6)
                    .padding(.vertical, 2)
                    .background(.red, in: RoundedRectangle(cornerRadius: 4))
                    .foregroundStyle(.white)
            }
        }
        .accessibilityElement(children: .combine)
    }
}
