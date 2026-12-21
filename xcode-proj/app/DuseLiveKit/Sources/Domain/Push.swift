import Foundation

/// 팔로우한 Channel의 방송 시작 알림을 이 기기로 받는다 (server의 push 패키지, APNs)
public protocol PushRepository: Sendable {
    /// 같은 기기의 앞 회원 등록은 서버가 옮긴다
    func register(deviceToken: String) async throws(RepositoryError)
    func unregister(deviceToken: String) async throws(RepositoryError)
}
