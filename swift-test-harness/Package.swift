// swift-tools-version: 6.0
import PackageDescription

let package = Package(
    name: "SwiftTestHarness",
    platforms: [
        .macOS(.v15),
    ],
    dependencies: [
        .package(name: "Zip", path: exportPackagePath)
    ],
    targets: [
        .testTarget(
            name: "SwiftTestHarnessTests",
            dependencies: [
                .product(name: "ZipLibrary", package: "Zip")
            ],
            linkerSettings: [
                .unsafeFlags([
                    "-L", exportArchivePath,
                    "-lZip",
                ]),
            ]
        ),
    ],
    swiftLanguageModes: [.v6]
)
