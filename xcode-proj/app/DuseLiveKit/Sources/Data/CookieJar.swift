import Foundation
import Security

/// 서버가 준 쿠키(세션 `SESSION`, `XSRF-TOKEN`)를 갖고 있다가 요청에 붙인다 (ADR-0003).
///
/// URLSession의 기본 쿠키 저장소를 쓰지 않는다. Spring의 세션 쿠키는 만료 시각이 없는 세션 쿠키라서
/// 기본 저장소는 앱을 다시 켜면 버린다. 그러면 앱을 켤 때마다 로그인이 풀린다.
/// 그래서 쿠키를 여기서 직접 들고, 바뀔 때마다 CookieVault(기본은 키체인)에 적어 둔다.
/// 서버 세션은 마지막 요청 뒤 30분이 지나면 끝나므로 그 뒤에는 쿠키가 있어도 다시 로그인해야 한다.
public final class CookieJar: @unchecked Sendable {
    private let lock = NSLock()
    private var cookies: [HTTPCookie]
    private let vault: any CookieVault

    public init(vault: any CookieVault) {
        self.vault = vault
        self.cookies = Self.decode(vault.load())
    }

    /// 요청에 붙일 Cookie 헤더. 보낼 쿠키가 없으면 빈 사전
    func requestHeaders(for url: URL) -> [String: String] {
        HTTPCookie.requestHeaderFields(with: matching(url))
    }

    /// 이 주소로 보낼 쿠키 중 이름이 name인 것의 값
    func value(named name: String, for url: URL) -> String? {
        matching(url).first { $0.name == name }?.value
    }

    /// 응답의 Set-Cookie를 반영한다. 만료된 쿠키(Max-Age=0 등)는 지운다
    func store(from response: HTTPURLResponse, url: URL) {
        let headers = response.allHeaderFields.reduce(into: [String: String]()) { result, field in
            if let key = field.key as? String, let value = field.value as? String { result[key] = value }
        }
        let received = HTTPCookie.cookies(withResponseHeaderFields: headers, for: url)
        guard !received.isEmpty else { return }

        let now = Date()
        let saved: [HTTPCookie] = lock.withLock {
            for cookie in received {
                cookies.removeAll { $0.name == cookie.name && $0.domain == cookie.domain && $0.path == cookie.path }
                if let expires = cookie.expiresDate, expires <= now { continue }
                cookies.append(cookie)
            }
            return cookies
        }
        vault.save(Self.encode(saved))
    }

    /// 로그아웃할 때 서버 세션과 함께 앱의 쿠키도 버린다
    public func removeAll() {
        lock.withLock { cookies.removeAll() }
        vault.save(nil)
    }

    private func matching(_ url: URL) -> [HTTPCookie] {
        let now = Date()
        let host = url.host()?.lowercased() ?? ""
        let path = url.path().isEmpty ? "/" : url.path()
        let secure = url.scheme == "https"
        return lock.withLock {
            cookies.filter { cookie in
                if let expires = cookie.expiresDate, expires <= now { return false }
                if cookie.isSecure && !secure { return false }
                let domain = cookie.domain.lowercased()
                let domainMatches = domain.hasPrefix(".")
                    ? host == domain.dropFirst() || host.hasSuffix(domain)
                    : host == domain
                return domainMatches && path.hasPrefix(cookie.path)
            }
        }
    }

    // 쿠키는 속성 사전의 배열로 바꿔 property list로 적는다
    private static func encode(_ cookies: [HTTPCookie]) -> Foundation.Data? {
        let list = cookies.compactMap { cookie -> [String: Any]? in
            guard let properties = cookie.properties else { return nil }
            return Dictionary(uniqueKeysWithValues: properties.map { ($0.key.rawValue, $0.value) })
        }
        return try? PropertyListSerialization.data(fromPropertyList: list, format: .binary, options: 0)
    }

    private static func decode(_ data: Foundation.Data?) -> [HTTPCookie] {
        guard let data,
              let list = try? PropertyListSerialization.propertyList(from: data, format: nil) as? [[String: Any]]
        else { return [] }
        let now = Date()
        return list.compactMap { properties in
            let keyed = Dictionary(uniqueKeysWithValues: properties.map { (HTTPCookiePropertyKey($0.key), $0.value) })
            guard let cookie = HTTPCookie(properties: keyed) else { return nil }
            if let expires = cookie.expiresDate, expires <= now { return nil }
            return cookie
        }
    }
}

/// 쿠키를 앱 밖에 적어 두는 곳
public protocol CookieVault: Sendable {
    func load() -> Foundation.Data?
    /// nil이면 지운다
    func save(_ data: Foundation.Data?)
}

/// 세션 쿠키는 로그인 정보라서 파일이 아니라 키체인에 둔다. 이 기기에서만, 처음 잠금 해제 뒤부터 읽을 수 있다
public struct KeychainCookieVault: CookieVault {
    private let service = "dev.duse.live.app.cookies"
    private let account: String

    /// account는 서버마다 따로 두려고 서버 호스트를 쓴다 (로컬 서버와 운영 서버의 로그인이 섞이지 않게)
    public init(account: String) {
        self.account = account
    }

    public func load() -> Foundation.Data? {
        var query = baseQuery
        query[kSecReturnData as String] = true
        query[kSecMatchLimit as String] = kSecMatchLimitOne
        var result: AnyObject?
        guard SecItemCopyMatching(query as CFDictionary, &result) == errSecSuccess else { return nil }
        return result as? Foundation.Data
    }

    public func save(_ data: Foundation.Data?) {
        SecItemDelete(baseQuery as CFDictionary)
        guard let data else { return }
        var item = baseQuery
        item[kSecValueData as String] = data
        item[kSecAttrAccessible as String] = kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly
        SecItemAdd(item as CFDictionary, nil)
    }

    private var baseQuery: [String: Any] {
        [
            kSecClass as String: kSecClassGenericPassword,
            kSecAttrService as String: service,
            kSecAttrAccount as String: account,
        ]
    }
}

/// 메모리에만 둔다. 테스트와 미리보기용
public final class InMemoryCookieVault: CookieVault, @unchecked Sendable {
    private let lock = NSLock()
    private var data: Foundation.Data?

    public init(data: Foundation.Data? = nil) {
        self.data = data
    }

    public func load() -> Foundation.Data? { lock.withLock { data } }
    public func save(_ data: Foundation.Data?) { lock.withLock { self.data = data } }
}
