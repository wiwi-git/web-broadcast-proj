import Foundation

/// 동영상 업로드를 백그라운드 URLSession으로 보낸다. 업로드 중 앱을 나가거나 iOS가 앱을 멈춰도 시스템이 끝까지 보낸다.
///
/// 실기기 확인 12-21: 일반 URLSession으로 보낼 때는 업로드 중 홈으로 나갔다 오면 연결이 끊겨
/// "서버에 연결하지 못했습니다"가 떴다.
///
/// - 앱이 살아 있으면(멈췄다 돌아온 경우 포함) `upload`를 기다리던 쪽이 그대로 응답을 받는다.
/// - 앱이 꺼진 사이에 끝나면 응답을 받을 곳이 없다. 그래도 서버에는 동영상이 생긴다(내 정보 → 내 동영상에 보인다).
///   iOS가 앱을 다시 깨우면 남은 본문 파일을 지운다(`taskDescription`에 경로를 적어 둔다).
/// - 사용자가 앱 전환기에서 앱을 위로 밀어 끄면 iOS가 업로드도 취소한다.
public final class BackgroundUploader: NSObject, URLSessionDataDelegate, @unchecked Sendable {
    public static let identifier = "dev.duse.live.app.upload"
    public static let shared = BackgroundUploader()

    private struct Pending {
        let continuation: CheckedContinuation<(Foundation.Data, HTTPURLResponse), any Error>
        let progress: @Sendable (Int64, Int64) -> Void
        var body = Foundation.Data()
    }

    /// pending과 finishEvents는 URLSession 위임 큐와 호출한 쪽에서 함께 건드리므로 잠근다
    private let lock = NSLock()
    private var pending: [Int: Pending] = [:]
    private var finishEvents: (@Sendable () -> Void)?
    private var session: URLSession!

    private override init() {
        super.init()
        let configuration = URLSessionConfiguration.background(withIdentifier: Self.identifier)
        // 전원·Wi-Fi를 기다리지 않고 바로 보낸다
        configuration.isDiscretionary = false
        // 앱이 꺼진 사이에 끝나도 앱을 깨워 알린다
        configuration.sessionSendsLaunchEvents = true
        // 쿠키는 CookieJar가 요청 헤더로 붙인다 (URLSessionTransport와 같다)
        configuration.httpCookieStorage = nil
        configuration.httpShouldSetCookies = false
        configuration.httpCookieAcceptPolicy = .never
        session = URLSession(configuration: configuration, delegate: self, delegateQueue: nil)
    }

    /// 파일을 본문으로 보낸다. 백그라운드 세션은 파일에서만 올릴 수 있다.
    /// 기다리는 Task가 취소되면(업로드 화면을 닫음) 업로드도 취소한다
    public func upload(
        _ request: URLRequest, fromFile file: URL, progress: @escaping @Sendable (Int64, Int64) -> Void
    ) async throws -> (Foundation.Data, HTTPURLResponse) {
        let task = session.uploadTask(with: request, fromFile: file)
        task.taskDescription = file.path
        return try await withTaskCancellationHandler {
            try await withCheckedThrowingContinuation { continuation in
                lock.withLock { pending[task.taskIdentifier] = Pending(continuation: continuation, progress: progress) }
                task.resume()
            }
        } onCancel: {
            task.cancel()
        }
    }

    /// AppDelegate의 handleEventsForBackgroundURLSession에서 부른다. 남은 알림을 다 받으면 completion을 부른다
    public func handleEvents(completion: @escaping @Sendable () -> Void) {
        lock.withLock { finishEvents = completion }
    }

    // MARK: - URLSession 위임

    public func urlSession(
        _ session: URLSession, task: URLSessionTask, didSendBodyData bytesSent: Int64, totalBytesSent: Int64,
        totalBytesExpectedToSend: Int64
    ) {
        let progress = lock.withLock { pending[task.taskIdentifier]?.progress }
        progress?(totalBytesSent, totalBytesExpectedToSend)
    }

    public func urlSession(_ session: URLSession, dataTask: URLSessionDataTask, didReceive data: Foundation.Data) {
        lock.withLock { pending[dataTask.taskIdentifier]?.body.append(data) }
    }

    public func urlSession(_ session: URLSession, task: URLSessionTask, didCompleteWithError error: (any Error)?) {
        guard let done = lock.withLock({ pending.removeValue(forKey: task.taskIdentifier) }) else {
            // 앱이 꺼진 사이에 끝난 업로드: 기다리는 쪽이 없다. 남은 본문 파일만 지운다
            if let path = task.taskDescription {
                try? FileManager.default.removeItem(atPath: path)
            }
            return
        }
        if let error {
            done.continuation.resume(throwing: error)
        } else if let response = task.response as? HTTPURLResponse {
            done.continuation.resume(returning: (done.body, response))
        } else {
            done.continuation.resume(throwing: URLError(.badServerResponse))
        }
    }

    public func urlSessionDidFinishEvents(forBackgroundURLSession session: URLSession) {
        guard let completion = lock.withLock({ () -> (@Sendable () -> Void)? in
            defer { finishEvents = nil }
            return finishEvents
        }) else { return }
        DispatchQueue.main.async { completion() }
    }
}
