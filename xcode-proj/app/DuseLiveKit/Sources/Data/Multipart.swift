import Foundation

/// multipart/form-data 본문을 임시 파일로 쓴다. 영상 파일은 1MB씩 옮겨 메모리에 다 올리지 않는다
struct MultipartBody {
    let boundary = "DuseLive-\(UUID().uuidString)"

    var contentType: String { "multipart/form-data; boundary=\(boundary)" }

    /// fields를 먼저, 파일을 마지막에 쓴다. 다 쓴 임시 파일의 주소를 돌려준다
    func write(fields: [(String, String)], fileField: String, fileName: String, mimeType: String, file: URL) throws -> URL {
        let output = FileManager.default.temporaryDirectory.appending(path: "upload-\(UUID().uuidString).multipart")
        FileManager.default.createFile(atPath: output.path, contents: nil)
        let writer = try FileHandle(forWritingTo: output)
        defer { try? writer.close() }

        for (name, value) in fields {
            try writer.write(contentsOf: Data(
                "--\(boundary)\r\nContent-Disposition: form-data; name=\"\(Self.escape(name))\"\r\n\r\n\(value)\r\n".utf8))
        }
        try writer.write(contentsOf: Data(("--\(boundary)\r\n"
            + "Content-Disposition: form-data; name=\"\(Self.escape(fileField))\"; filename=\"\(Self.escape(fileName))\"\r\n"
            + "Content-Type: \(mimeType)\r\n\r\n").utf8))
        let reader = try FileHandle(forReadingFrom: file)
        defer { try? reader.close() }
        while let chunk = try reader.read(upToCount: 1024 * 1024), !chunk.isEmpty {
            try writer.write(contentsOf: chunk)
        }
        try writer.write(contentsOf: Data("\r\n--\(boundary)--\r\n".utf8))
        return output
    }

    /// 따옴표와 줄바꿈이 이름을 깨뜨리지 않게 한다
    private static func escape(_ text: String) -> String {
        text.replacingOccurrences(of: "\"", with: "%22")
            .replacingOccurrences(of: "\r", with: "%0D")
            .replacingOccurrences(of: "\n", with: "%0A")
    }
}
