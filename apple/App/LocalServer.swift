#if os(macOS)
import AppKit
import Foundation
import OneThingKit
import OneThingUI

/// Runs One Thing's server (it comes inside the app) in the background on this Mac, so the app uses the same tasks
/// folder as the browser and the other computers: `~/Documents/OneThing`, synced through OneDrive or iCloud Drive.
/// It starts with the app, is started again if it stops, and stops when the app quits (`--parent-pid` covers a crash).
/// The first time, it moves the tasks this Mac kept on its own into the folder.
@MainActor
final class LocalServer {
    static let shared = LocalServer()
    nonisolated static let port = 5317
    private static let base = URL(string: "http://127.0.0.1:\(port)")!

    private var process: Process?
    private weak var model: BoardModel?
    private var started = false
    private var quitting = false
    private var restarts = 0
    private var opening = false
    private var reconnecting = false
    private static var logHandle: FileHandle?
    private var quitObserver: NSObjectProtocol?

    enum Failure: Error {
        case notBundled
        case portTaken
        case folderMissing
        case didNotStart(String)

        var reason: String {
            switch self {
            case .notBundled: return "this copy of the app doesn't include the sync server"
            case .portTaken: return "another program uses port \(LocalServer.port)"
            case .folderMissing: return "your tasks folder can't be opened: choose it again in Settings › Folders on this Mac"
            case let .didNotStart(why): return "the sync server didn't start (\(why))"
            }
        }
    }

    /// Once per run: start (or find) the server and switch the model over to it. Changes wait until then.
    func connect(_ model: BoardModel) {
        guard !started else { return }
        started = true
        self.model = model
        model.beginConnecting()
        Self.rotateLog()
        quitObserver = NotificationCenter.default.addObserver(forName: NSApplication.willTerminateNotification, object: nil, queue: .main) { _ in
            MainActor.assumeIsolated { LocalServer.shared.stop() }
        }
        // A server found already running isn't this app's process: if reads keep failing, it's gone.
        model.onServerLost = { [weak self] in self?.reconnect() }
        if AppSandbox.isOn { SandboxFolders.shared.whileServerIsStopped = { [weak self] change in await self?.restart(change) } }
        Task { await self.open() }
    }

    /// One at a time: start (or find) the server; on success the model uses it, else it goes back to the board on
    /// this Mac (or, once that moved into the folder, shows it without changes).
    private func open() async {
        guard !opening, let model else { return }
        opening = true
        defer { opening = false }
        switch await start() {
        case let .success(client):
            restarts = 0
            if let process { watch(process) }
            model.use(server: client)
        case let .failure(failure):
            model.reportLocalOnly(failure.reason)
        }
    }

    private func reconnect() {
        // Once per loss (the process ending and the reads failing may both report it).
        guard !quitting, !opening, !reconnecting, let model else { return }
        reconnecting = true
        restarts += 1
        guard restarts <= 3 else {
            model.reportLocalOnly("One Thing's server keeps stopping; see ~/Library/Logs/OneThing/server.log, then quit and open the app again")
            return
        }
        model.serverLost("Reconnecting to your tasks folder…")
        Task {
            await self.open()
            self.reconnecting = false
        }
    }

    /// A folder changed in Settings (the Mac App Store app): the server stops, the change is made, and it starts again.
    private func restart(_ change: @MainActor () -> Void) async {
        while opening { try? await Task.sleep(nanoseconds: 100_000_000) }
        model?.serverLost("Opening your tasks folder…")
        await endStartedServer()
        change()
        await open()
    }

    private func stop() {
        quitting = true
        process?.terminate()
    }

    /// Only once it's up: a start that fails is retried by `start` itself.
    private func watch(_ process: Process) {
        process.terminationHandler = { [weak self] ended in
            Task { @MainActor in
                guard let self, ended === self.process else { return }
                self.reconnect()
            }
        }
    }
    /// The server this app started, if it still runs (it stopped answering): ended before another one starts, so two
    /// never hold the port and the tasks folder. Asked to stop first; after 5 s, made to.
    private func endStartedServer() async {
        guard let old = process else { return }
        process = nil
        // Its end isn't a loss to reconnect from: this is the reconnecting.
        old.terminationHandler = nil
        guard old.isRunning else { return }
        old.terminate()
        var waited = 0
        while old.isRunning && waited < 20 {
            try? await Task.sleep(nanoseconds: 250_000_000)
            waited += 1
        }
        guard old.isRunning else { return }
        kill(old.processIdentifier, SIGKILL)
        waited = 0
        while old.isRunning && waited < 8 {
            try? await Task.sleep(nanoseconds: 250_000_000)
            waited += 1
        }
    }

    private func start() async -> Result<ServerClient, Failure> {
        #if arch(arm64)
        await endStartedServer()
        if AppSandbox.isOn && SandboxFolders.shared.tasksFolderMissing { return .failure(.folderMissing) }
        let probe = ServerClient(baseURL: Self.base, token: "")
        if await probe.isUp() {
            // Most likely the server of this app's last run, stopping (its app is gone): give it time.
            for _ in 0..<24 {
                if !(await probe.isUp()) { break }
                try? await Task.sleep(nanoseconds: 250_000_000)
            }
            if await probe.isUp() {
                // Still there: fine if it's this Mac's (it knows the token), else the port is someone else's.
                guard let client = Self.client(), (try? await client.send(ServerAPI.settings)) != nil else { return .failure(.portTaken) }
                return .success(client)
            }
        }

        guard let executable = Bundle.main.resourceURL?.appendingPathComponent("Server/OneThing.Web"),
              FileManager.default.isExecutableFile(atPath: executable.path) else { return .failure(.notBundled) }
        // A server that just stopped may still hold the folder for a moment: a few tries.
        for _ in 0..<3 {
            let process = Self.makeProcess(executable)
            do {
                try process.run()
            } catch {
                return .failure(.didNotStart(error.localizedDescription))
            }
            self.process = process

            // No time limit while it runs: the first start may wait on macOS asking about the Documents folder, or
            // be moving this Mac's tasks into the folder.
            var checks = 0
            while process.isRunning {
                if await probe.isUp(), let client = Self.client() { return .success(client) }
                checks += 1
                if checks == 40 { model?.connectingSlowly() }
                try? await Task.sleep(nanoseconds: 250_000_000)
            }
            try? await Task.sleep(nanoseconds: 1_500_000_000)
        }
        return .failure(.didNotStart("it stopped; see ~/Library/Logs/OneThing/server.log"))
        #else
        return .failure(.didNotStart("it needs a Mac with Apple silicon"))
        #endif
    }

    private static func makeProcess(_ executable: URL) -> Process {
        let process = Process()
        process.executableURL = executable
        var arguments = ["--port", String(port), "--parent-pid", String(ProcessInfo.processInfo.processIdentifier), "--import-legacy"]
        // No git in the sandbox: it can only run what the app carries.
        if AppSandbox.isOn || !hasGit { arguments.append("--no-history") }
        var environment = ProcessInfo.processInfo.environment
        if let given = givenDataFolder {
            // The folder this app reads the token from (`~` expanded), named outright: the server doesn't expand `~`.
            arguments += ["--data", given.path]
            environment["ONETHING_DATA"] = given.path
        }
        if AppSandbox.isOn { environment.merge(SandboxFolders.shared.serverEnvironment) { _, new in new } }
        process.arguments = arguments
        // Apps opened from the Finder get a short PATH: add where git usually is.
        environment["PATH"] = "/opt/homebrew/bin:/usr/local/bin:" + (environment["PATH"] ?? "/usr/bin:/bin")
        process.environment = environment
        // Its output goes to a log (never a pipe nobody reads: it would fill up and stall the server).
        let log = logFile()
        process.standardOutput = log
        process.standardError = log
        return process
    }

    /// Version history needs a real git. Without the developer tools, /usr/bin/git only asks to install them (every
    /// time), so history is off then.
    private static var hasGit: Bool {
        ["/Library/Developer/CommandLineTools/usr/bin/git", "/Applications/Xcode.app/Contents/Developer/usr/bin/git", "/opt/homebrew/bin/git", "/usr/local/bin/git"]
            .contains { FileManager.default.isExecutableFile(atPath: $0) }
    }

    /// The server's own token (`api-token` in its data folder, readable only by this user), as the browser uses.
    private static func client() -> ServerClient? {
        let folder = dataFolder
        guard let text = try? String(contentsOf: folder.appendingPathComponent("api-token"), encoding: .utf8) else { return nil }
        let token = text.trimmingCharacters(in: .whitespacesAndNewlines)
        // Next to it, the owner key: "Open in browser" then opens the owner's session (Settings › Hooks can approve).
        let ownerKey = (try? String(contentsOf: folder.appendingPathComponent("owner-key"), encoding: .utf8))?.trimmingCharacters(in: .whitespacesAndNewlines)
        return token.isEmpty ? nil : ServerClient(baseURL: base, token: token, ownerKey: ownerKey?.isEmpty == false ? ownerKey : nil)
    }

    /// The server's data folder: `ONETHING_DATA` when set (passed to the server it starts), else the usual one.
    nonisolated static var dataFolder: URL {
        givenDataFolder ?? FileManager.default.homeDirectoryForCurrentUser.appendingPathComponent("Library/Application Support/OneThing")
    }

    /// `ONETHING_DATA`, with `~` expanded (nil: not set). Only then is `--data` passed: without it the server keeps
    /// its own default, which also decides where the tasks folder is.
    nonisolated static var givenDataFolder: URL? {
        guard let given = ProcessInfo.processInfo.environment["ONETHING_DATA"]?.trimmingCharacters(in: .whitespaces), !given.isEmpty else { return nil }
        return URL(fileURLWithPath: (given as NSString).expandingTildeInPath, isDirectory: true).standardizedFileURL
    }

    /// `server.log` (this run of the app) and `server.previous.log` (the run before: why it stopped, after a crash).
    private static var logURL: URL {
        FileManager.default.homeDirectoryForCurrentUser.appendingPathComponent("Library/Logs/OneThing/server.log")
    }

    private static func rotateLog() {
        let fm = FileManager.default
        try? fm.createDirectory(at: logURL.deletingLastPathComponent(), withIntermediateDirectories: true)
        let previous = logURL.deletingLastPathComponent().appendingPathComponent("server.previous.log")
        if fm.fileExists(atPath: logURL.path) {
            try? fm.removeItem(at: previous)
            try? fm.moveItem(at: logURL, to: previous)
        }
    }

    /// Appends (every start of this run goes in the same log, through one handle).
    private static func logFile() -> FileHandle {
        if let logHandle { return logHandle }
        if !FileManager.default.fileExists(atPath: logURL.path) {
            FileManager.default.createFile(atPath: logURL.path, contents: nil)
        }
        guard let handle = try? FileHandle(forWritingTo: logURL) else { return FileHandle.nullDevice }
        handle.seekToEndOfFile()
        logHandle = handle
        return handle
    }
}
#endif
