import Controllers
import Domain
import LiveMedia
import SwiftUI

/// 라이브 시청: 영상(WHEP), 제목과 방송 시간, Owner 조작, 댓글.
/// 주소는 계정마다 하나(/live/@닉네임)라서 그 계정이 지금 하는 방송을 보여 주고, 방송하지 않을 때는 오프라인 안내를 보여 준다.
/// 펼친 듀오처럼 넓으면 댓글을 오른쪽에 두고, 좁으면 아래에 둔다
struct LiveWatchView: View {
    @State private var player: WHEPPlayer
    @State private var controller: LiveWatchController
    @State private var isFullscreen = false
    @Environment(\.dismiss) private var dismiss
    private let links: WebLinks
    private let commentRepository: any CommentRepository
    private let session: SessionController

    init(target: LiveTarget, dependencies: AppDependencies, session: SessionController) {
        let player = dependencies.makeLivePlayer()
        _player = State(initialValue: player)
        _controller = State(
            initialValue: LiveWatchController(
                target: target, repository: dependencies.broadcasts, player: player, session: session))
        links = dependencies.links
        commentRepository = dependencies.comments
        self.session = session
    }

    var body: some View {
        Group {
            switch controller.phase {
            case .loading:
                ProgressView().frame(maxWidth: .infinity, maxHeight: .infinity)
            case .failed(let message):
                ContentUnavailableView {
                    Label(message, systemImage: "dot.radiowaves.left.and.right")
                } actions: {
                    Button("다시 시도") { Task { await controller.watch() } }
                }
            case .loaded(let live):
                if live.blocked {
                    ContentUnavailableView(
                        "차단한 회원의 방송입니다", systemImage: "nosign",
                        description: Text("내 정보 > 차단한 회원에서 차단을 풀 수 있습니다."))
                } else if let broadcast = live.broadcast {
                    layout(broadcast)
                } else {
                    OfflineView(live: live, refreshError: controller.refreshError)
                }
            }
        }
        .navigationBarTitleDisplayMode(.inline)
        // 목록을 아래로 끌면 키보드가 따라 내려간다
        .scrollDismissesKeyboard(.interactively)
        .toolbar {
            if let live = controller.live, !live.blocked {
                ToolbarItem(placement: .primaryAction) {
                    Menu {
                        // 계정마다 하나인 주소라서 다음 방송에도 그대로 쓸 수 있다
                        ShareLink(item: links.share(live: live.owner.nickname)) {
                            Label("공유", systemImage: "square.and.arrow.up")
                        }
                        // 차단하면 그 회원의 방송이 보이지 않으므로 시청 화면을 닫는다
                        if let broadcast = live.broadcast {
                            ModerationButtons(target: .broadcast(id: broadcast.id), owner: live.owner) { dismiss() }
                        }
                    } label: {
                        // 공유 아이콘이면 신고·차단이 그 안에 있는 줄 모른다 (실기기 확인 12-20)
                        Image(systemName: "ellipsis.circle")
                    }
                    .accessibilityLabel("더보기: 공유·신고·차단")
                }
            }
        }
        .task { await controller.watch() }
        .onDisappear { controller.leave() }
        .onChange(of: controller.isDeleted) { _, deleted in
            if deleted { dismiss() }
        }
        // 보는 동안 화면이 꺼지지 않게 한다
        .onChange(of: controller.playback == .playing) { _, playing in
            UIApplication.shared.isIdleTimerDisabled = playing
            // 방송이 끊기거나 끝나면 전체화면을 닫는다
            if !playing { isFullscreen = false }
        }
        .fullScreenCover(isPresented: $isFullscreen) {
            LiveFullscreenView(player: player)
        }
        .sheet(isPresented: $controller.isRenaming) {
            RenameSheet(controller: controller)
        }
    }

    private static let sideCommentsWidth: CGFloat = 320

    private func layout(_ broadcast: Broadcast) -> some View {
        GeometryReader { proxy in
            // 가로로 넓은 화면(펼친 듀오는 앱 기준 약 867×611pt)이면 댓글을 오른쪽에 둔다. 고정 폭으로 나누면
            // 듀오가 실제 화면(1314pt)보다 작은 논리 크기를 주어 맞지 않는다
            let wide = proxy.size.width > proxy.size.height && proxy.size.width >= 700
            let stageWidth = wide ? proxy.size.width - Self.sideCommentsWidth : proxy.size.width
            let stageHeight = min(stageWidth * 9 / 16, proxy.size.height * (wide ? 0.7 : 0.45))

            if wide {
                HStack(alignment: .top, spacing: 0) {
                    VStack(alignment: .leading, spacing: 12) {
                        stage(broadcast).frame(height: stageHeight)
                        info(broadcast).padding(.horizontal)
                        Spacer(minLength: 0)
                    }
                    .frame(width: stageWidth)
                    Divider()
                    LiveCommentsPanel(broadcastID: broadcast.id, repository: commentRepository, session: session)
                        // 다음 방송이 시작되면 그 방송의 댓글로 바뀐다
                        .id(broadcast.id)
                }
            } else {
                VStack(alignment: .leading, spacing: 12) {
                    stage(broadcast).frame(height: stageHeight)
                    info(broadcast).padding(.horizontal)
                    Divider()
                    LiveCommentsPanel(broadcastID: broadcast.id, repository: commentRepository, session: session)
                        // 다음 방송이 시작되면 그 방송의 댓글로 바뀐다
                        .id(broadcast.id)
                }
            }
        }
    }

    private func stage(_ broadcast: Broadcast) -> some View {
        ZStack {
            Color.black
            switch broadcast.status {
            case .live:
                LiveVideoView(player: player, allowsPictureInPicture: true)
                if controller.playback != .playing {
                    StageNotice(
                        text: controller.playback == .reconnecting ? "다시 연결하는 중…" : "연결하는 중…", spinner: true)
                } else {
                    Button {
                        isFullscreen = true
                    } label: {
                        Image(systemName: "arrow.up.left.and.arrow.down.right")
                            .font(.body.bold())
                            .foregroundStyle(.white)
                            .padding(10)
                            .background(.black.opacity(0.5), in: .circle)
                    }
                    .accessibilityLabel("전체화면")
                    .padding(8)
                    .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .bottomTrailing)
                }
            case .pending:
                StageNotice(text: "방송 준비 중입니다.", spinner: true)
            case .ended:
                StageNotice(text: "방송이 종료되었습니다.", spinner: false)
            }
        }
        .frame(maxWidth: .infinity)
    }

    private func info(_ broadcast: Broadcast) -> some View {
        VStack(alignment: .leading, spacing: 8) {
            Text(broadcast.title)
                .font(.title3.bold())
            HStack(spacing: 6) {
                NavigationLink(value: ChannelRoute(nickname: broadcast.owner.nickname)) {
                    Text(broadcast.owner.channelName).bold()
                }
                if broadcast.status == .live {
                    Text("LIVE")
                        .font(.caption.bold())
                        .padding(.horizontal, 6)
                        .padding(.vertical, 2)
                        .background(.red, in: .rect(cornerRadius: 4))
                        .foregroundStyle(.white)
                    if let start = broadcast.startedAt {
                        TimelineView(.periodic(from: .now, by: 1)) { context in
                            Text("\(TimeText.elapsed(since: start, now: context.date)) 방송 중")
                                .monospacedDigit()
                        }
                    }
                    if let viewers = broadcast.viewerCount {
                        Text("· \(ViewerCountText.text(viewers))")
                            .monospacedDigit()
                            .contentTransition(.numericText())
                    }
                } else if broadcast.status == .ended, let ended = broadcast.endedAt {
                    Text("· \(ended.formatted(date: .abbreviated, time: .shortened)) 종료")
                }
            }
            .font(.subheadline)
            .foregroundStyle(.secondary)

            if let error = controller.refreshError {
                Text(error).font(.footnote).foregroundStyle(.orange)
            }
            if controller.isOwner {
                OwnerControls(controller: controller, status: broadcast.status)
            }
        }
    }
}

/// 방송하지 않을 때. 몇 초마다 다시 읽다가 방송을 켜면 같은 화면에서 재생한다
private struct OfflineView: View {
    let live: ChannelLive
    let refreshError: String?

    var body: some View {
        VStack(alignment: .leading, spacing: 12) {
            ZStack {
                Color.black
                VStack(spacing: 6) {
                    Text("지금은 방송 중이 아닙니다.").foregroundStyle(.white)
                    if let ended = live.lastEndedAt {
                        Text("마지막 방송 \(ended.formatted(date: .abbreviated, time: .shortened)) 종료")
                            .font(.footnote)
                            .foregroundStyle(.white.opacity(0.7))
                    }
                }
            }
            .aspectRatio(16 / 9, contentMode: .fit)
            VStack(alignment: .leading, spacing: 8) {
                Text(live.owner.channelName).font(.title3.bold())
                NavigationLink(value: ChannelRoute(nickname: live.owner.nickname)) {
                    Text("@\(live.owner.nickname) 채널 보기")
                }
                Text("방송을 시작하면 이 화면에서 바로 재생됩니다. 채널을 팔로우하면 방송 시작 알림을 받습니다.")
                    .font(.footnote)
                    .foregroundStyle(.secondary)
                if let refreshError {
                    Text(refreshError).font(.footnote).foregroundStyle(.orange)
                }
            }
            .padding(.horizontal)
            Spacer(minLength: 0)
        }
    }
}

/// 방송 하나의 댓글. 방송이 바뀌면 .id로 새로 만든다
private struct LiveCommentsPanel: View {
    @State private var controller: LiveCommentsController

    init(broadcastID: String, repository: any CommentRepository, session: SessionController) {
        _controller = State(
            initialValue: LiveCommentsController(broadcastID: broadcastID, repository: repository, session: session))
    }

    var body: some View {
        // 시청 화면은 준비 중이거나 방송 중인 방송만 보여 준다
        LiveCommentsView(controller: controller, active: true)
    }
}

private struct StageNotice: View {
    let text: String
    let spinner: Bool

    var body: some View {
        VStack(spacing: 8) {
            if spinner { ProgressView().tint(.white) }
            Text(text).foregroundStyle(.white)
        }
    }
}

/// Owner에게만 보인다. 서버도 Owner인지 다시 확인한다
private struct OwnerControls: View {
    let controller: LiveWatchController
    let status: BroadcastStatus
    @State private var confirmsEnd = false
    @State private var confirmsDelete = false

    var body: some View {
        VStack(alignment: .leading, spacing: 6) {
            HStack {
                Button("제목 수정") { controller.startRenaming() }
                if status != .ended {
                    Button("방송 종료", role: .destructive) { confirmsEnd = true }
                } else {
                    Button("삭제", role: .destructive) { confirmsDelete = true }
                }
            }
            .buttonStyle(.bordered)
            .disabled(controller.isBusy)
            if let error = controller.ownerError {
                Text(error).font(.footnote).foregroundStyle(.red)
            }
        }
        .confirmationDialog("방송을 종료할까요?", isPresented: $confirmsEnd, titleVisibility: .visible) {
            Button("종료", role: .destructive) { Task { await controller.end() } }
        }
        .confirmationDialog(
            "방송을 삭제할까요? 댓글도 함께 삭제되며 되돌릴 수 없습니다.", isPresented: $confirmsDelete, titleVisibility: .visible
        ) {
            Button("삭제", role: .destructive) { Task { await controller.delete() } }
        }
    }
}

private struct RenameSheet: View {
    @Bindable var controller: LiveWatchController
    @Environment(\.dismiss) private var dismiss

    var body: some View {
        NavigationStack {
            Form {
                Section {
                    AppTextField("제목", text: $controller.draftTitle)
                } footer: {
                    if let error = controller.titleError ?? controller.ownerError {
                        Text(error).foregroundStyle(.red)
                    }
                }
            }
            .navigationTitle("제목 수정")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("취소") { dismiss() }
                }
                ToolbarItem(placement: .confirmationAction) {
                    Button("저장") { Task { await controller.rename() } }
                        .disabled(!controller.canRename)
                }
            }
        }
        .presentationDetents([.medium])
    }
}

/// 라이브 댓글. 위가 오래된 것, 아래가 새 것이고 쓰기 칸은 맨 아래다
struct LiveCommentsView: View {
    @Bindable var controller: LiveCommentsController
    let active: Bool

    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            Text("댓글").font(.headline).padding([.horizontal, .top])
            ScrollViewReader { reader in
                ScrollView {
                    LazyVStack(alignment: .leading, spacing: 10) {
                        ChatNotice()
                        if controller.comments?.isEmpty == true {
                            Text("아직 댓글이 없습니다.").font(.subheadline).foregroundStyle(.secondary)
                        }
                        ForEach(controller.comments ?? []) { comment in
                            (Text(comment.author.nickname).bold() + Text("  ") + Text(comment.body))
                                .font(.subheadline)
                                .frame(maxWidth: .infinity, alignment: .leading)
                                .contentShape(.rect)
                                // 길게 누르면 신고·차단 (내 댓글이나 로그인 전에는 메뉴가 없다)
                                .contextMenu {
                                    ModerationButtons(target: .comment(id: comment.id), owner: comment.author) {
                                        controller.hideComments(by: comment.author.id)
                                    }
                                }
                                .id(comment.id)
                        }
                    }
                    .padding()
                }
                .onChange(of: controller.comments?.last?.id) { _, last in
                    if let last { withAnimation { reader.scrollTo(last, anchor: .bottom) } }
                }
            }
            if active {
                writeBox.padding()
            }
        }
        .task(id: active) { await controller.watch(active: active) }
    }

    @ViewBuilder
    private var writeBox: some View {
        switch controller.writePermission {
        case .signedOut:
            Text("로그인하고 댓글을 남겨 보세요. (로그인 탭)").font(.subheadline).foregroundStyle(.secondary)
        case .needsVerification:
            Text("이메일 인증을 마치면 댓글을 쓸 수 있어요. (내 정보 탭)").font(.subheadline).foregroundStyle(.secondary)
        case .allowed:
            VStack(alignment: .leading, spacing: 4) {
                HStack {
                    AppTextField("댓글을 남겨 보세요", text: $controller.draft)
                        .textFieldStyle(.roundedBorder)
                        .submitLabel(.send)
                        .onSubmit { Task { await controller.post() } }
                    Button("등록") {
                        Task {
                            await controller.post()
                            if controller.postError == nil { dismissKeyboard() }
                        }
                    }
                        .buttonStyle(.borderedProminent)
                        .disabled(!controller.canPost)
                }
                if let error = controller.postError {
                    Text(error).font(.footnote).foregroundStyle(.red)
                }
            }
        }
    }
}

/// 원스토어 가이드라인(국가별 준수 정책 > 대한민국)에 따른 안내. 웹·Dioxus 앱과 같은 문구다
private struct ChatNotice: View {
    var body: some View {
        Text(
            "음란물·불법촬영물 유포, 성매매 유도, 사기 등 불법행위는 관련 법에 따라 처벌받을 수 있습니다. "
                + "계좌번호·연락처 등 개인정보를 요구하거나 알려 주지 마세요. "
                + "위반하는 댓글은 신고해 주세요. 운영자가 확인해 삭제하고 이용을 제한합니다."
        )
        .font(.caption)
        .foregroundStyle(.secondary)
        .padding(10)
        .background(.secondary.opacity(0.12), in: .rect(cornerRadius: 8))
    }
}
