import Controllers
import Domain
import SwiftUI

/// 신고·차단 (App Store 1.2). 화면과 댓글 줄은 환경의 `moderation`을 불러 쓰고,
/// 신고 시트와 차단 확인은 탭마다 한 번 붙인 `providesModeration`이 띄운다
struct Moderation: Sendable {
    /// 로그인했고 내가 아닌 회원이면 true
    var canModerate: @MainActor @Sendable (UserSummary) -> Bool = { _ in false }
    var report: @MainActor @Sendable (ReportTarget) -> Void = { _ in }
    /// 한 번 더 묻고 차단한다. 성공하면 then을 부른다(화면에서 그 회원의 콘텐츠를 뺀다)
    var block: @MainActor @Sendable (UserSummary, _ then: @escaping @MainActor @Sendable () -> Void) -> Void = { _, _ in }
}

extension EnvironmentValues {
    @Entry var moderation = Moderation()
}

extension ReportTarget: @retroactive Identifiable {
    public var id: Self { self }
}

/// 남의 콘텐츠에 붙는 "신고"와 "차단" 메뉴 항목. 로그인하지 않았거나 내 것이면 아무것도 없다
struct ModerationButtons: View {
    let target: ReportTarget
    let owner: UserSummary
    let onBlocked: @MainActor @Sendable () -> Void
    @Environment(\.moderation) private var moderation

    var body: some View {
        if moderation.canModerate(owner) {
            Button("신고", systemImage: "exclamationmark.bubble") { moderation.report(target) }
            Button("\(owner.nickname)님 차단", systemImage: "hand.raised", role: .destructive) {
                moderation.block(owner, onBlocked)
            }
        }
    }
}

private struct PendingBlock: Identifiable {
    let user: UserSummary
    let then: @MainActor @Sendable () -> Void
    var id: String { user.id }
}

/// 탭의 NavigationStack에 한 번 붙인다
private struct ModerationProvider: ViewModifier {
    let dependencies: AppDependencies
    let session: SessionController
    @State private var reporting: ReportTarget?
    @State private var pending: PendingBlock?
    @State private var blocker: BlockController
    @State private var blockError: String?

    init(dependencies: AppDependencies, session: SessionController) {
        self.dependencies = dependencies
        self.session = session
        _blocker = State(initialValue: BlockController(moderation: dependencies.moderation, session: session))
    }

    func body(content: Content) -> some View {
        content
            .environment(\.moderation, Moderation(
                canModerate: { [blocker] owner in blocker.canModerate(owner) },
                report: { target in reporting = target },
                block: { user, then in pending = PendingBlock(user: user, then: then) }))
            .sheet(item: $reporting) { target in
                ReportSheet(target: target, moderation: dependencies.moderation, session: session)
            }
            .confirmationDialog(
                pending.map { BlockController.confirmation(for: $0.user) } ?? "",
                isPresented: Binding(get: { pending != nil }, set: { if !$0 { pending = nil } }),
                titleVisibility: .visible, presenting: pending
            ) { block in
                Button("차단", role: .destructive) {
                    Task {
                        if await blocker.block(block.user) { block.then() } else { blockError = blocker.error }
                    }
                }
            }
            .alert("차단하지 못했습니다", isPresented: Binding(get: { blockError != nil }, set: { if !$0 { blockError = nil } })) {
                Button("확인") {}
            } message: {
                Text(blockError ?? "")
            }
    }
}

extension View {
    func providesModeration(dependencies: AppDependencies, session: SessionController) -> some View {
        modifier(ModerationProvider(dependencies: dependencies, session: session))
    }
}

/// 신고 사유 고르기와 자세한 내용
struct ReportSheet: View {
    @State private var controller: ReportController
    @Environment(\.dismiss) private var dismiss

    init(target: ReportTarget, moderation: any ModerationRepository, session: SessionController) {
        _controller = State(initialValue: ReportController(target: target, moderation: moderation, session: session))
    }

    var body: some View {
        NavigationStack {
            Form {
                if let done = controller.doneMessage {
                    Section {
                        Label(done, systemImage: "checkmark.circle")
                    }
                } else {
                    Section("신고 사유를 골라 주세요") {
                        Picker("사유", selection: $controller.reason) {
                            ForEach(ReportReason.allCases) { reason in
                                Text(reason.label).tag(ReportReason?.some(reason))
                            }
                        }
                        .pickerStyle(.inline)
                        .labelsHidden()
                    }
                    Section {
                        TextField("자세한 내용 (선택)", text: $controller.detail, axis: .vertical)
                            .lineLimit(2...5)
                    } footer: {
                        Text(controller.detailError ?? controller.error ?? "\(controller.detail.count) / \(ReportRules.detailMaxLength)")
                            .foregroundStyle(controller.detailError ?? controller.error == nil ? Color.secondary : .red)
                    }
                }
            }
            .navigationTitle("신고하기")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button(controller.doneMessage == nil ? "취소" : "닫기") { dismiss() }
                }
                if controller.doneMessage == nil {
                    ToolbarItem(placement: .confirmationAction) {
                        Button(controller.isSending ? "보내는 중…" : "신고") { Task { await controller.send() } }
                            .disabled(!controller.canSend)
                    }
                }
            }
        }
        .presentationDetents([.medium, .large])
    }
}
