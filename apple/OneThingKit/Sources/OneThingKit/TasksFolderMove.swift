import Foundation

/// The tasks folder when the person picks another one (the Mac App Store app, which reaches only folders they pick).
public enum TasksFolderMove {
    public enum Outcome: Equatable, Sendable {
        /// The picked folder had nothing in it: the tasks were copied there (the old folder stays as it was).
        case copied
        /// It has One Thing's tasks already (another computer's, say): they are shown as they are; nothing was copied.
        case opened
        /// It has files, but One Thing never kept tasks there (notes, say): nothing was copied, so the list may be empty.
        case openedOther
        /// It was empty and there was nothing to copy.
        case startedEmpty
    }

    /// The picked folder is inside the tasks folder: copying the tasks there would copy the folder into itself.
    public struct InsideTasksFolder: LocalizedError, Equatable {
        public var errorDescription: String? { "It’s inside your tasks folder. Choose a folder somewhere else." }
    }

    /// It couldn't all be copied, after some of it was in place already.
    struct SetAside: LocalizedError {
        var reason: Error
        var place: String
        /// Copies that changed meanwhile (another app wrote to them) stay where they are.
        var someStayed: Bool

        var errorDescription: String? {
            "\(reason.localizedDescription) What had been copied is in “\(place)” in that folder\(someStayed ? ", except what changed there meanwhile, which stayed in its place" : ""). Delete it when you don’t need it."
        }
    }

    /// The picked folder is itself what an earlier copy left: it may have only some of the tasks.
    struct IsUnfinishedCopy: LocalizedError {
        var errorDescription: String? { "That’s what an earlier copy that didn’t finish left, so it may have only some of your tasks. Choose another folder." }
    }

    /// An earlier copy ended halfway (the app was closed, or the Mac lost power): the folder has only some of the tasks.
    struct CutShort: LocalizedError {
        var place: String
        var errorDescription: String? {
            "An earlier copy into it was cut short, so it may have only some of your tasks. The rest of that copy is in “\(place)” there. Choose an empty folder, or move everything out of this one first."
        }
    }

    /// Where copies that weren't finished are kept, for the person to look at and delete. `_`: never shown as tasks. The mark
    /// inside, not the name, says that it's ours, and keeps it out of sync (`VaultFiles.unfinishedCopyMark`).
    static let asideName = "_One Thing unfinished copy"
    private static let stagingPrefix = ".onething-copy-"

    /// The unfinished copies in a folder, by name.
    public static func unfinished(in folder: URL) -> [String] {
        ((try? FileManager.default.contentsOfDirectory(atPath: folder.path)) ?? []).filter { isAside(folder.appendingPathComponent($0)) }.sorted()
    }

    private static func isAside(_ folder: URL) -> Bool {
        let name = folder.lastPathComponent
        guard FileManager.default.fileExists(atPath: folder.appendingPathComponent(VaultFiles.unfinishedCopyMark).path) else { return false }
        return name == asideName || (name.hasPrefix(asideName + " ") && Int(name.dropFirst(asideName.count + 1)) != nil)
    }

    /// Makes `picked` ready to be the tasks folder. Never changes or removes a file that is already there.
    /// `current` is nil when the tasks folder can't be opened: an older one is never copied in its place.
    public static func prepare(current: URL?, picked: URL, files: FileManager = .default) throws -> Outcome {
        func contents(_ folder: URL) throws -> [URL] {
            try files.contentsOfDirectory(at: folder, includingPropertiesForKeys: nil).filter { $0.lastPathComponent != ".DS_Store" && !isAside($0) }
        }
        if files.fileExists(atPath: picked.appendingPathComponent(VaultFiles.unfinishedCopyMark).path) { throw IsUnfinishedCopy() }
        let left = try showLeftovers(in: picked)
        guard try contents(picked).isEmpty else {
            let isOneThings = files.fileExists(atPath: picked.appendingPathComponent(".onething/config.json").path)
            if let place = left ?? (isOneThings ? nil : unfinished(in: picked).first) { throw CutShort(place: place) }
            return isOneThings ? .opened : .openedOther
        }
        guard let current, files.fileExists(atPath: current.path) else { return .startedEmpty }
        let inside = current.standardizedFileURL.resolvingSymlinksInPath().pathComponents
        let target = picked.standardizedFileURL.resolvingSymlinksInPath().pathComponents
        guard !(target.count > inside.count && Array(target.prefix(inside.count)) == inside) else { throw InsideTasksFolder() }
        // What marks the folder as One Thing's comes last: it's there only once all the tasks are.
        let all = try contents(current)
        let items = all.filter { $0.lastPathComponent != ".onething" } + all.filter { $0.lastPathComponent == ".onething" }
        guard !items.isEmpty else { return .startedEmpty }
        // Copied into a folder of our own first, then moved into place: a move never replaces what is there, so what is
        // undone below is only ever what this made (another app may put files there, or in the folders, meanwhile).
        let staging = picked.appendingPathComponent(stagingPrefix + UUID().uuidString, isDirectory: true)
        var copies: [Copy] = []
        do {
            try files.createDirectory(at: staging, withIntermediateDirectories: false)
            for item in items { try files.copyItem(at: item, to: staging.appendingPathComponent(item.lastPathComponent)) }
            copies = try files.subpathsOfDirectory(atPath: staging.path).map { path in
                guard let mark = Mark(staging.appendingPathComponent(path)) else { throw CocoaError(.fileReadUnknown) }
                return Copy(path: path, mark: mark)
            }
        } catch {
            // Nothing is in place yet, and nobody else knows this folder.
            try? files.removeItem(at: staging)
            throw error
        }
        var placed = 0
        do {
            for item in items {
                try files.moveItem(at: staging.appendingPathComponent(item.lastPathComponent), to: picked.appendingPathComponent(item.lastPathComponent))
                placed += 1
            }
        } catch {
            guard placed > 0 else {
                try? files.removeItem(at: staging)
                throw error
            }
            // All or nothing: a half-copied folder would look like tasks went missing. But once they were in place another
            // app can have opened them, and can still write to them: they're put aside, never deleted.
            let names = Set(items.prefix(placed).map(\.lastPathComponent))
            let someStayed = takeBack(copies.filter { names.contains(String($0.path.prefix { $0 != "/" })) }, from: picked, to: staging, original: current, files: files)
            throw SetAside(reason: error, place: (try? show(staging, in: picked)) ?? staging.lastPathComponent, someStayed: someStayed)
        }
        rmdir(staging.path)
        return .copied
    }

    /// Copies left by a run that ended halfway are hidden: given a name the person sees. Returns one that had something in it.
    private static func showLeftovers(in folder: URL) throws -> String? {
        var shown: String?
        for name in try FileManager.default.contentsOfDirectory(atPath: folder.path) where name.hasPrefix(stagingPrefix) && UUID(uuidString: String(name.dropFirst(stagingPrefix.count))) != nil {
            let left = folder.appendingPathComponent(name)
            // Empty: everything was in place already.
            if rmdir(left.path) == 0 { continue }
            shown = try show(left, in: folder)
        }
        return shown
    }

    /// Renames our hidden folder to the first free name the person sees (never onto another). Marked first: one that can't be
    /// stays hidden, which sync leaves out too.
    private static func show(_ hidden: URL, in folder: URL) throws -> String {
        try Data().write(to: hidden.appendingPathComponent(VaultFiles.unfinishedCopyMark))
        for n in 1...1000 {
            let name = n == 1 ? asideName : "\(asideName) \(n)"
            if renamex_np(hidden.path, folder.appendingPathComponent(name).path, UInt32(RENAME_EXCL)) == 0 { return name }
            if errno != EEXIST { break }
        }
        throw POSIXError(POSIXErrorCode(rawValue: errno) ?? .EIO)
    }

    /// Something this copied, and how to know it again.
    private struct Copy {
        var path: String
        var mark: Mark
    }

    /// Which file or folder this is and, for a file, whether it was written to since.
    private struct Mark: Equatable {
        var inode: ino_t
        var isFolder: Bool
        var isFile: Bool
        var size: off_t = 0
        var seconds = 0
        var nanoseconds = 0

        init?(_ url: URL) {
            var s = stat()
            guard lstat(url.path, &s) == 0 else { return nil }
            inode = s.st_ino
            isFolder = s.st_mode & S_IFMT == S_IFDIR
            isFile = s.st_mode & S_IFMT == S_IFREG
            guard !isFolder else { return }
            size = s.st_size
            seconds = s.st_mtimespec.tv_sec
            nanoseconds = s.st_mtimespec.tv_nsec
        }
    }

    /// Moves from `folder` to `aside` the copies that are still as they were made. What another app added, changed or
    /// replaced meanwhile stays, with the folders it's in; true if any did. Nothing is deleted but empty folders: an app
    /// that has a copy open writes to it wherever it is.
    private static func takeBack(_ copies: [Copy], from folder: URL, to aside: URL, original: URL, files: FileManager) -> Bool {
        // The same file with the same text: a change can keep the size and the date.
        func untouched(_ place: URL, _ copy: Copy) -> Bool {
            Mark(place) == copy.mark && (!copy.mark.isFile || files.contentsEqual(atPath: place.path, andPath: original.appendingPathComponent(copy.path).path))
        }
        var stayed = false
        for copy in copies where copy.mark.isFolder {
            try? files.createDirectory(at: aside.appendingPathComponent(copy.path), withIntermediateDirectories: true)
        }
        // What's inside a folder goes before the folder itself.
        for copy in copies.sorted(by: { $0.path.count > $1.path.count }) {
            let place = folder.appendingPathComponent(copy.path)
            if copy.mark.isFolder {
                // Only ever an empty one.
                if Mark(place) == copy.mark { rmdir(place.path) }
                continue
            }
            let away = aside.appendingPathComponent(copy.path)
            guard untouched(place, copy), (try? files.moveItem(at: place, to: away)) != nil else {
                stayed = true
                continue
            }
            // Written to in between: back to its place, or, when that can't be, kept with the others.
            if !untouched(away, copy), (try? files.moveItem(at: away, to: place)) != nil { stayed = true }
        }
        return stayed
    }
}
