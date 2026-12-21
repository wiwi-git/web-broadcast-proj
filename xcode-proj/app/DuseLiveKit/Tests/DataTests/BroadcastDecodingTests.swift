@testable import Data
import Domain
import Foundation
import Testing

@Suite struct BroadcastDecodingTests {
    private let client = APIClient(config: .production, cookies: CookieJar(vault: InMemoryCookieVault()))

    @Test func decodesTheBroadcastListAndResolvesMediaPaths() throws {
        let json = """
        {
          "live": [{
            "id": "b1", "title": "켜진 방송", "status": "LIVE",
            "owner": { "id": "u1", "nickname": "duse", "channelName": "DuseLive 공식" },
            "createdAt": "2026-12-19T07:00:00.123Z",
            "startedAt": "2026-12-19T07:00:05Z",
            "endedAt": null,
            "playbackUrl": "/hls/live/b1/index.m3u8",
            "webrtcUrl": "/whip/live/b1/whep",
            "viewerCount": 12
          }],
          "recentlyEnded": []
        }
        """
        let dto = try JSONDecoder.api.decode(BroadcastListDTO.self, from: Data(json.utf8))
        let broadcast = dto.live[0].toEntity(client)

        #expect(broadcast.status == .live)
        #expect(broadcast.owner.channelName == "DuseLive 공식")
        #expect(broadcast.startedAt != nil)
        #expect(broadcast.playbackURL?.absoluteString == "https://live.duse.dev/hls/live/b1/index.m3u8")
        #expect(broadcast.webRTCURL?.absoluteString == "https://live.duse.dev/whip/live/b1/whep")
        #expect(broadcast.viewerCount == 12)
    }

    @Test func viewerCountIsMissingFromOlderServersAndEndedBroadcasts() throws {
        // 시청 인원이 없는 서버(배포 전)나 끝난 방송의 응답도 읽는다
        let json = """
        {"id": "b2", "title": "끝난 방송", "status": "ENDED",
         "owner": { "id": "u1", "nickname": "duse", "channelName": "duse" },
         "createdAt": "2026-12-19T07:00:00Z", "startedAt": null, "endedAt": "2026-12-19T08:00:00Z",
         "playbackUrl": null, "webrtcUrl": null}
        """
        let broadcast = try JSONDecoder.api.decode(BroadcastDTO.self, from: Data(json.utf8)).toEntity(client)
        #expect(broadcast.viewerCount == nil)
    }

    @Test func readsTheProblemDetailMessage() {
        let body = Data(#"{"status":400,"detail":"제목을 입력해 주세요."}"#.utf8)
        #expect(APIClient.error(status: 400, body: body) == .server(status: 400, message: "제목을 입력해 주세요."))
        #expect(APIClient.error(status: 401, body: Data()) == .unauthorized)
        #expect(APIClient.error(status: 502, body: Data("<html>".utf8)) == .server(status: 502, message: nil))
    }
}
