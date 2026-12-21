import Domain
import Foundation

/// 서버의 /api/auth로 로그인과 계정을 다룬다 (ADR-0003)
public struct RemoteAuthRepository: AuthRepository {
    private let client: APIClient

    public init(client: APIClient) {
        self.client = client
    }

    public func currentMember() async throws(RepositoryError) -> Member? {
        try await client.get("/api/auth/me", as: MaybeUserDTO.self).user?.entity
    }

    public func logIn(email: String, password: String) async throws(RepositoryError) -> Member {
        try await client.send(.post, "/api/auth/login", json: LogInDTO(email: email, password: password), as: UserDTO.self).user.entity
    }

    public func signUp(_ form: SignUpForm) async throws(RepositoryError) -> Member {
        let body = SignUpDTO(email: form.email, password: form.password, nickname: form.nickname, agreeTerms: form.agreesToTerms)
        return try await client.send(.post, "/api/auth/signup", json: body, as: UserDTO.self).user.entity
    }

    public func logOut() async throws(RepositoryError) {
        // 서버가 실패해도(이미 세션이 끝났거나 연결이 끊겨도) 이 기기에서는 로그아웃한다
        defer { client.cookies.removeAll() }
        try await client.send(.post, "/api/auth/logout", json: Optional<LogInDTO>.none)
    }

    public func resendVerificationMail() async throws(RepositoryError) {
        try await client.send(.post, "/api/auth/verify-email/resend", json: Optional<LogInDTO>.none)
    }

    public func changePassword(current: String, new: String) async throws(RepositoryError) {
        try await client.send(.post, "/api/auth/password", json: PasswordChangeDTO(currentPassword: current, newPassword: new))
    }

    public func withdraw(password: String) async throws(RepositoryError) {
        try await client.send(.post, "/api/auth/withdraw", json: WithdrawDTO(password: password))
        client.cookies.removeAll()
    }
}

// MARK: - DTO

struct MemberDTO: Decodable {
    let id: String
    let email: String
    let nickname: String
    let admin: Bool?
    let emailVerified: Bool?

    var entity: Member {
        Member(id: id, email: email, nickname: nickname, isAdmin: admin ?? false, isEmailVerified: emailVerified ?? false)
    }
}

struct MaybeUserDTO: Decodable {
    let user: MemberDTO?
}

struct UserDTO: Decodable {
    let user: MemberDTO
}

struct LogInDTO: Encodable {
    let email: String
    let password: String
}

struct SignUpDTO: Encodable {
    let email: String
    let password: String
    let nickname: String
    let agreeTerms: Bool
}

struct PasswordChangeDTO: Encodable {
    let currentPassword: String
    let newPassword: String
}

struct WithdrawDTO: Encodable {
    let password: String
}
