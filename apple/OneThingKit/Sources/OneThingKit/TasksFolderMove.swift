import Foundation

/// The tasks folder when the person picks another one (the Mac App Store app, which reaches only folders they pick).
public enum TasksFolderMove {
    public enum Outcome: Equatable, Sendable {
        /// The picked folder had nothing in it: the tasks were copied there (the old folder stays as it was).
        case copied
        /// It has files already (another computer's tasks, say): they are shown as they are; nothing was copied.
        case opened
    }

    /// Makes `picked` ready to be the tasks folder. Never changes or removes a file that is already there.
    public static func prepare(current: URL, picked: URL, files: FileManager = .default) throws -> Outcome {
        func contents(_ folder: URL) throws -> [URL] {
            try files.contentsOfDirectory(at: folder, includingPropertiesForKeys: nil).filter { $0.lastPathComponent != ".DS_Store" }
        }
        guard try contents(picked).isEmpty else { return .opened }
        guard files.fileExists(atPath: current.path) else { return .opened }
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
        return copied.isEmpty ? .opened : .copied
    }
}
