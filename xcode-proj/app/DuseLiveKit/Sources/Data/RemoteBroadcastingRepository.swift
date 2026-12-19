import Domain
import Foundation

/// 서버 API로 방송을 만들고 동시 송출 설정을 다룬다
public struct RemoteBroadcastingRepository: BroadcastingRepository {
    private let client: APIClient

    public init(client: APIClient) {
        self.client = client
    }

    public func start(title: String, simulcast: Bool) async throws(RepositoryError) -> BroadcastStartResult {
        let (data, response) = try await client.exchange(
            .post, "/api/broadcasts", json: StartDTO(title: title, simulcast: simulcast))
        // 진행 중인 내 방송이 있으면 409와 그 방송의 ID가 온다
        if response.statusCode == 409,
           let problem = try? JSONDecoder().decode(ConflictDTO.self, from: data), let id = problem.activeBroadcastId
        {
            return .blocked(activeBroadcastID: id, message: problem.detail ?? "진행 중인 방송이 있습니다.")
        }
        let body = try APIClient.check(data, response)
        guard let dto = try? JSONDecoder.api.decode(StartedDTO.self, from: body),
              let whip = client.config.resolve(dto.whipUrl),
              var components = URLComponents(url: whip, resolvingAgainstBaseURL: false)
        else { throw .invalidResponse }
        // 미디어 서버(MediaMTX)는 스트림 키를 주소의 key로 받는다 (Dioxus 앱과 같다)
        components.queryItems = (components.queryItems ?? []) + [URLQueryItem(name: "key", value: dto.streamKey)]
        guard let publishURL = components.url else { throw .invalidResponse }
        return .started(StartedBroadcast(broadcast: dto.broadcast.toEntity(client), publishURL: publishURL))
    }

    public func fetchSimulcast() async throws(RepositoryError) -> SimulcastSetting {
        try await client.get("/api/simulcast", as: SimulcastDTO.self).entity
    }

    public func saveYouTubeKey(_ key: String) async throws(RepositoryError) -> SimulcastSetting {
        try await client.send(.put, "/api/simulcast/youtube-key", json: KeyDTO(key: key), as: SimulcastDTO.self).entity
    }

    public func deleteYouTubeKey() async throws(RepositoryError) {
        try await client.send(.delete, "/api/simulcast/youtube-key", json: Optional<KeyDTO>.none)
    }
}

// MARK: - DTO

struct StartDTO: Encodable {
    let title: String
    let simulcast: Bool
}

struct StartedDTO: Decodable {
    let broadcast: BroadcastDTO
    let streamKey: String
    let whipUrl: String
}

struct ConflictDTO: Decodable {
    let detail: String?
    let activeBroadcastId: String?
}

struct SimulcastDTO: Decodable {
    let available: Bool
    let youtubeKeyLast4: String?
    let onByDefault: Bool

    var entity: SimulcastSetting {
        SimulcastSetting(available: available, youtubeKeyLast4: youtubeKeyLast4, onByDefault: onByDefault)
    }
}

struct KeyDTO: Encodable {
    let key: String
}
