@testable import Data
import Domain
import Foundation
import Testing

@Suite struct VideoDecodingTests {
    private let client = APIClient(
        config: ServerConfig(
            apiOrigin: URL(string: "https://live.duse.dev")!, hlsOrigin: URL(string: "https://live.duse.dev/hls")!,
            whipOrigin: URL(string: "https://live.duse.dev/whip")!, webOrigin: URL(string: "https://live.duse.dev")!),
        cookies: CookieJar(vault: InMemoryCookieVault()))

    @Test func readsAPublishedVideoWithMediaURLsOnTheAPIServer() throws {
        let json = """
            {"items":[{"id":"v1","title":"첫 영상","description":"","status":"PUBLISHED",
            "owner":{"id":"u1","nickname":"duse","channelName":"duse"},"durationSeconds":156.27,
            "createdAt":"2026-12-19T08:00:00.123Z","playbackUrl":"/media/v1/master.m3u8","thumbnailUrl":"/media/v1/thumbnail.jpg"},
            {"id":"v2","title":"처리 중","description":null,"status":"PROCESSING",
            "owner":{"id":"u1","nickname":"duse","channelName":"duse"},"durationSeconds":null,
            "createdAt":"2026-12-19T09:00:00Z","playbackUrl":null,"thumbnailUrl":null}],
            "page":0,"totalPages":3,"totalItems":41}
            """
        let page = try JSONDecoder.api.decode(VideoPageDTO.self, from: Foundation.Data(json.utf8))
        let videos = page.items.map { $0.toEntity(client) }

        #expect(videos[0].status == .published)
        #expect(videos[0].description == nil)
        #expect(videos[0].duration == 156.27)
        #expect(videos[0].playbackURL?.absoluteString == "https://live.duse.dev/media/v1/master.m3u8")
        #expect(videos[1].status == .processing)
        #expect(videos[1].playbackURL == nil)
        #expect(VideoPage(items: videos, page: page.page, totalPages: page.totalPages).hasNext)
    }

    @Test func readsACommentPage() throws {
        let json = """
            {"items":[{"id":"c1","body":"좋아요","author":{"id":"u2","nickname":"시청자","channelName":"viewer"},
            "createdAt":"2026-12-19T08:00:00Z","updatedAt":"2026-12-19T08:05:00Z"}],"nextCursor":null,"totalCount":1}
            """
        let page = try JSONDecoder.api.decode(CommentPageDTO.self, from: Foundation.Data(json.utf8))
        #expect(page.items.first?.entity.updatedAt != nil)
        #expect(page.nextCursor == nil)
    }

    @Test func encodesIDsAsOnePathSegment() {
        #expect("a/b c".pathEncoded == "a%2Fb%20c")
        #expect(CommentTarget.broadcast(id: "b1").path == "/api/broadcasts/b1/comments")
    }
}

@Suite struct MasterPlaylistTests {
    @Test func listsQualitiesHighestFirst() {
        let playlist = """
            #EXTM3U
            #EXT-X-VERSION:6
            #EXT-X-STREAM-INF:BANDWIDTH=800000,RESOLUTION=640x360,CODECS="avc1.4d401e,mp4a.40.2"
            360p/index.m3u8
            #EXT-X-STREAM-INF:BANDWIDTH=5000000,RESOLUTION=1920x1080,CODECS="avc1.640028,mp4a.40.2"
            1080p/index.m3u8
            #EXT-X-STREAM-INF:BANDWIDTH=2800000,RESOLUTION=1280x720,CODECS="avc1.4d401f,mp4a.40.2"
            720p/index.m3u8
            """
        #expect(MasterPlaylist.qualities(in: playlist).map(\.label) == ["1080p", "720p", "360p"])
    }

    @Test func namesPortraitVideosByTheShortSide() {
        let playlist = """
            #EXT-X-STREAM-INF:BANDWIDTH=5000000,RESOLUTION=1080x1920
            a.m3u8
            #EXT-X-STREAM-INF:BANDWIDTH=2800000,RESOLUTION=720x1280
            b.m3u8
            """
        let qualities = MasterPlaylist.qualities(in: playlist)
        #expect(qualities.map(\.label) == ["1080p", "720p"])
        #expect(qualities.first?.height == 1920)
    }

    @Test func offersNoChoiceForASingleQuality() {
        #expect(MasterPlaylist.qualities(in: "#EXT-X-STREAM-INF:BANDWIDTH=1,RESOLUTION=640x360\na.m3u8").isEmpty)
        #expect(MasterPlaylist.qualities(in: "not a playlist").isEmpty)
    }
}
