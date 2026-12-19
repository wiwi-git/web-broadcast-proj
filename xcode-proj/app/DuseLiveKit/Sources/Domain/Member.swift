import Foundation

/// 로그인한 회원 본인 (서버의 MeResponse). 이메일은 본인과 운영자만 본다
public struct Member: Equatable, Sendable {
    public let id: String
    public let email: String
    public let nickname: String
    /// 운영자는 탈퇴할 수 없다
    public let isAdmin: Bool
    /// false면 방송·동영상 업로드·댓글을 할 수 없다. 메일의 인증 링크를 누르면 true가 된다
    public let isEmailVerified: Bool

    public init(id: String, email: String, nickname: String, isAdmin: Bool = false, isEmailVerified: Bool = true) {
        self.id = id
        self.email = email
        self.nickname = nickname
        self.isAdmin = isAdmin
        self.isEmailVerified = isEmailVerified
    }
}

/// 회원가입에 보내는 값
public struct SignUpForm: Equatable, Sendable {
    public var email: String
    public var password: String
    public var nickname: String
    /// 만 14세 이상이며 이용약관·개인정보처리방침에 동의함. false면 서버가 거절한다
    public var agreesToTerms: Bool

    public init(email: String, password: String, nickname: String, agreesToTerms: Bool) {
        self.email = email
        self.password = password
        self.nickname = nickname
        self.agreesToTerms = agreesToTerms
    }
}

/// 회원 정보 규칙. 서버(UserService)와 웹(web/src)과 같은 값이다. 최종 판단은 서버가 다시 한다
public enum AccountRules {
    public static let passwordLength = 8...64
    public static let nicknameLength = 2...20
    public static let emailMaxLength = 254

    /// 이메일 형식만 본다. 실제로 받을 수 있는 주소인지는 인증 메일로 확인한다
    public static func isValidEmail(_ email: String) -> Bool {
        let parts = email.split(separator: "@", omittingEmptySubsequences: false)
        guard email.count <= emailMaxLength, parts.count == 2 else { return false }
        let (local, domain) = (parts[0], parts[1])
        func plain(_ part: Substring) -> Bool { !part.isEmpty && !part.contains(where: \.isWhitespace) }
        guard plain(local), plain(domain), let dot = domain.firstIndex(of: ".") else { return false }
        return dot != domain.startIndex && domain.index(after: dot) != domain.endIndex
    }
}

/// 로그인과 계정
public protocol AuthRepository: Sendable {
    /// 로그인하지 않았으면 nil. 이 요청으로 CSRF 토큰 쿠키도 받는다
    func currentMember() async throws(RepositoryError) -> Member?
    func logIn(email: String, password: String) async throws(RepositoryError) -> Member
    /// 가입하면 바로 로그인된다. 인증 메일이 간다
    func signUp(_ form: SignUpForm) async throws(RepositoryError) -> Member
    /// 서버 세션을 끝내고 이 기기의 로그인 쿠키도 지운다
    func logOut() async throws(RepositoryError)
    /// 인증 메일을 다시 보낸다. 1분 안에 다시 보내면 429
    func resendVerificationMail() async throws(RepositoryError)
    /// 이 기기의 로그인은 그대로, 다른 기기는 로그아웃된다
    func changePassword(current: String, new: String) async throws(RepositoryError)
    /// 비밀번호가 맞으면 회원의 모든 것을 지우고 로그인이 끊긴다
    func withdraw(password: String) async throws(RepositoryError)
}
