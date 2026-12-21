import Controllers
import Domain
import LiveMedia
import SwiftUI

/// 세 번째 탭. 로그인하지 않았으면 로그인 화면, 이메일을 인증하지 않았으면 안내, 했으면 방송하기 화면이다
/// (지금 앱의 RequireLogin → VerifiedOnly → Broadcaster와 같다)
struct BroadcastTab: View {
    let dependencies: AppDependencies
    let session: SessionController

    var body: some View {
        NavigationStack {
            switch session.state {
            case .checking:
                ProgressView()
            case .signedOut:
                LoginView(session: session, links: dependencies.links)
            case .signedIn where session.writePermission == .needsVerification:
                ContentUnavailableView(
                    "이메일 인증이 필요합니다", systemImage: "envelope.badge",
                    description: Text("방송하려면 이메일 인증을 마쳐 주세요. 인증 메일은 내 정보 탭에서 다시 보낼 수 있습니다."))
            case .signedIn:
                BroadcastView(dependencies: dependencies, session: session)
            }
        }
    }
}

/// 카메라 미리보기와 방송 시작·종료. 가로로 넓으면(펼친 iPhone Duo) 미리보기 옆에 조작을 둔다
private struct BroadcastView: View {
    @State private var publisher: WHIPPublisher
    @State private var controller: BroadcastController
    @State private var confirmsEnd = false
    @State private var confirmsEndBlocking = false

    init(dependencies: AppDependencies, session: SessionController) {
        let publisher = dependencies.publisher
        _publisher = State(initialValue: publisher)
        _controller = State(initialValue: dependencies.makeBroadcastController(session: session))
    }

    var body: some View {
        GeometryReader { proxy in
            // 펼친 듀오는 앱 기준 약 867×611pt라 고정 폭이 아니라 비율로 나눈다 (issues/05)
            let wide = proxy.size.width > proxy.size.height && proxy.size.width >= 700
            if wide {
                HStack(spacing: 0) {
                    stage.frame(width: proxy.size.height * 0.75)
                    Divider()
                    ScrollView { controls.padding() }
                }
            } else {
                VStack(spacing: 0) {
                    stage.frame(height: proxy.size.height * 0.55)
                    ScrollView { controls.padding() }
                }
            }
        }
        .navigationTitle("방송하기")
        .navigationBarTitleDisplayMode(.inline)
        .task {
            await controller.openCamera()
            await controller.loadSimulcast()
        }
        .task(id: controller.phase) { await controller.watchOnAir() }
        .onDisappear { controller.leave() }
        .onChange(of: controller.isTransmitting, initial: true) { _, transmitting in
            UIApplication.shared.isIdleTimerDisabled = transmitting
        }
        .confirmationDialog("방송을 종료할까요?", isPresented: $confirmsEnd, titleVisibility: .visible) {
            Button("종료", role: .destructive) { Task { await controller.end() } }
        }
        .confirmationDialog("진행 중인 이전 방송을 종료할까요?", isPresented: $confirmsEndBlocking, titleVisibility: .visible) {
            Button("종료", role: .destructive) { Task { await controller.endBlockingBroadcast() } }
        }
    }

    // MARK: 미리보기

    private var stage: some View {
        ZStack {
            Color.black
            if case .ended = controller.phase {
                EmptyView()
            } else {
                LocalPreviewView(publisher: publisher)
            }
            if let message = controller.cameraError {
                Text(message)
                    .font(.callout).foregroundStyle(.white).multilineTextAlignment(.center).padding()
            }
        }
        .overlay(alignment: .topLeading) { badge.padding(12) }
        .overlay(alignment: .topTrailing) {
            if controller.isCameraReady, controller.phase != .starting {
                Button {
                    Task { await controller.switchCamera() }
                } label: {
                    Image(systemName: "arrow.triangle.2.circlepath.camera")
                        .font(.title3).padding(10)
                        .background(.black.opacity(0.5), in: Circle())
                        .foregroundStyle(.white)
                }
                .accessibilityLabel("카메라 전환")
                .padding(12)
            }
        }
        .clipped()
    }

    @ViewBuilder
    private var badge: some View {
        switch controller.phase {
        case .starting:
            Badge(text: "연결 중…", live: false)
        case .onAir:
            if let start = controller.broadcast?.startedAt, controller.broadcast?.status == .live {
                TimelineView(.periodic(from: .now, by: 1)) { context in
                    Badge(text: "LIVE \(TimeText.elapsed(since: start, now: context.date))", live: true)
                }
            } else {
                Badge(text: "연결 중…", live: false)
            }
        default:
            EmptyView()
        }
    }

    // MARK: 조작

    @ViewBuilder
    private var controls: some View {
        switch controller.phase {
        case .preview, .starting:
            startForm
        case .onAir:
            onAirControls
        case .ended(let dropped):
            VStack(spacing: 16) {
                Text(dropped ? "송출이 끊겼거나 다른 화면에서 종료해 방송이 끝났습니다." : "방송을 종료했습니다.")
                    .multilineTextAlignment(.center)
                Button("새 방송 시작") { controller.reset() }
                    .buttonStyle(.borderedProminent)
            }
            .frame(maxWidth: .infinity)
            .padding(.top, 24)
        }
    }

    private var startForm: some View {
        VStack(alignment: .leading, spacing: 16) {
            VStack(alignment: .leading, spacing: 4) {
                AppTextField("방송 제목", text: $controller.title)
                    .textFieldStyle(.roundedBorder)
                    .submitLabel(.go)
                    .onSubmit { Task { await controller.start() } }
                if let error = controller.titleError {
                    Text(error).font(.footnote).foregroundStyle(.red)
                }
            }
            if controller.simulcastSetting?.available == true {
                SimulcastSection(controller: controller)
            }
            if let error = controller.error {
                Text(error).font(.footnote).foregroundStyle(.red)
            }
            if controller.blockingBroadcastID != nil {
                Button("이전 방송 종료", role: .destructive) { confirmsEndBlocking = true }
                    .buttonStyle(.bordered)
            }
            Button {
                Task { await controller.start() }
            } label: {
                Text(controller.phase == .starting ? "연결 중…" : "방송 시작").frame(maxWidth: .infinity)
            }
            .buttonStyle(.borderedProminent)
            .controlSize(.large)
            .disabled(!controller.canStart)
        }
    }

    private var onAirControls: some View {
        VStack(alignment: .leading, spacing: 12) {
            if let broadcast = controller.broadcast {
                Text(broadcast.title).font(.headline)
                if let status = broadcast.simulcastStatus {
                    Text("유튜브: \(status.text)")
                        .font(.footnote)
                        .foregroundStyle(status == .failed ? .red : .secondary)
                }
            }
            if let error = controller.error {
                Text(error).font(.footnote).foregroundStyle(.red)
            }
            Button(role: .destructive) {
                confirmsEnd = true
            } label: {
                Text("방송 종료").frame(maxWidth: .infinity)
            }
            .buttonStyle(.borderedProminent)
            .tint(.red)
            .controlSize(.large)
        }
    }
}

/// 유튜브 동시 송출 (ADR-0007). 키가 없으면 등록 칸, 있으면 끝 네 자리와 켜기 스위치
private struct SimulcastSection: View {
    @Bindable var controller: BroadcastController
    @State private var editing = false
    @State private var confirmsDelete = false

    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            if let last4 = controller.simulcastSetting?.youtubeKeyLast4, !editing {
                Toggle(isOn: $controller.simulcast) {
                    VStack(alignment: .leading) {
                        Text("유튜브에도 송출")
                        Text("키 ····\(last4)").font(.footnote).foregroundStyle(.secondary)
                    }
                }
                HStack {
                    Button("키 바꾸기") { editing = true }
                    Button("키 지우기", role: .destructive) { confirmsDelete = true }
                }
                .buttonStyle(.bordered)
                .controlSize(.small)
            } else {
                Text("유튜브에도 송출").font(.subheadline.weight(.semibold))
                AppSecureField("유튜브 스트림 키", text: $controller.youtubeKeyDraft)
                    .textFieldStyle(.roundedBorder)
                Text("유튜브 스튜디오 → 만들기 → 라이브 스트리밍 시작 → 스트림 설정의 \"스트림 키\"를 복사해 붙여넣으세요.")
                    .font(.footnote).foregroundStyle(.secondary)
                HStack {
                    Button(controller.isSavingKey ? "등록 중…" : "키 등록") {
                        Task {
                            await controller.saveYouTubeKey()
                            if controller.keyError == nil { editing = false }
                        }
                    }
                    .disabled(!controller.canSaveKey)
                    if editing {
                        Button("취소") { editing = false }
                    }
                }
                .buttonStyle(.bordered)
                .controlSize(.small)
            }
            if let error = controller.keyError {
                Text(error).font(.footnote).foregroundStyle(.red)
            }
        }
        .padding(12)
        .background(.quaternary.opacity(0.5), in: RoundedRectangle(cornerRadius: 10))
        .confirmationDialog("유튜브 키를 지울까요?", isPresented: $confirmsDelete, titleVisibility: .visible) {
            Button("지우기", role: .destructive) { Task { await controller.deleteYouTubeKey() } }
        }
    }
}

private struct Badge: View {
    let text: String
    let live: Bool

    var body: some View {
        Text(text)
            .font(.caption.weight(.bold).monospacedDigit())
            .padding(.horizontal, 8).padding(.vertical, 4)
            .background(live ? Color.red : Color.black.opacity(0.6), in: Capsule())
            .foregroundStyle(.white)
    }
}
