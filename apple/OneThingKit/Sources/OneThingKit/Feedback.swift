import Foundation

/// Send feedback: a note to the people who make One Thing, filed as a GitHub issue through the shared issues relay
/// (never with a GitHub token). The same body and the same reading of the answer as every other app
/// (tests/fixtures/feedback.json): only the note, an optional email and coarse facts about the device, never the tasks.
public enum Feedback {
    /// The relay that files the note (create-only: it can't read anything back).
    public static let relayURL = URL(string: "https://issues.awesomehq.app/v1/issues")!
    /// The app's public key (meant to be in the app: it can only open a new issue in One Thing's repository).
    public static let publicKey = "pk_gGPPMjRSsuHaXRdgdXvUevvL"
    /// The longest note, in code points.
    public static let maxMessage = 2000
    /// The longest reply address, in code points.
    public static let maxContact = 200
    /// The longest issue title, in code points.
    public static let maxTitle = 256
    /// Debug builds log the request instead of sending it unless this is "1" (set it in the Xcode scheme).
    public static let sendVariable = "ONETHING_FEEDBACK_SEND"

    // What the sheet says (the same words in every app).
    public static let sentText = "Thanks — we read every note."
    public static let sentNoReplyText = "Thanks — we read every note. We couldn’t keep your email, so we can’t reply."
    public static let retryText = "Couldn’t send — check your connection and try again."
    public static let changedText = "Your note wasn’t sent: an earlier try of it was already taken. Press Send again to send this one as a new note."
    public static let failedText = "Couldn’t send your note: something went wrong on our side. Please try again later."
    /// Shown with the note, before Send: what becomes public.
    public static let publicNotice = "Your note will be public: it’s posted on GitHub, where anyone can read it, with its kind, the app version, your platform and how you opened this sheet. Leave out anything private."
    public static let finePrint = "We also get your OS version, device model, language and screen size. Those and your email aren’t posted on GitHub."
    public static let contactHint = "Only if you’d like a reply. It isn’t posted on GitHub."

    /// The note as it's sent: control characters gone (new lines and tabs stay), trimmed, at most
    /// <paramref name="maxMessage"/> code points, trimmed again. Empty: nothing to send.
    public static func cleanMessage(_ text: String, maxMessage: Int = maxMessage) -> String {
        var scalars = String.UnicodeScalarView()
        scalars.append(contentsOf: text.unicodeScalars.filter { $0 == "\n" || $0 == "\t" || $0.properties.generalCategory != .control })
        let trimmed = trim(String(scalars))
        guard trimmed.unicodeScalars.count > maxMessage else { return trimmed }
        var cut = String.UnicodeScalarView()
        cut.append(contentsOf: trimmed.unicodeScalars.prefix(maxMessage))
        return trim(String(cut))
    }

    /// The reply address as it's sent: every control character gone (new lines and tabs too), trimmed, at most
    /// `maxContact` code points, trimmed again. Nil when nothing is left.
    public static func cleanContact(_ text: String?, maxContact: Int = maxContact) -> String? {
        guard let text else { return nil }
        var scalars = String.UnicodeScalarView()
        scalars.append(contentsOf: text.unicodeScalars.filter { $0.properties.generalCategory != .control })
        var clean = trim(String(scalars))
        if clean.unicodeScalars.count > maxContact {
            var cut = String.UnicodeScalarView()
            cut.append(contentsOf: clean.unicodeScalars.prefix(maxContact))
            clean = trim(String(cut))
        }
        return clean.isEmpty ? nil : clean
    }

    /// How long the note is, in code points (what the counter shows).
    public static func length(_ text: String) -> Int { cleanMessage(text, maxMessage: Int.max).unicodeScalars.count }

    /// The request body for a draft (nil: nothing to send). The relay posts everything at the top level on GitHub, for
    /// anyone to read: the email and the device facts go only in `private`, which is never posted (a relay that doesn't
    /// know it ignores it).
    public static func body(_ draft: FeedbackDraft, device: FeedbackDevice, maxMessage: Int = maxMessage, maxContact: Int = maxContact) -> FeedbackBody? {
        let message = cleanMessage(draft.message, maxMessage: maxMessage)
        guard !message.isEmpty else { return nil }
        let contact = cleanContact(draft.contact, maxContact: maxContact)
        let platform = device.platform.lowercased()
        let version = device.appVersion.flatMap(nonEmpty).map { v in device.build.flatMap(nonEmpty).map { "\(v) (\($0))" } ?? v }
        func known(_ facts: [(String, String?)]) -> [(String, String)] { facts.compactMap { key, value in value.flatMap(nonEmpty).map { (key, $0) } } }
        return FeedbackBody(
            message: message,
            title: title(draft.kind, platform: device.platform, message: message),
            clientID: draft.clientID,
            labels: ["kind:\(draft.kind.rawValue)", "platform:\(platform)", "source:\(draft.source.rawValue)"],
            metadata: known([("Platform", platform), ("App version", version), ("Source", draft.source.rawValue)]),
            privateContact: contact,
            privateMetadata: known([("OS", device.os), ("Device", device.device), ("Language", device.language), ("Screen", device.screen)]))
    }

    /// The issue's title: "<Kind> · <Platform>: " and the note's first line, trimmed; longer than `maxTitle` code
    /// points: cut to one less, trimmed, and ended with "…" (C# Feedback.Title). The whole note is in the body.
    public static func title(_ kind: FeedbackKind, platform: String, message: String) -> String {
        let firstLine = text(message.unicodeScalars.prefix { $0 != "\n" })
        let full = "\(kind.label) · \(platform): \(trim(firstLine))"
        guard full.unicodeScalars.count > maxTitle else { return full }
        return trim(text(full.unicodeScalars.prefix(maxTitle - 1))) + "…"
    }

    /// What an answer means: 2xx sent; no answer, 408, 429 or 5xx try again; 409 another note's id; anything
    /// else failed.
    public static func classify(status: Int?) -> FeedbackOutcome {
        guard let status else { return .retry }
        if (200..<300).contains(status) { return .sent }
        if status == 408 || status == 429 || (500..<600).contains(status) { return .retry }
        if status == 409 { return .changed }
        return .failed
    }

    /// The same, with what the answer says. Sent only with the relay's `ref`: a Wi-Fi's sign-in page answers 200 too. And
    /// for a note that had an email, a reply is only promised when the relay says it kept it (`"contact": "kept"`): an
    /// older relay takes the note and drops the email without a word.
    public static func classify(status: Int?, gaveContact: Bool, answer: Data) -> FeedbackOutcome {
        let outcome = classify(status: status)
        guard outcome == .sent else { return outcome }
        let said = try? JSONSerialization.jsonObject(with: answer) as? [String: Any]
        guard let ref = said?["ref"] as? String, !ref.isEmpty else { return .retry }
        return !gaveContact || said?["contact"] as? String == "kept" ? .sent : .sentNoReply
    }

    /// What makes a note the same one when it's sent again: its kind, and the text and address as they are sent.
    public static func tryKey(_ draft: FeedbackDraft) -> String {
        [draft.kind.rawValue, cleanMessage(draft.message), cleanContact(draft.contact) ?? ""].joined(separator: "\0")
    }

    /// The id to send with. The relay keeps one note per id, so the same note sent again keeps its id; once it was edited
    /// after a try (`tried`: that try's key, "" when its id can't be used again) it's another note, with a new one.
    public static func clientID(_ id: String, tried: String?, key: String) -> String {
        tried == nil || tried == key ? id : UUID().uuidString.lowercased()
    }

    /// Whether this build sends for real: release builds always; debug builds only with ONETHING_FEEDBACK_SEND=1.
    public static func sendsForReal(debugBuild: Bool, environment: [String: String]) -> Bool {
        !debugBuild || environment[sendVariable] == "1"
    }

    /// A debug build (this package built with DEBUG).
    public static var isDebugBuild: Bool {
        #if DEBUG
        return true
        #else
        return false
        #endif
    }

    private static func trim(_ text: String) -> String { text.trimmingCharacters(in: .whitespacesAndNewlines) }

    private static func text<S: Sequence>(_ scalars: S) -> String where S.Element == Unicode.Scalar {
        var view = String.UnicodeScalarView()
        view.append(contentsOf: scalars)
        return String(view)
    }
    private static func nonEmpty(_ text: String) -> String? { text.isEmpty ? nil : text }
}

public enum FeedbackKind: String, CaseIterable, Identifiable, Sendable {
    case bug, idea, other
    public var id: String { rawValue }
    public var label: String {
        switch self {
        case .bug: return "Bug"
        case .idea: return "Idea"
        case .other: return "Other"
        }
    }
}

/// How the sheet was opened.
public enum FeedbackSource: String, CaseIterable, Identifiable, Sendable {
    case button, shake, page, qr
    public var id: String { rawValue }
}

public enum FeedbackOutcome: String, Sendable {
    /// `sentNoReply`: filed, but the email that came with it wasn't kept.
    /// `changed`: the relay has another note with this id (an earlier try did arrive); the draft stays, for a new id.
    case sent, sentNoReply, retry, changed, failed

    /// The note got there: nothing to send again.
    public var isSent: Bool { self == .sent || self == .sentNoReply }

    /// What the sheet says.
    public var text: String {
        switch self {
        case .sent: return Feedback.sentText
        case .sentNoReply: return Feedback.sentNoReplyText
        case .retry: return Feedback.retryText
        case .changed: return Feedback.changedText
        case .failed: return Feedback.failedText
        }
    }
}

/// What was typed in the sheet. The clientID stays while the same note is sent again (Feedback.clientID).
public struct FeedbackDraft: Sendable {
    public var kind: FeedbackKind
    public var message: String
    public var contact: String?
    public var source: FeedbackSource
    public var clientID: String

    public init(kind: FeedbackKind = .bug, message: String = "", contact: String? = nil, source: FeedbackSource = .button, clientID: String = UUID().uuidString.lowercased()) {
        self.kind = kind
        self.message = message
        self.contact = contact
        self.source = source
        self.clientID = clientID
    }
}

/// Coarse facts about the device (no ids of the person or the install, no location, nothing from the tasks).
public struct FeedbackDevice: Sendable {
    /// iOS, iPadOS, macOS… (as shown in the title).
    public var platform: String
    public var appVersion: String?
    public var build: String?
    public var os: String?
    public var device: String?
    public var language: String?
    public var screen: String?

    public init(platform: String, appVersion: String? = nil, build: String? = nil, os: String? = nil, device: String? = nil, language: String? = nil, screen: String? = nil) {
        self.platform = platform
        self.appVersion = appVersion
        self.build = build
        self.os = os
        self.device = device
        self.language = language
        self.screen = screen
    }
}

/// The request body, in the relay's key order (metadata keys in order too). Public but for the `private…` parts.
public struct FeedbackBody: Sendable, Equatable {
    public var message: String
    public var title: String
    public var clientID: String
    public var labels: [String]
    public var metadata: [(String, String)]
    /// The email for a reply: never posted.
    public var privateContact: String?
    /// The device facts (OS, Device, Language, Screen): never posted.
    public var privateMetadata: [(String, String)]

    public static func == (a: FeedbackBody, b: FeedbackBody) -> Bool {
        a.json() == b.json()
    }

    /// The JSON, written by hand so the keys keep their order.
    public func json() -> Data { json(withPrivate: true) }

    /// The public part only (the reply address and the device facts stay out of the log).
    func publicJSON() -> Data { json(withPrivate: false) }

    private func json(withPrivate: Bool) -> Data {
        func string(_ s: String) -> String {
            let encoder = JSONEncoder()
            encoder.outputFormatting = .withoutEscapingSlashes
            return String(decoding: (try? encoder.encode(s)) ?? Data("\"\"".utf8), as: UTF8.self)
        }
        var parts = ["\"message\":\(string(message))", "\"title\":\(string(title))"]
        parts.append("\"clientID\":\(string(clientID))")
        parts.append("\"labels\":[\(labels.map(string).joined(separator: ","))]")
        func object(_ facts: [(String, String)]) -> String { "{\(facts.map { "\(string($0.0)):\(string($0.1))" }.joined(separator: ","))}" }
        parts.append("\"metadata\":\(object(metadata))")
        let kept = [privateContact.map { "\"contact\":\(string($0))" }, privateMetadata.isEmpty ? nil : "\"metadata\":\(object(privateMetadata))"].compactMap { $0 }
        if withPrivate, !kept.isEmpty { parts.append("\"private\":{\(kept.joined(separator: ","))}") }
        return Data("{\(parts.joined(separator: ","))}".utf8)
    }
}

/// Sends a note to the relay. Debug builds log it instead unless ONETHING_FEEDBACK_SEND=1.
public struct FeedbackClient: Sendable {
    public var session: URLSession
    public var endpoint: URL
    public var sendsForReal: Bool
    public var log: @Sendable (String) -> Void

    public init(session: URLSession = .shared,
                endpoint: URL = Feedback.relayURL,
                sendsForReal: Bool = Feedback.sendsForReal(debugBuild: Feedback.isDebugBuild, environment: ProcessInfo.processInfo.environment),
                log: @escaping @Sendable (String) -> Void = { print($0) }) {
        self.session = session
        self.endpoint = endpoint
        self.sendsForReal = sendsForReal
        self.log = log
    }

    public func request(_ body: FeedbackBody) -> URLRequest {
        var request = URLRequest(url: endpoint, timeoutInterval: 20)
        request.httpMethod = "POST"
        request.setValue("Bearer \(Feedback.publicKey)", forHTTPHeaderField: "Authorization")
        request.setValue("application/json", forHTTPHeaderField: "Content-Type")
        request.httpBody = body.json()
        return request
    }

    public func send(_ body: FeedbackBody) async -> FeedbackOutcome {
        let request = request(body)
        guard sendsForReal else {
            log("Feedback (not sent: a debug build; set \(Feedback.sendVariable)=1 to send) POST \(endpoint.absoluteString) \(String(decoding: body.publicJSON(), as: UTF8.self))")
            return .sent
        }
        do {
            let (answer, response) = try await session.data(for: request)
            return Feedback.classify(status: (response as? HTTPURLResponse)?.statusCode, gaveContact: body.privateContact != nil, answer: answer)
        } catch {
            return .retry
        }
    }
}
