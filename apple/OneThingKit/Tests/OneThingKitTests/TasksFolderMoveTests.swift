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

    /// Another app (a sync client, say) puts a file of the same name there while the tasks are being copied.
    private final class Racing: FileManager {
        var rival: URL?
        private func arrive() {
            guard let rival else { return }
            self.rival = nil
            try? createDirectory(at: rival.deletingLastPathComponent(), withIntermediateDirectories: true)
            try? Data("theirs".utf8).write(to: rival)
        }
        override func copyItem(at srcURL: URL, to dstURL: URL) throws { arrive(); try super.copyItem(at: srcURL, to: dstURL) }
        override func moveItem(at srcURL: URL, to dstURL: URL) throws { arrive(); try super.moveItem(at: srcURL, to: dstURL) }
    }

    func testAFileThatArrivesMeanwhileIsNeverRemoved() throws {
        let files = Racing()
        files.rival = picked.appendingPathComponent("Work/Theirs.md")
        XCTAssertThrowsError(try TasksFolderMove.prepare(current: current, picked: picked, files: files))
        XCTAssertEqual(text(picked.appendingPathComponent("Work/Theirs.md")), "theirs")
        XCTAssertEqual(try FileManager.default.subpathsOfDirectory(atPath: picked.path).sorted(), ["Work", "Work/Theirs.md"], "and nothing of ours is left")
        XCTAssertEqual(text(current.appendingPathComponent("Work/Task.md")), "mine")
    }

    /// One folder is in place already when the next one fails, and by then another app has worked in the first.
    private class FailingSecond: FileManager {
        var placed = 0
        var meanwhile: (() throws -> Void)?
        override func moveItem(at srcURL: URL, to dstURL: URL) throws {
            // Only the moves into the picked folder count: undoing may move things too.
            if srcURL.path.contains(".onething-copy-") && !dstURL.path.contains(".onething-copy-") {
                placed += 1
                if placed == 2 {
                    try meanwhile?()
                    throw CocoaError(.fileWriteOutOfSpace)
                }
            }
            try super.moveItem(at: srcURL, to: dstURL)
        }
    }

    /// Two folders with the same files in each, so it doesn't matter which one is placed first.
    @discardableResult
    private func failAfterTheFirstFolder(_ files: FailingSecond = FailingSecond(), _ meanwhile: @escaping (URL) throws -> Void) throws -> String {
        let fm = FileManager.default
        for folder in ["Work", "Home"] {
            let to = current.appendingPathComponent(folder)
            try fm.createDirectory(at: to.appendingPathComponent("Deep/Empty"), withIntermediateDirectories: true)
            for name in ["Task.md", "Edited.md", "Deep/Replaced.md"] { try Data("mine".utf8).write(to: to.appendingPathComponent(name)) }
        }
        var said = ""
        files.meanwhile = { [picked] in
            let first = try XCTUnwrap(try fm.contentsOfDirectory(atPath: picked.path).first { !$0.hasPrefix(".") })
            try meanwhile(picked.appendingPathComponent(first))
        }
        XCTAssertThrowsError(try TasksFolderMove.prepare(current: current, picked: picked, files: files)) {
            said = $0.localizedDescription
            XCTAssertTrue(said.contains(CocoaError(.fileWriteOutOfSpace).localizedDescription), "what went wrong is still what's said: \(said)")
        }
        XCTAssertEqual(files.placed, 2)
        return said
    }

    /// Review finding: undoing removed the placed folder whole, with whatever another app had put in it.
    func testUndoingKeepsWhatAnotherAppAddedOrChangedInAPlacedFolder() throws {
        var first = picked
        try failAfterTheFirstFolder { folder in
            first = folder
            try Data("theirs".utf8).write(to: folder.appendingPathComponent("Theirs.md"))
            try FileManager.default.createDirectory(at: folder.appendingPathComponent("Deep/Their folder"), withIntermediateDirectories: true)
            // Written into in place, and replaced by another file of the same length (as most editors and sync clients do).
            let edited = try FileHandle(forWritingTo: folder.appendingPathComponent("Edited.md"))
            try edited.write(contentsOf: Data("your".utf8))
            try edited.close()
            try Data("ours".utf8).write(to: folder.appendingPathComponent("Deep/Replaced.md"), options: .atomic)
        }
        XCTAssertEqual(text(first.appendingPathComponent("Theirs.md")), "theirs")
        XCTAssertEqual(text(first.appendingPathComponent("Edited.md")), "your")
        XCTAssertEqual(text(first.appendingPathComponent("Deep/Replaced.md")), "ours")
        XCTAssertEqual(try FileManager.default.subpathsOfDirectory(atPath: first.path).sorted(),
                       ["Deep", "Deep/Replaced.md", "Deep/Their folder", "Edited.md", "Theirs.md"], "and nothing of ours is left there")
        XCTAssertEqual(Set(try FileManager.default.contentsOfDirectory(atPath: picked.path)), [first.lastPathComponent, aside])
        XCTAssertEqual(text(current.appendingPathComponent("Work/Task.md")), "mine")
    }

    private let aside = "_One Thing unfinished copy"

    private func copies(of name: String) throws -> [String] {
        try FileManager.default.subpathsOfDirectory(atPath: picked.path).filter { $0.hasSuffix(name) }.compactMap { text(picked.appendingPathComponent($0)) }
    }

    /// Once others could open them, copies are set aside, never deleted, and the person is told where; the folder can still be chosen.
    func testUndoingSetsTheCopiesAsideWhereThePersonFindsThem() throws {
        let said = try failAfterTheFirstFolder { _ in }
        XCTAssertEqual(try FileManager.default.contentsOfDirectory(atPath: picked.path), [aside])
        XCTAssertEqual(try copies(of: "Edited.md"), ["mine", "mine"])
        XCTAssertTrue(said.contains("“\(aside)”"), said)
        XCTAssertEqual(TasksFolderMove.unfinished(in: picked), [aside])
        XCTAssertEqual(text(current.appendingPathComponent("Home/Deep/Replaced.md")), "mine")

        XCTAssertEqual(try TasksFolderMove.prepare(current: current, picked: picked), .copied)
        XCTAssertEqual(text(picked.appendingPathComponent("Home/Deep/Replaced.md")), "mine")
        XCTAssertEqual(try copies(of: "Edited.md").count, 4, "what was set aside stays")
        XCTAssertTrue(aside.hasPrefix("_"), "and is never read as tasks (docs/vault-format.md)")
    }

    /// A copy that failed, then one that worked: what was set aside (with files that never sync from the top folder, like
    /// AGENTS.md) stays out of sync, also when the person moves it. A folder that only has the name isn't ours.
    func testWhatWasSetAsideNeverSyncs() throws {
        try Data("private".utf8).write(to: current.appendingPathComponent("AGENTS.md"))
        try failAfterTheFirstFolder { _ in }
        XCTAssertEqual(try TasksFolderMove.prepare(current: current, picked: picked), .copied)
        let fm = FileManager.default
        try fm.createDirectory(at: picked.appendingPathComponent("\(aside) 2"), withIntermediateDirectories: true)
        try Data("mine".utf8).write(to: picked.appendingPathComponent("\(aside) 2/Mine.md"))
        XCTAssertEqual(TasksFolderMove.unfinished(in: picked), [aside])

        func synced() throws -> [String] {
            let store = try VaultStore(root: picked, timeZone: TimeZone(identifier: "UTC")!, clock: { Date() })
            return try store.readSync().entries.values.map(\.path)
        }
        XCTAssertFalse(try synced().contains { $0.hasPrefix(aside + "/") })
        XCTAssertTrue(try synced().contains("\(aside) 2/Mine.md"))
        try fm.createDirectory(at: picked.appendingPathComponent("_Notes"), withIntermediateDirectories: true)
        try fm.moveItem(at: picked.appendingPathComponent(aside), to: picked.appendingPathComponent("_Notes/old"))
        XCTAssertFalse(try synced().contains { $0.hasPrefix("_Notes/old/") })
    }

    func testWhatWasSetAsideCantBeChosenAsTheTasksFolder() throws {
        try failAfterTheFirstFolder { _ in }
        XCTAssertThrowsError(try TasksFolderMove.prepare(current: current, picked: picked.appendingPathComponent(aside))) {
            XCTAssertTrue($0 is TasksFolderMove.IsUnfinishedCopy, "\($0)")
        }
    }

    /// Dragged among the tasks, where folders are read: its tasks and their rich text still aren't ours to show, sync or change.
    func testWhatWasSetAsideIsLeftAloneAmongTheTasks() throws {
        let fm = FileManager.default
        for moved in ["Work/Recovered", "Recovered"] {
            let root = current.deletingLastPathComponent().appendingPathComponent("among-\(UUID().uuidString)")
            func open() throws -> VaultStore { try VaultStore(root: root, timeZone: TimeZone(identifier: "UTC")!, clock: { Date() }) }
            _ = try open()
            func write(_ path: String, _ text: String) throws {
                let url = root.appendingPathComponent(path)
                try fm.createDirectory(at: url.deletingLastPathComponent(), withIntermediateDirectories: true)
                try Data(text.utf8).write(to: url)
            }
            try write("Work/Plan.md", "# Plan\n")
            try write("Work/Plan.html", "<p>rich</p>")
            try write("\(moved)/Work/Only here.md", "# Only here\n")
            try write("\(moved)/Work/Only here.html", "<p>private</p>")
            try write("\(moved)/\(VaultFiles.unfinishedCopyMark)", "")
            try write("Work/Recovered 2/Mine.md", "# Mine\n")

            let store = try open()
            XCTAssertEqual(try store.read { $0.items.map(\.title).sorted() }, ["Mine", "Plan"])
            XCTAssertFalse(try store.read { $0.groups.contains { $0.name == "Recovered" } })
            let paths = try store.readSync().entries.values.map(\.path)
            XCTAssertFalse(paths.contains { $0.hasPrefix(moved + "/") })
            XCTAssertTrue(Set(paths).isSuperset(of: ["Work/Plan.md", "Work/Plan.html", "Work/Recovered 2/Mine.md"]))
            XCTAssertThrowsError(try store.applySync([SyncOp(.write, "\(moved)/New.md", nil, content: Data("# New\n".utf8))])) {
                XCTAssertTrue($0.localizedDescription.contains("copy that didn't finish"), $0.localizedDescription)
            }
            XCTAssertFalse(fm.fileExists(atPath: root.appendingPathComponent("\(moved)/New.md").path))
            XCTAssertTrue(fm.fileExists(atPath: root.appendingPathComponent("\(moved)/Work/Only here.md").path))
        }
    }

    func testUndoingNeverLosesWhatAnAppWritesLaterThroughAFileItHasOpen() throws {
        var open: FileHandle?
        try failAfterTheFirstFolder { open = try FileHandle(forWritingTo: $0.appendingPathComponent("Task.md")) }
        try XCTUnwrap(open).write(contentsOf: Data("your later words".utf8))
        try open?.close()
        XCTAssertTrue(try copies(of: "Task.md").contains("your later words"))
    }

    func testAnEditThatKeepsTheFilesSizeAndDateIsStillSeen() throws {
        var first = picked
        try failAfterTheFirstFolder { folder in
            first = folder
            let file = folder.appendingPathComponent("Task.md")
            var before = stat()
            XCTAssertEqual(lstat(file.path, &before), 0)
            let edited = try FileHandle(forWritingTo: file)
            try edited.write(contentsOf: Data("your".utf8))
            try edited.close()
            XCTAssertEqual(utimensat(AT_FDCWD, file.path, [before.st_atimespec, before.st_mtimespec], 0), 0)
        }
        XCTAssertEqual(text(first.appendingPathComponent("Task.md")), "your")
    }

    /// Written to in the moment it's set aside, and then it can't be put back.
    private final class NoWayBack: FailingSecond {
        override func moveItem(at srcURL: URL, to dstURL: URL) throws {
            let setAside = dstURL.path.contains(".onething-copy-") && !srcURL.path.contains(".onething-copy-")
            if placed == 2, !setAside { throw CocoaError(.fileWriteNoPermission) }
            try super.moveItem(at: srcURL, to: dstURL)
            if setAside, srcURL.lastPathComponent == "Task.md" { try Data("your words".utf8).write(to: dstURL) }
        }
    }

    func testAnEditThatCantBePutBackIsKeptAndSaid() throws {
        let said = try failAfterTheFirstFolder(NoWayBack()) { _ in }
        XCTAssertTrue(try copies(of: "Task.md").contains("your words"))
        XCTAssertFalse(try FileManager.default.contentsOfDirectory(atPath: picked.path).contains(where: { $0.hasPrefix(".") }), "nothing is left where the person can't see it")
        XCTAssertTrue(said.contains("“\(aside)”"), said)
    }

    /// The app was quit, or the Mac lost power, while the tasks were being copied.
    func testACopyCutShortBeforeIsShownAndDoesntStandInTheWay() throws {
        let left = picked.appendingPathComponent(".onething-copy-\(UUID().uuidString)/Work")
        try FileManager.default.createDirectory(at: left, withIntermediateDirectories: true)
        try Data("older".utf8).write(to: left.appendingPathComponent("Task.md"))
        XCTAssertEqual(try TasksFolderMove.prepare(current: current, picked: picked), .copied)
        XCTAssertEqual(text(picked.appendingPathComponent("Work/Task.md")), "mine")
        XCTAssertEqual(text(picked.appendingPathComponent("\(aside)/Work/Task.md")), "older")
        XCTAssertEqual(TasksFolderMove.unfinished(in: picked), [aside])
    }

    func testACopyCutShortWhileItWasBeingPlacedIsNeverTakenForTheWholeList() throws {
        for folder in [".onething-copy-\(UUID().uuidString)/.onething", "Work"] {
            try FileManager.default.createDirectory(at: picked.appendingPathComponent(folder), withIntermediateDirectories: true)
        }
        try Data("mine".utf8).write(to: picked.appendingPathComponent("Work/Task.md"))
        XCTAssertThrowsError(try TasksFolderMove.prepare(current: current, picked: picked)) {
            XCTAssertTrue($0.localizedDescription.contains("cut short"), $0.localizedDescription)
            XCTAssertTrue($0.localizedDescription.contains("“\(aside)”"), $0.localizedDescription)
        }
        XCTAssertEqual(text(picked.appendingPathComponent("Work/Task.md")), "mine")
        XCTAssertEqual(TasksFolderMove.unfinished(in: picked), [aside])
        // Choosing it again doesn't get past that either, until the person has cleared it.
        XCTAssertThrowsError(try TasksFolderMove.prepare(current: current, picked: picked))
        try FileManager.default.removeItem(at: picked.appendingPathComponent("Work"))
        XCTAssertEqual(try TasksFolderMove.prepare(current: current, picked: picked), .copied)
    }

    /// `.onething/config.json` says "One Thing's tasks are here", so it arrives when they all have.
    func testWhatMarksTheFolderAsOneThingsIsPlacedLast() throws {
        try FileManager.default.createDirectory(at: current.appendingPathComponent(".onething"), withIntermediateDirectories: true)
        try Data("{}".utf8).write(to: current.appendingPathComponent(".onething/config.json"))
        for folder in ["A", "Z", "b"] { try FileManager.default.createDirectory(at: current.appendingPathComponent(folder), withIntermediateDirectories: true) }
        final class Order: FileManager {
            var placed: [String] = []
            override func moveItem(at srcURL: URL, to dstURL: URL) throws { placed.append(dstURL.lastPathComponent); try super.moveItem(at: srcURL, to: dstURL) }
        }
        let files = Order()
        XCTAssertEqual(try TasksFolderMove.prepare(current: current, picked: picked, files: files), .copied)
        XCTAssertEqual(files.placed.last, ".onething")
        XCTAssertEqual(files.placed.count, 5)
    }

    func testUndoingNeverFollowsALinkOutOfTheFolder() throws {
        let outside = root.appendingPathComponent("outside")
        try FileManager.default.createDirectory(at: outside, withIntermediateDirectories: true)
        try Data("theirs".utf8).write(to: outside.appendingPathComponent("Task.md"))
        try failAfterTheFirstFolder { folder in
            // The placed folder is swapped for a link to somewhere else.
            try FileManager.default.moveItem(at: folder, to: self.root.appendingPathComponent("moved away"))
            try FileManager.default.createSymbolicLink(at: folder, withDestinationURL: outside)
        }
        XCTAssertEqual(text(outside.appendingPathComponent("Task.md")), "theirs")
        XCTAssertEqual(text(root.appendingPathComponent("moved away/Task.md")), "mine")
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
