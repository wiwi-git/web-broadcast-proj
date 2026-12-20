import Domain
import Foundation

/// 서버 API로 동영상을 다루는 VideoRepository
public struct RemoteVideoRepository: VideoRepository {
    private let client: APIClient

    public init(client: APIClient) {
        self.client = client
    }

    public func fetchPage(_ page: Int) async throws(RepositoryError) -> VideoPage {
        let dto = try await client.get("/api/videos?page=\(page)", as: VideoPageDTO.self)
        return VideoPage(items: dto.items.map { $0.toEntity(client) }, page: dto.page, totalPages: dto.totalPages)
    }

    public func fetchMine(page: Int) async throws(RepositoryError) -> VideoPage {
        let dto = try await client.get("/api/videos/mine?page=\(page)", as: VideoPageDTO.self)
        return VideoPage(items: dto.items.map { $0.toEntity(client) }, page: dto.page, totalPages: dto.totalPages)
    }

    public func fetchVideo(id: String) async throws(RepositoryError) -> Video {
        try await client.get("/api/videos/\(id.pathEncoded)", as: VideoDTO.self).toEntity(client)
    }

    public func edit(id: String, title: String, description: String) async throws(RepositoryError) -> Video {
        try await client.send(
            .patch, "/api/videos/\(id.pathEncoded)", json: VideoEditDTO(title: title, description: description),
            as: VideoDTO.self
        ).toEntity(client)
    }

    public func delete(id: String) async throws(RepositoryError) {
        try await client.send(.delete, "/api/videos/\(id.pathEncoded)", json: Optional<VideoEditDTO>.none)
    }

    public func qualities(of playbackURL: URL) async throws(RepositoryError) -> [VideoQuality] {
        let data = try await client.get(absolute: playbackURL)
        guard let text = String(data: data, encoding: .utf8) else { throw .invalidResponse }
        return MasterPlaylist.qualities(in: text)
    }
}

/// HLS 마스터 재생목록(m3u8)에서 화질을 읽는다
enum MasterPlaylist {
    /// `#EXT-X-STREAM-INF`마다 RESOLUTION과 BANDWIDTH를 읽는다. 짧은 변이 같은 화질은 하나로 합치고,
    /// 화질이 둘 이상일 때만 높은 것부터 돌려준다 (하나면 고를 것이 없다)
    static func qualities(in text: String) -> [VideoQuality] {
        var byHeight: [Int: VideoQuality] = [:]
        for line in text.split(whereSeparator: \.isNewline) where line.hasPrefix("#EXT-X-STREAM-INF:") {
            let attributes = Self.attributes(String(line.dropFirst("#EXT-X-STREAM-INF:".count)))
            guard let resolution = attributes["RESOLUTION"]?.split(separator: "x"), resolution.count == 2,
                  let width = Int(resolution[0]), let height = Int(resolution[1])
            else { continue }
            let quality = VideoQuality(width: width, height: height, bandwidth: Int(attributes["BANDWIDTH"] ?? "") ?? 0)
            let key = min(width, height)
            if let existing = byHeight[key], existing.bandwidth >= quality.bandwidth { continue }
            byHeight[key] = quality
        }
        let sorted = byHeight.values.sorted(by: >)
        return sorted.count > 1 ? sorted : []
    }

    /// `A=1,B="x,y",C=2`처럼 따옴표 안의 쉼표는 나누지 않는다
    private static func attributes(_ list: String) -> [String: String] {
        var result: [String: String] = [:]
        var key = "", value = "", readingKey = true, quoted = false
        func flush() {
            if !key.isEmpty { result[key] = value }
            key = ""; value = ""; readingKey = true
        }
        for character in list {
            switch character {
            case "=" where readingKey: readingKey = false
            case "\"": quoted.toggle()
            case "," where !quoted: flush()
            default:
                if readingKey { key.append(character) } else { value.append(character) }
            }
        }
        flush()
        return result
    }
}

// MARK: - DTO

struct VideoDTO: Decodable {
    let id: String
    let title: String
    let description: String?
    let status: String
    let owner: UserSummaryDTO
    let durationSeconds: Double?
    let createdAt: Date
    let playbackUrl: String?
    let thumbnailUrl: String?

    func toEntity(_ client: APIClient) -> Video {
        Video(
            id: id,
            title: title,
            description: description.flatMap { $0.isEmpty ? nil : $0 },
            status: Self.status(status),
            owner: owner.entity,
            duration: durationSeconds,
            createdAt: createdAt,
            playbackURL: playbackUrl.flatMap(client.config.resolve),
            thumbnailURL: thumbnailUrl.flatMap(client.config.resolve)
        )
    }
}

extension VideoDTO {
    /// 서버는 PROCESSING, PUBLISHED, FAILED를 보낸다. 모르는 값은 실패로 본다
    static func status(_ raw: String) -> VideoStatus {
        switch raw {
        case "PUBLISHED": .published
        case "PROCESSING": .processing
        default: .failed
        }
    }
}

struct VideoPageDTO: Decodable {
    let items: [VideoDTO]
    let page: Int
    let totalPages: Int
}

struct VideoEditDTO: Encodable {
    let title: String
    let description: String
}

extension String {
    /// 주소의 경로 한 칸에 넣을 수 있게 바꾼다 (`/`도 바꾼다)
    var pathEncoded: String {
        addingPercentEncoding(withAllowedCharacters: .urlPathAllowed.subtracting(CharacterSet(charactersIn: "/"))) ?? self
    }
}
