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

    func testAFolderInsideTheTasksFolderIsRefusedAndNothingIsCopied() throws {
        let inside = current.appendingPathComponent("New")
        try FileManager.default.createDirectory(at: inside, withIntermediateDirectories: true)
        XCTAssertThrowsError(try TasksFolderMove.prepare(current: current, picked: inside)) {
            XCTAssertEqual($0 as? TasksFolderMove.InsideTasksFolder, TasksFolderMove.InsideTasksFolder())
        }
        XCTAssertEqual(try FileManager.default.contentsOfDirectory(atPath: inside.path), [])
        XCTAssertEqual(text(current.appendingPathComponent("Work/Task.md")), "mine")
    }

    func testAnEmptyFolderGetsACopyAndTheOldFolderStays() throws {
        try Data().write(to: picked.appendingPathComponent(".DS_Store"))
        XCTAssertEqual(try TasksFolderMove.prepare(current: current, picked: picked), .copied)
        XCTAssertEqual(text(picked.appendingPathComponent("Work/Task.md")), "mine")
        XCTAssertEqual(text(current.appendingPathComponent("Work/Task.md")), "mine")
    }

    func testAFolderWithTasksIsOpenedAsItIs() throws {
        for folder in ["Work", ".onething"] {
            try FileManager.default.createDirectory(at: picked.appendingPathComponent(folder), withIntermediateDirectories: true)
        }
        try Data("{}".utf8).write(to: picked.appendingPathComponent(".onething/config.json"))
        try Data("theirs".utf8).write(to: picked.appendingPathComponent("Work/Task.md"))
        XCTAssertEqual(try TasksFolderMove.prepare(current: current, picked: picked), .opened)
        XCTAssertEqual(text(picked.appendingPathComponent("Work/Task.md")), "theirs")
    }

    func testAFolderOfOtherNotesIsLeftAloneAndSaysSo() throws {
        try Data("a note".utf8).write(to: picked.appendingPathComponent("Note.md"))
        XCTAssertEqual(try TasksFolderMove.prepare(current: current, picked: picked), .openedOther)
        XCTAssertEqual(try FileManager.default.contentsOfDirectory(atPath: picked.path), ["Note.md"])
    }

    func testNothingToCopyYetStartsEmpty() throws {
        XCTAssertEqual(try TasksFolderMove.prepare(current: root.appendingPathComponent("none"), picked: picked), .startedEmpty)
    }

    func testAFolderThatCantBeOpenedIsNeverStoodInForByAnOlderOne() throws {
        XCTAssertEqual(try TasksFolderMove.prepare(current: nil, picked: picked), .startedEmpty)
        XCTAssertEqual(try FileManager.default.contentsOfDirectory(atPath: picked.path), [])
    }
}
