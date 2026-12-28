// swift-tools-version: 5.9
import PackageDescription

let package = Package(
    name: "FellixChat",
    platforms: [.iOS(.v15)],
    products: [.library(name: "FellixChat", targets: ["FellixChat"])],
    targets: [
        .target(name: "FellixChat", path: "ios/Sources/FellixChat", resources: [.copy("PrivacyInfo.xcprivacy")]),
        .testTarget(name: "FellixChatTests", dependencies: ["FellixChat"], path: "ios/Tests/FellixChatTests"),
    ]
)
