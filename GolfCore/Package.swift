// swift-tools-version: 6.2
import PackageDescription

let package = Package(
    name: "GolfCore",
    platforms: [.iOS(.v26), .macOS(.v26)],
    products: [.library(name: "GolfCore", targets: ["GolfCore"])],
    targets: [
        .target(name: "GolfCore"),
        .testTarget(name: "GolfCoreTests", dependencies: ["GolfCore"]),
    ]
)
