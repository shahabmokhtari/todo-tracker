#if os(macOS)
import AppKit
import OneThingKit
import SwiftUI

/// Whether this copy runs in the App Sandbox (the Mac App Store's does; the download doesn't).
public enum AppSandbox {
    public static let isOn = ProcessInfo.processInfo.environment["APP_SANDBOX_CONTAINER_ID"] != nil
}

/// The folders the person let the sandboxed app use, kept as security-scoped bookmarks: where the tasks live, and iCloud
/// Drive for sync. The server it starts can use them too (it runs in the same sandbox).
@MainActor
public final class SandboxFolders: ObservableObject {
    public static let shared = SandboxFolders()

    public enum Place: String, CaseIterable { case tasks, iCloud }

    @Published private var picked: [Place: URL] = [:]
    @Published public private(set) var message: String?
    /// A folder was picked but can't be opened now: the server waits (never another folder in its place).
    @Published public private(set) var tasksFolderMissing = false
    /// Stops the server, makes the change, and starts it again (LocalServer).
    public var whileServerIsStopped: ((@escaping @MainActor () -> Void) async -> Void)?

    private let defaults: UserDefaults
    private static func key(_ place: Place) -> String { "sandbox.folder.\(place.rawValue)" }

    init(defaults: UserDefaults = .standard) {
        self.defaults = defaults
        for place in Place.allCases { picked[place] = open(place) }
    }

    /// Where the tasks are when no folder was picked: Documents/OneThing in the app's own container.
    public var ownTasksFolder: URL { URL(fileURLWithPath: NSHomeDirectory()).appendingPathComponent("Documents/OneThing") }
    public var tasksFolder: URL { picked[.tasks] ?? ownTasksFolder }
    public var hasPickedTasks: Bool { picked[.tasks] != nil }
    public var iCloudDrive: URL? { picked[.iCloud] }

    /// What the server is told: the tasks folder (always, so it never offers one it can't reach), and iCloud Drive.
    public var serverEnvironment: [String: String] {
        var environment = ["ONETHING_VAULT": tasksFolder.path]
        if let iCloudDrive { environment["ONETHING_ICLOUD"] = iCloudDrive.path }
        return environment
    }

    private func open(_ place: Place) -> URL? {
        guard let data = defaults.data(forKey: Self.key(place)) else { return nil }
        var stale = false
        guard let url = try? URL(resolvingBookmarkData: data, options: .withSecurityScope, relativeTo: nil, bookmarkDataIsStale: &stale),
              url.startAccessingSecurityScopedResource() else {
            if place == .tasks { tasksFolderMissing = true }
            message = place == .tasks
                ? "Your tasks folder can’t be opened (it was moved, or its disk isn’t connected). Choose it again."
                : "iCloud Drive can’t be opened. Allow it again to sync."
            return nil
        }
        if stale { try? save(url, as: place) }
        return url
    }

    private func save(_ url: URL, as place: Place) throws {
        defaults.set(try url.bookmarkData(options: .withSecurityScope, includingResourceValuesForKeys: nil, relativeTo: nil), forKey: Self.key(place))
    }

    private func change(_ work: @escaping @MainActor () -> Void) async {
        if let whileServerIsStopped { await whileServerIsStopped(work) } else { work() }
    }

    func chooseTasksFolder() async {
        guard let url = Self.pick(message: "Choose the folder your tasks live in: an empty one, or one that has One Thing tasks.", start: Self.realHome.appendingPathComponent("Documents")),
              url != picked[.tasks] else { return }
        await change { [self] in
            do {
                let wasMissing = tasksFolderMissing
                let outcome = try TasksFolderMove.prepare(current: wasMissing ? nil : tasksFolder, picked: url)
                try save(url, as: .tasks)
                picked[.tasks]?.stopAccessingSecurityScopedResource()
                picked[.tasks] = url
                tasksFolderMissing = false
                message = Self.message(outcome, folder: url.lastPathComponent, wasMissing: wasMissing)
                    + TasksFolderMove.unfinished(in: url).map { " An earlier copy that didn’t finish is in “\($0)” there. Delete it when you don’t need it." }.joined()
            } catch {
                message = "Couldn’t use that folder: \(error.localizedDescription) Your tasks are where they were."
            }
        }
    }

    private static func message(_ outcome: TasksFolderMove.Outcome, folder: String, wasMissing: Bool) -> String {
        let earlier = wasMissing ? "Your earlier tasks are in the folder that couldn’t be opened." : "Your earlier tasks are still in the folder you used before."
        switch outcome {
        case .copied: return "Your tasks were copied to \(folder)."
        case .opened: return "Showing the tasks in \(folder)."
        case .openedOther: return "\(folder) has files, but no One Thing list yet. \(earlier)"
        case .startedEmpty: return wasMissing ? "\(folder) is empty, so your list starts empty. \(earlier)" : "Your tasks are kept in \(folder) now."
        }
    }

    /// Back to the app's own folder, as it was left (the picked folder keeps its tasks).
    func useOwnTasksFolder() async {
        await change { [self] in
            defaults.removeObject(forKey: Self.key(.tasks))
            picked[.tasks]?.stopAccessingSecurityScopedResource()
            picked[.tasks] = nil
            tasksFolderMissing = false
            message = "Showing the tasks in One Thing’s own folder."
        }
    }

    func allowICloudDrive() async {
        guard let url = Self.pick(message: "Click Open to let One Thing use iCloud Drive for sync.", start: Self.realHome.appendingPathComponent("Library/Mobile Documents/com~apple~CloudDocs")) else { return }
        guard Self.isICloudDrive(url) else {
            message = "That isn’t iCloud Drive itself. Choose iCloud Drive in the sidebar, then Open."
            return
        }
        await change { [self] in
            do {
                try save(url, as: .iCloud)
                picked[.iCloud]?.stopAccessingSecurityScopedResource()
                picked[.iCloud] = url
                message = "One Thing can use iCloud Drive now."
            } catch {
                message = "Couldn’t keep access to iCloud Drive: \(error.localizedDescription)"
            }
        }
    }

    static func isICloudDrive(_ url: URL) -> Bool { url.lastPathComponent == "com~apple~CloudDocs" }

    private static func pick(message: String, start: URL) -> URL? {
        let panel = NSOpenPanel()
        panel.canChooseFiles = false
        panel.canChooseDirectories = true
        panel.canCreateDirectories = true
        panel.message = message
        panel.directoryURL = start
        return panel.runModal() == .OK ? panel.url : nil
    }

    /// The person's home folder (in the sandbox, the usual calls give the container).
    private static var realHome: URL {
        getpwuid(getuid()).map { URL(fileURLWithPath: String(cString: $0.pointee.pw_dir)) } ?? URL(fileURLWithPath: NSHomeDirectory())
    }
}

/// Settings › Folders on this Mac (the Mac App Store app only).
struct SandboxFoldersSection: View {
    @ObservedObject var folders = SandboxFolders.shared
    @State private var busy = false

    private func run(_ work: @escaping () async -> Void) {
        busy = true
        Task { await work(); busy = false }
    }

    var body: some View {
        Section {
            LabeledContent("Tasks folder") {
                Text(folders.hasPickedTasks ? folders.tasksFolder.path : folders.tasksFolderMissing ? "Can’t be opened" : "One Thing’s own folder").textSelection(.enabled)
            }
            HStack {
                Button("Choose…") { run(folders.chooseTasksFolder) }.accessibilityIdentifier("settings-choose-folder")
                if folders.hasPickedTasks || folders.tasksFolderMissing { Button("Use One Thing’s own folder") { run(folders.useOwnTasksFolder) } }
            }
            LabeledContent("iCloud Drive") {
                if folders.iCloudDrive == nil { Button("Allow…") { run(folders.allowICloudDrive) } } else { Text("Allowed") }
            }
            if let message = folders.message { Text(message).font(.footnote) }
        } header: {
            Text("Folders on this Mac")
        } footer: {
            Text("One Thing only opens folders you choose. An empty folder gets a copy of your tasks; one that has tasks is shown as it is. Allow iCloud Drive to sync with your other computers through it.")
        }
        .disabled(busy)
    }
}
#endif
