// swift-tools-version: 6.0
// Duse Live iOS 앱의 Model·Controller 층. SwiftUI View는 앱 타깃(xcode-proj/app/app)에 있다.
// 의존은 안쪽으로만 간다: Controllers → Domain ← Data. 모듈로 나눠 두어 거꾸로 import하면 빌드가 실패한다.
import PackageDescription

let package = Package(
    name: "DuseLiveKit",
    platforms: [.iOS(.v17), .macOS(.v14)],
    products: [
        .library(name: "Domain", targets: ["Domain"]),
        .library(name: "Data", targets: ["Data"]),
        .library(name: "Controllers", targets: ["Controllers"]),
    ],
    targets: [
        // Entity와 Repository 프로토콜. Foundation만 쓴다
        .target(name: "Domain"),
        // 서버 API(URLSession)와 DTO, Repository 구현
        .target(name: "Data", dependencies: ["Domain"]),
        // 화면마다 상태와 동작을 가진 Controller. Repository 프로토콜만 안다
        .target(name: "Controllers", dependencies: ["Domain"]),
        .testTarget(name: "DataTests", dependencies: ["Data", "Domain"]),
        .testTarget(name: "ControllersTests", dependencies: ["Controllers", "Domain"]),
    ]
)
