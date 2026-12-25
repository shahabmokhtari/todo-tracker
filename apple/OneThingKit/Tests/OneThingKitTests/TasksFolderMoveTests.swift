import XCTest
@testable import OneThingKit

final class TasksFolderMoveTests: XCTestCase {
    private var root: URL!
    private var current: URL { root.appendingPathComponent("current") }
    private var picked: URL { root.appendingPathComponent("picked") }

    override func setUpWithError() throws {
        root = FileManager.default.temporaryDirectory.appendingPathComponent("folder-move-\(UUID().uuidString)")
        for folder in [current.appendingPathComponent("Work"), picked] {
            try FileManager.default.createDirectory(at: folder, withIntermediateDirectories: true)
        }
        try Data("mine".utf8).write(to: current.appendingPathComponent("Work/Task.md"))
    }

    override func tearDown() { try? FileManager.default.removeItem(at: root) }

    private func text(_ url: URL) -> String? { try? String(contentsOf: url, encoding: .utf8) }

    func testAnEmptyFolderGetsACopyAndTheOldFolderStays() throws {
        try Data().write(to: picked.appendingPathComponent(".DS_Store"))
        XCTAssertEqual(try TasksFolderMove.prepare(current: current, picked: picked), .copied)
        XCTAssertEqual(text(picked.appendingPathComponent("Work/Task.md")), "mine")
        XCTAssertEqual(text(current.appendingPathComponent("Work/Task.md")), "mine")
    }

    func testAFolderWithTasksIsOpenedAsItIs() throws {
        try FileManager.default.createDirectory(at: picked.appendingPathComponent("Work"), withIntermediateDirectories: true)
        try Data("theirs".utf8).write(to: picked.appendingPathComponent("Work/Task.md"))
        XCTAssertEqual(try TasksFolderMove.prepare(current: current, picked: picked), .opened)
        XCTAssertEqual(text(picked.appendingPathComponent("Work/Task.md")), "theirs")
    }

    func testNothingToCopyYetJustOpensTheFolder() throws {
        XCTAssertEqual(try TasksFolderMove.prepare(current: root.appendingPathComponent("none"), picked: picked), .opened)
    }
}
