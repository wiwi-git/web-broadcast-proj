import Domain
import SwiftUI

/// 방송 카드 한 장. 지금 앱의 BroadcastCard(app/src/components/content_cards.rs)와 같은 내용이다:
/// LIVE·종료 표시, 제목, 채널 이름, 시작 또는 종료 시각
struct BroadcastCard: View {
    let broadcast: Broadcast

    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            LiveThumbnail(isLive: broadcast.isLive)
            Text(broadcast.title)
                .font(.headline)
                .lineLimit(2)
            Text(broadcast.owner.channelName)
                .font(.subheadline)
                .foregroundStyle(.secondary)
            if let when {
                Text(when)
                    .font(.footnote)
                    .foregroundStyle(.secondary)
            }
        }
        .opacity(broadcast.isLive ? 1 : 0.7)
        .accessibilityElement(children: .combine)
    }

    private var when: String? {
        if broadcast.isLive, let started = broadcast.startedAt {
            let start = "\(started.formatted(.relative(presentation: .named))) 시작"
            return broadcast.viewerCount.map { "\(start) · \(ViewerCountText.text($0))" } ?? start
        }
        if let ended = broadcast.endedAt {
            return "\(ended.formatted(date: .numeric, time: .shortened)) 종료"
        }
        return nil
    }
}

/// 방송은 썸네일이 없어서 16:9 빈 판에 LIVE·종료 표시만 둔다
private struct LiveThumbnail: View {
    let isLive: Bool

    var body: some View {
        RoundedRectangle(cornerRadius: 8)
            .fill(Color(white: 0.12))
            .aspectRatio(16 / 9, contentMode: .fit)
            .overlay(alignment: .topLeading) {
                Text(isLive ? "LIVE" : "종료")
                    .font(.caption.bold())
                    .padding(.horizontal, 6)
                    .padding(.vertical, 2)
                    .background(isLive ? Color.red : Color.black.opacity(0.6), in: .rect(cornerRadius: 4))
                    .padding(8)
            }
    }
}

/// 시청 인원 글. 웹(web/src/live/useViewerHeartbeat.ts의 viewerCountText)과 같다
enum ViewerCountText {
    static func text(_ count: Int) -> String {
        "\(count.formatted())명 시청 중"
    }
}
