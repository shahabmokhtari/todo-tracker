// build/mac-app-store-check.sh: a sandboxed app that starts One Thing's server the way the Mac app does, and checks that
// it serves, saves a task as markdown, can't leave the sandbox, and stops. Exit 0 only if all of that holds.
import Foundation

let port = 5402, token = "check-token-\(UUID().uuidString)"
func check(_ ok: Bool, _ what: String) {
    print("\(ok ? "ok" : "FAILED"): \(what)")
    if !ok { server.terminate(); exit(1) }
}
let server = Process()
let home = URL(fileURLWithPath: NSHomeDirectory())
let data = home.appendingPathComponent("Library/Application Support/OneThingCheck-\(UUID().uuidString)")
let vault = data.appendingPathComponent("vault")
defer { try? FileManager.default.removeItem(at: data) }
let userHome = String(cString: getpwuid(getuid())!.pointee.pw_dir)
check(home.path != userHome, "it runs in a container")
check((try? FileManager.default.contentsOfDirectory(atPath: userHome + "/Documents")) == nil, "your Documents folder is out of reach")

try FileManager.default.createDirectory(at: data, withIntermediateDirectories: true)
let log = data.appendingPathComponent("log")
FileManager.default.createFile(atPath: log.path, contents: nil)
server.executableURL = Bundle.main.resourceURL!.appendingPathComponent("Server/OneThing.Web")
server.arguments = ["--port", "\(port)", "--parent-pid", "\(getpid())", "--data", data.path, "--no-history"]
server.environment = ProcessInfo.processInfo.environment.merging(
    ["ONETHING_CLOUD": "off", "ONETHING_VAULT": vault.path, "ONETHING_DATA": data.path, "ONETHING_TOKEN": token, "ONETHING_FEEDBACK_SEND": "0"]) { $1 }
server.standardOutput = try FileHandle(forWritingTo: log)
server.standardError = server.standardOutput
try server.run()

func call(_ method: String, _ path: String, _ body: String? = nil) -> Int {
    var request = URLRequest(url: URL(string: "http://127.0.0.1:\(port)\(path)")!, timeoutInterval: 3)
    request.httpMethod = method
    request.httpBody = body.map { Data($0.utf8) }
    request.setValue("application/json", forHTTPHeaderField: "Content-Type")
    request.setValue("Bearer \(token)", forHTTPHeaderField: "Authorization")
    let done = DispatchSemaphore(value: 0)
    var status = 0
    URLSession.shared.dataTask(with: request) { _, response, _ in status = (response as? HTTPURLResponse)?.statusCode ?? 0; done.signal() }.resume()
    done.wait()
    return status
}
var up = false
for _ in 0..<80 where !up && server.isRunning { up = call("GET", "/api/items") == 200; if !up { usleep(250_000) } }
if !up { print((try? String(contentsOf: log, encoding: .utf8)) ?? "") }
check(up, "the server starts and answers on 127.0.0.1")
check(call("POST", "/api/items", "{\"title\":\"Sandbox check\"}") == 201, "a task can be added")
let saved = (try? FileManager.default.subpathsOfDirectory(atPath: vault.path)) ?? []
check(saved.contains { $0.hasSuffix("Sandbox check.md") }, "it is saved as a markdown file")
let osa = Process()
osa.executableURL = URL(fileURLWithPath: "/usr/bin/osascript")
osa.arguments = ["-e", "return 1"]
osa.standardOutput = FileHandle.nullDevice
try osa.run(); osa.waitUntilExit()
check(osa.terminationStatus == 0, "osascript (Copy to Apple Notes) runs in the sandbox")
server.terminate(); server.waitUntilExit()
check(server.terminationStatus == 0, "the server stops when asked")
