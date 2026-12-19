import Domain
import Foundation

/// /api/push/devices (지금 앱 api/mod.rs의 register_push_device와 같다)
public struct RemotePushRepository: PushRepository {
    private let client: APIClient

    public init(client: APIClient) {
        self.client = client
    }

    public func register(deviceToken: String) async throws(RepositoryError) {
        try await client.send(.put, "/api/push/devices", json: Optional(PushDeviceDTO(token: deviceToken)))
    }

    public func unregister(deviceToken: String) async throws(RepositoryError) {
        try await client.send(.delete, "/api/push/devices", json: Optional(PushDeviceDTO(token: deviceToken)))
    }
}

struct PushDeviceDTO: Encodable {
    let token: String
    var platform = "IOS"
}
