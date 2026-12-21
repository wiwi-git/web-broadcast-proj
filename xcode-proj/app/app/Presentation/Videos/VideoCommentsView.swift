import Controllers
import Domain
import SwiftUI

/// 동영상 아래의 댓글: 쓰기 칸, 목록, 더 보기
struct VideoCommentsView: View {
    @Bindable var controller: VideoCommentsController

    var body: some View {
        VStack(alignment: .leading, spacing: 12) {
            Text(controller.comments == nil ? "댓글" : "댓글 \(controller.totalCount)개")
                .font(.headline)
            writeBox
            list
        }
        .task {
            await controller.load()
            await controller.watchHiddenComments()
        }
    }

    @ViewBuilder
    private var writeBox: some View {
        switch controller.writePermission {
        case .signedOut:
            Text("로그인하고 댓글을 남겨 보세요. (로그인 탭)")
                .font(.subheadline)
                .foregroundStyle(.secondary)
        case .needsVerification:
            Text("이메일 인증을 마치면 댓글을 쓸 수 있어요. (내 정보 탭)")
                .font(.subheadline)
                .foregroundStyle(.secondary)
        case .allowed:
            VStack(alignment: .trailing, spacing: 6) {
                HStack(alignment: .bottom) {
                    AppTextField("댓글을 남겨 보세요", text: $controller.draft, axis: .vertical)
                        .lineLimit(1...5)
                        .textFieldStyle(.roundedBorder)
                    Button(controller.isPosting ? "등록 중…" : "등록") {
                        Task {
                            await controller.post()
                            // 등록되면 키보드를 내려 단 댓글이 보이게 한다
                            if controller.postError == nil { dismissKeyboard() }
                        }
                    }
                        .buttonStyle(.borderedProminent)
                        .disabled(!controller.canPost)
                }
                if let error = VideoCommentsController.lengthError(controller.draft) ?? controller.postError {
                    Text(error).font(.footnote).foregroundStyle(.red)
                }
            }
        }
    }

    @ViewBuilder
    private var list: some View {
        if let comments = controller.comments {
            if comments.isEmpty {
                Text("첫 댓글을 남겨 보세요.")
                    .font(.subheadline)
                    .foregroundStyle(.secondary)
            }
            LazyVStack(alignment: .leading, spacing: 16) {
                ForEach(comments) { comment in
                    CommentRow(comment: comment, controller: controller)
                }
            }
            if controller.hasMore {
                Button(controller.isLoadingMore ? "불러오는 중…" : "댓글 더 보기") {
                    Task { await controller.loadMore() }
                }
                .disabled(controller.isLoadingMore)
                .frame(maxWidth: .infinity)
            }
        } else if controller.loadError == nil {
            ProgressView().frame(maxWidth: .infinity)
        }
        if let error = controller.loadError {
            HStack {
                Text(error).font(.subheadline).foregroundStyle(.red)
                Button("다시 시도") { Task { await controller.load() } }
            }
        }
    }
}

private struct CommentRow: View {
    let comment: Domain.Comment
    @Bindable var controller: VideoCommentsController
    @State private var confirmsDelete = false
    @Environment(\.moderation) private var moderation

    private var isEditing: Bool { controller.editingID == comment.id }
    private var isBusy: Bool { controller.busyID == comment.id }

    var body: some View {
        VStack(alignment: .leading, spacing: 4) {
            HStack(spacing: 6) {
                NavigationLink(value: ChannelRoute(nickname: comment.author.nickname)) {
                    Text(comment.author.nickname).font(.subheadline.bold())
                }
                .buttonStyle(.plain)
                Text(TimeText.relative(comment.createdAt) + (comment.updatedAt == nil ? "" : " (수정됨)"))
                    .font(.caption)
                    .foregroundStyle(.secondary)
                Spacer()
                if moderation.canModerate(comment.author) {
                    Menu {
                        ModerationButtons(target: .comment(id: comment.id), owner: comment.author) {
                            controller.hideComments(by: comment.author.id)
                        }
                    } label: {
                        Image(systemName: "ellipsis")
                            .frame(width: 32, height: 24)
                            .foregroundStyle(.secondary)
                    }
                    .accessibilityLabel("댓글 신고·차단")
                }
                if controller.isMine(comment) && !isEditing {
                    Menu {
                        Button("수정", systemImage: "pencil") { controller.startEditing(comment) }
                        Button("삭제", systemImage: "trash", role: .destructive) { confirmsDelete = true }
                    } label: {
                        Image(systemName: "ellipsis")
                            .frame(width: 32, height: 24)
                    }
                    .accessibilityLabel("내 댓글 관리")
                    .disabled(isBusy)
                }
            }
            if isEditing {
                AppTextField("댓글", text: $controller.editDraft, axis: .vertical)
                    .lineLimit(1...5)
                    .textFieldStyle(.roundedBorder)
                HStack {
                    if let error = VideoCommentsController.lengthError(controller.editDraft) {
                        Text(error).font(.footnote).foregroundStyle(.red)
                    }
                    Spacer()
                    Button("취소") { controller.cancelEditing() }
                    Button(isBusy ? "저장 중…" : "저장") {
                        Task {
                            await controller.saveEdit()
                            dismissKeyboard()
                        }
                    }
                        .buttonStyle(.borderedProminent)
                        .disabled(!controller.canSaveEdit)
                }
            } else {
                Text(comment.body)
                    .textSelection(.enabled)
            }
            if let error = controller.rowError, error.id == comment.id {
                Text(error.message).font(.footnote).foregroundStyle(.red)
            }
        }
        .confirmationDialog("댓글을 삭제할까요?", isPresented: $confirmsDelete, titleVisibility: .visible) {
            Button("삭제", role: .destructive) { Task { await controller.delete(comment) } }
        }
    }
}
