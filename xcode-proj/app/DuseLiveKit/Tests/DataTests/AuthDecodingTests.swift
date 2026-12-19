@testable import Data
import Domain
import Foundation
import Testing

@Suite struct AuthDecodingTests {
    @Test func readsASignedOutAnswer() throws {
        let dto = try JSONDecoder.api.decode(MaybeUserDTO.self, from: Foundation.Data(#"{"user":null}"#.utf8))
        #expect(dto.user == nil)
    }

    @Test func readsTheMember() throws {
        let json = #"{"user":{"id":"u1","email":"a@duse.dev","nickname":"duse","admin":false,"emailVerified":true}}"#
        let member = try JSONDecoder.api.decode(MaybeUserDTO.self, from: Foundation.Data(json.utf8)).user?.entity
        #expect(member == Member(id: "u1", email: "a@duse.dev", nickname: "duse", isAdmin: false, isEmailVerified: true))
    }

    @Test func treatsMissingFlagsAsNotAdminAndNotVerified() throws {
        let json = #"{"user":{"id":"u1","email":"a@duse.dev","nickname":"duse"}}"#
        let member = try JSONDecoder.api.decode(UserDTO.self, from: Foundation.Data(json.utf8)).user.entity
        #expect(!member.isAdmin && !member.isEmailVerified)
    }

    @Test func sendsTheSignUpFieldsTheServerExpects() throws {
        let body = SignUpDTO(email: "a@duse.dev", password: "password1", nickname: "duse", agreeTerms: true)
        let object = try JSONSerialization.jsonObject(with: JSONEncoder().encode(body)) as? [String: Any]
        #expect(Set(object?.keys ?? [:].keys) == ["email", "password", "nickname", "agreeTerms"])
    }
}
