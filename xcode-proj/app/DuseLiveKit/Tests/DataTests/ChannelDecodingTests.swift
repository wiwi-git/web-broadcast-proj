@testable import Data
import Domain
import Foundation
import Testing

@Suite struct ChannelDecodingTests {
    let client = APIClient(config: .production, cookies: CookieJar(vault: InMemoryCookieVault()))

    @Test func readsAChannelWithoutTheBlockedField() throws {
        let json = """
            {"owner":{"id":"u2","nickname":"host","channelName":"호스트 채널"},"createdAt":"2026-11-01T00:00:00Z",
            "live":null,"videos":{"items":[],"page":0,"totalPages":0,"totalItems":0},"followerCount":3,"following":true}
            """
        let channel = try JSONDecoder.api.decode(ChannelDTO.self, from: Data(json.utf8)).toEntity(client)
        #expect(channel.owner.channelName == "호스트 채널")
        #expect(channel.following)
        #expect(!channel.blocked)
        #expect(channel.live == nil)
    }

    @Test func readsBlockedUsers() throws {
        let json = #"[{"user":{"id":"u2","nickname":"host","channelName":"c"},"blockedAt":"2026-12-19T01:02:03.456Z"}]"#
        let list = try JSONDecoder.api.decode([BlockedUserDTO].self, from: Data(json.utf8))
        #expect(list.first?.user.nickname == "host")
    }
}
