// swift-tools-version: 6.0
// Duse Live iOS 앱의 Model·Controller 층. SwiftUI View는 앱 타깃(xcode-proj/app/app)에 있다.
// 의존은 안쪽으로만 간다: Controllers → UseCases → Domain ← Data, Domain ← LiveMedia. 모듈로 나눠 두어 거꾸로 import하면 빌드가 실패한다.
import PackageDescription

let package = Package(
    name: "DuseLiveKit",
    platforms: [.iOS(.v17), .macOS(.v14)],
    products: [
        .library(name: "Domain", targets: ["Domain"]),
        .library(name: "Data", targets: ["Data"]),
        .library(name: "Controllers", targets: ["Controllers"]),
        .library(name: "LiveMedia", targets: ["LiveMedia"]),
    ],
    dependencies: [
        // Google libwebrtc 바이너리 (spec: 2026-12-19 결정). Chromium 판을 올릴 때 이 숫자만 바꾼다
        .package(url: "https://github.com/stasel/WebRTC.git", exact: "159.0.0"),
    ],
    targets: [
        // Entity와 Repository 프로토콜. Foundation만 쓴다
        .target(name: "Domain"),
        // 서버 API(URLSession)와 DTO, Repository 구현
        .target(name: "Data", dependencies: ["Domain"]),
        // 화면마다 상태와 동작을 가진 Controller. Repository 프로토콜만 안다
        // 여러 Repository와 송출기를 엮는 흐름 (방송 시작·종료 등). 로직이 있는 곳에만 둔다
        .target(name: "UseCases", dependencies: ["Domain"]),
        .target(name: "Controllers", dependencies: ["Domain", "UseCases"]),
        // 라이브 미디어(WebRTC). WHEP 시청, WHIP 송출(06)과 영상을 그리는 View. WebRTC는 이 모듈 밖으로 나가지 않는다
        .target(name: "LiveMedia", dependencies: ["Domain", .product(name: "WebRTC", package: "WebRTC")]),
        .testTarget(name: "DataTests", dependencies: ["Data", "Domain"]),
        .testTarget(name: "ControllersTests", dependencies: ["Controllers", "Domain"]),
        .testTarget(name: "UseCasesTests", dependencies: ["UseCases", "Domain"]),
        .testTarget(name: "LiveMediaTests", dependencies: ["LiveMedia", "Domain"]),
    ]
)
