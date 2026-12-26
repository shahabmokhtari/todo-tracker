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

    /// Makes `picked` ready to be the tasks folder. Never changes or removes a file that is already there.
    /// `current` is nil when the tasks folder can't be opened: an older one is never copied in its place.
    public static func prepare(current: URL?, picked: URL, files: FileManager = .default) throws -> Outcome {
        func contents(_ folder: URL) throws -> [URL] {
            try files.contentsOfDirectory(at: folder, includingPropertiesForKeys: nil).filter { $0.lastPathComponent != ".DS_Store" }
        }
        guard try contents(picked).isEmpty else {
            return files.fileExists(atPath: picked.appendingPathComponent(".onething/config.json").path) ? .opened : .openedOther
        }
        guard let current, files.fileExists(atPath: current.path) else { return .startedEmpty }
        let inside = current.standardizedFileURL.resolvingSymlinksInPath().pathComponents
        let target = picked.standardizedFileURL.resolvingSymlinksInPath().pathComponents
        guard !(target.count > inside.count && Array(target.prefix(inside.count)) == inside) else { throw InsideTasksFolder() }
        var copied: [URL] = []
        do {
            for item in try contents(current) {
                let to = picked.appendingPathComponent(item.lastPathComponent)
                copied.append(to)
                try files.copyItem(at: item, to: to)
            }
        } catch {
            // All or nothing: a half-copied folder would look like tasks went missing.
            for item in copied { try? files.removeItem(at: item) }
            throw error
        }
        return copied.isEmpty ? .startedEmpty : .copied
    }
}
