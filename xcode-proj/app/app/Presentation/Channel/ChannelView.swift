import Controllers
import Domain
import SwiftUI

/// 한 회원의 채널: 이름, @닉네임, 팔로워, 가입일, 지금 방송, 동영상
struct ChannelView: View {
    @State private var controller: ChannelController
    @State private var confirmsBlock = false
    @Environment(PushController.self) private var push
    let links: WebLinks
    let session: SessionController

    init(nickname: String, dependencies: AppDependencies, session: SessionController) {
        _controller = State(initialValue: ChannelController(
            nickname: nickname, channels: dependencies.channels, moderation: dependencies.moderation, session: session))
        links = dependencies.links
        self.session = session
    }

    var body: some View {
        Group {
            switch controller.phase {
            case .loading:
                ProgressView().frame(maxWidth: .infinity, maxHeight: .infinity)
            case .failed(let message):
                ContentUnavailableView {
                    Label(message, systemImage: "person.crop.circle.badge.questionmark")
                } actions: {
                    Button("다시 시도") { Task { await controller.load() } }
                }
            case .loaded(let channel):
                content(channel)
            }
        }
        .navigationTitle(controller.channel?.owner.channelName ?? "채널")
        .navigationBarTitleDisplayMode(.inline)
        .toolbar {
            if let channel = controller.channel {
                ToolbarItem(placement: .primaryAction) {
                    Menu {
                        ShareLink(item: links.share(channel: channel.owner.nickname)) {
                            Label("공유", systemImage: "square.and.arrow.up")
                        }
                        if controller.isSignedIn, !controller.isOwner, !channel.blocked {
                            Button("\(channel.owner.nickname)님 차단", systemImage: "hand.raised", role: .destructive) {
                                confirmsBlock = true
                            }
                        }
                    } label: {
                        Image(systemName: "ellipsis.circle")
                    }
                    .accessibilityLabel("채널 메뉴")
                }
            }
        }
        .task { if controller.channel == nil { await controller.load() } }
        .refreshable { await controller.load() }
        // 이 채널에서 들어간 동영상·방송 화면에서 차단해도 돌아오면 반영된다
        .onChange(of: session.blocksVersion) { Task { await controller.load() } }
        .confirmationDialog(
            controller.channel.map { BlockController.confirmation(for: $0.owner) } ?? "",
            isPresented: $confirmsBlock, titleVisibility: .visible
        ) {
            Button("차단", role: .destructive) { Task { await controller.block() } }
        }
        .alert("채널 이름 바꾸기", isPresented: $controller.isRenaming) {
            AppTextField("채널 이름", text: $controller.draftName)
            Button("취소", role: .cancel) {}
            Button("저장") { Task { await controller.rename() } }
                .disabled(controller.nameError != nil)
        } message: {
            Text("\(ChannelRules.nameMaxLength)자까지 쓸 수 있습니다.")
        }
    }

    private func content(_ channel: Channel) -> some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 20) {
                header(channel)
                if channel.blocked {
                    Text("차단한 회원입니다. 이 회원의 방송과 동영상은 보이지 않습니다.")
                        .foregroundStyle(.secondary)
                } else {
                    if let live = channel.live {
                        NavigationLink(value: LiveRoute(nickname: live.owner.nickname)) {
                            BroadcastCard(broadcast: live)
                        }
                        .buttonStyle(.plain)
                    } else {
                        Text("지금은 방송 중이 아닙니다.").foregroundStyle(.secondary)
                    }
                    videos(channel.videos)
                }
            }
            .padding()
        }
    }

    private func header(_ channel: Channel) -> some View {
        VStack(alignment: .leading, spacing: 8) {
            Text(channel.owner.channelName).font(.title.bold())
            Text("@\(channel.owner.nickname) · 팔로워 \(channel.followerCount)명 · \(channel.createdAt.formatted(date: .long, time: .omitted)) 가입")
                .font(.subheadline)
                .foregroundStyle(.secondary)
            HStack {
                if controller.isOwner {
                    Button("이름 바꾸기") { controller.startRenaming() }
                        .buttonStyle(.bordered)
                } else if channel.blocked {
                    Button("차단 해제") { Task { await controller.unblock() } }
                        .buttonStyle(.bordered)
                } else if controller.isSignedIn {
                    Button(channel.following ? "팔로잉" : "팔로우") {
                        Task {
                            await controller.toggleFollow()
                            // 처음 팔로우하면 방송 시작 알림 권한을 묻는다
                            if controller.channel?.following == true { await push.followed() }
                        }
                    }
                        .buttonStyle(channel.following ? AnyButtonStyle(.bordered) : AnyButtonStyle(.borderedProminent))
                } else {
                    Text("로그인하면 팔로우하고 방송 시작 알림을 받을 수 있어요.")
                        .font(.footnote)
                        .foregroundStyle(.secondary)
                }
            }
            .disabled(controller.isBusy)
            if let error = controller.actionError {
                Text(error).font(.footnote).foregroundStyle(.red)
            }
        }
    }

    @ViewBuilder
    private func videos(_ page: VideoPage) -> some View {
        Text("동영상").font(.headline)
        if page.items.isEmpty && page.page == 0 {
            Text("아직 공개된 동영상이 없습니다.").foregroundStyle(.secondary)
        } else {
            LazyVGrid(columns: [GridItem(.adaptive(minimum: 260), spacing: 16)], spacing: 20) {
                ForEach(page.items) { video in
                    NavigationLink(value: VideoRoute(id: video.id)) {
                        VideoCard(video: video)
                    }
                    .buttonStyle(.plain)
                }
            }
            if page.totalPages > 1 {
                HStack(spacing: 24) {
                    Button("이전") { Task { await controller.load(page: page.page - 1) } }
                        .disabled(!page.hasPrevious)
                    Text("\(page.page + 1) / \(page.totalPages)").monospacedDigit().foregroundStyle(.secondary)
                    Button("다음") { Task { await controller.load(page: page.page + 1) } }
                        .disabled(!page.hasNext)
                }
                .frame(maxWidth: .infinity)
            }
        }
    }
}

/// 팔로우·팔로잉처럼 상태에 따라 버튼 모양을 바꾼다
struct AnyButtonStyle: PrimitiveButtonStyle {
    private let make: (Configuration) -> AnyView

    init(_ style: some PrimitiveButtonStyle) {
        make = { AnyView(style.makeBody(configuration: $0)) }
    }

    func makeBody(configuration: Configuration) -> some View { make(configuration) }
}

/// 내 정보 → 차단한 회원
struct BlockedUsersView: View {
    @State private var controller: BlockedUsersController

    init(moderation: any ModerationRepository, session: SessionController) {
        _controller = State(initialValue: BlockedUsersController(moderation: moderation, session: session))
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
                    Text("차단한 회원이 없습니다.").foregroundStyle(.secondary)
                case .loaded(let list):
                    ForEach(list) { blocked in
                        HStack {
                            VStack(alignment: .leading) {
                                Text(blocked.user.nickname)
                                Text("\(blocked.blockedAt.formatted(date: .abbreviated, time: .omitted)) 차단")
                                    .font(.caption).foregroundStyle(.secondary)
                            }
                            Spacer()
                            Button("차단 해제") { Task { await controller.unblock(blocked.user) } }
                                .buttonStyle(.bordered)
                                .disabled(controller.unblockingID != nil)
                        }
                    }
                }
            } footer: {
                VStack(alignment: .leading) {
                    Text("차단한 회원의 방송·동영상·댓글은 보이지 않고, 그 회원은 내 방송과 동영상에 댓글을 쓸 수 없습니다.")
                    if let error = controller.error {
                        Text(error).foregroundStyle(.red)
                    }
                }
            }
        }
        .navigationTitle("차단한 회원")
        .task { await controller.load() }
    }
}
