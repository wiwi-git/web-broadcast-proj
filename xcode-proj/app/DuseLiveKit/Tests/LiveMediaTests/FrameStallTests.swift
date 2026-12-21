import Foundation
import LiveMedia
import Testing

@Suite struct FrameStallTests {
    private let start = Date(timeIntervalSince1970: 1_000)

    @Test func saysNothingBeforeTheFirstFrame() {
        #expect(!FrameStall.isStalled(lastFrameAt: nil, now: start.addingTimeInterval(60)))
    }

    @Test func saysStalledOnlyAfterTheThreshold() {
        #expect(!FrameStall.isStalled(lastFrameAt: start, now: start.addingTimeInterval(FrameStall.threshold - 0.1)))
        #expect(FrameStall.isStalled(lastFrameAt: start, now: start.addingTimeInterval(FrameStall.threshold)))
    }
}
