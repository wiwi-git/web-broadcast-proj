import Foundation

/// 새 화면이 한동안 안 들어오는지. 방송자가 앱을 나가면(홈, 잠금) 송출이 멈추지만 방송은 LIVE로 남아
/// 시청 화면이 마지막 장면에서 멈춘다. 그때 시청자에게 알린다 (실기기 확인 12-20)
public enum FrameStall {
    /// 이만큼 새 화면이 없으면 멈춘 것으로 본다. 화면은 초당 수십 장 오므로 네트워크가 잠깐 늦는 정도로는 넘지 않는다
    public static let threshold: TimeInterval = 3

    /// 한 장이라도 받은 뒤에만 멈춤을 알린다(처음 연결하는 중은 "연결하는 중…"이 따로 나온다)
    public static func isStalled(lastFrameAt: Date?, now: Date, threshold: TimeInterval = threshold) -> Bool {
        guard let lastFrameAt else { return false }
        return now.timeIntervalSince(lastFrameAt) >= threshold
    }
}
