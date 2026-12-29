import Foundation

/// The page the web view opens, and what the two say to each other (`docs/app-bridge.md`).
enum ChatPage {
    static let version = "1.0.0"
    static let handlerName = "fellix"
    static let keyCharacters = CharacterSet.alphanumerics.intersection(CharacterSet(charactersIn: "\u{0}"..."\u{7F}"))
        .union(CharacterSet(charactersIn: "_-"))

    static func url(host: URL, key: String, app: String?) -> URL {
        var parts = URLComponents(url: host.appendingPathComponent("app"), resolvingAgainstBaseURL: false)!
        parts.queryItems = [
            URLQueryItem(name: "k", value: key),
            URLQueryItem(name: "platform", value: "ios"),
            URLQueryItem(name: "sdk", value: version),
            URLQueryItem(name: "app", value: app),
        ].filter { $0.value != nil }
        return parts.url!
    }

    /// The scheme, the host and the port, which together say who a page is.
    static func isSameOrigin(_ url: URL, _ host: URL) -> Bool {
        url.scheme?.lowercased() == host.scheme?.lowercased() && url.host?.lowercased() == host.host?.lowercased()
            && port(url) == port(host)
    }

    /// The same for a message's sender. WebKit gives its host in small letters, an IPv6 one in brackets, and port 0
    /// for the scheme's own.
    static func isFrom(_ scheme: String, _ name: String, _ port: Int, _ host: URL) -> Bool {
        let own = scheme.lowercased() == "http" ? 80 : 443
        return scheme.lowercased() == host.scheme?.lowercased() && bare(name) == bare(host.host ?? "")
            && (port == 0 ? own : port) == Self.port(host)
    }

    private static func bare(_ name: String) -> String { name.lowercased().trimmingCharacters(in: CharacterSet(charactersIn: "[]")) }

    static func port(_ url: URL) -> Int { url.port ?? (url.scheme?.lowercased() == "http" ? 80 : 443) }

    private static let unopenable: Set<String> = ["javascript", "file", "data", "about", "blob"]

    /// A link that leaves the chat goes to the app or the system; one that names code or a local file goes nowhere.
    static func opensOutside(_ url: URL) -> Bool {
        guard let scheme = url.scheme?.lowercased() else { return false }
        return !unopenable.contains(scheme)
    }

    static func script(_ command: ChatCommand) -> String {
        let data = (try? JSONSerialization.data(withJSONObject: command.body, options: [.sortedKeys])) ?? Data("{}".utf8)
        // U+2028 and U+2029 end a line in older JavaScript, though JSON leaves them bare.
        let json = String(decoding: data, as: UTF8.self)
            .replacingOccurrences(of: "\u{2028}", with: "\\u2028").replacingOccurrences(of: "\u{2029}", with: "\\u2029")
        return "window.FellixApp&&window.FellixApp.receive(\(json))"
    }
}

struct ChatCommand {
    var body: [String: Any]

    static func boot(jwt: String?, attributes: [String: FellixAttribute], language: String, scheme: String?, open: Bool,
                     destination: FellixDestination?, push: ChatPushToken? = nil, reset: Bool,
                     signOut: String? = nil) -> ChatCommand {
        var body: [String: Any] = ["type": "boot", "attributes": json(attributes), "language": language, "open": open]
        if let jwt { body["jwt"] = jwt }
        if let scheme { body["scheme"] = scheme }
        if let destination { body["target"] = target(destination) }
        if let push { body["push"] = push.body }
        if reset { body["reset"] = true }
        if let signOut { body["sign_out"] = signOut }
        return ChatCommand(body: body)
    }

    static func identify(_ jwt: String?) -> ChatCommand { ChatCommand(body: ["type": "identify", "jwt": jwt ?? NSNull()]) }
    static func attributes(_ given: [String: FellixAttribute]) -> ChatCommand {
        ChatCommand(body: ["type": "attributes", "attributes": json(given)])
    }
    static func context(language: String, scheme: String?) -> ChatCommand {
        ChatCommand(body: ["type": "context", "language": language, "scheme": scheme ?? NSNull()])
    }
    static func track(id: String, name: String) -> ChatCommand { ChatCommand(body: ["type": "track", "id": id, "name": name]) }
    static func visibility(_ open: Bool) -> ChatCommand { ChatCommand(body: ["type": "visibility", "open": open]) }
    static func go(_ destination: FellixDestination) -> ChatCommand {
        ChatCommand(body: ["type": "go", "target": target(destination)])
    }
    static func push(_ token: ChatPushToken) -> ChatCommand { ChatCommand(body: ["type": "push", "push": token.body]) }
    static func proof(_ proof: String?, for challenge: String) -> ChatCommand {
        ChatCommand(body: ["type": "proof", "challenge": challenge, "proof": proof ?? NSNull()])
    }
    static func logout(_ signOut: String) -> ChatCommand { ChatCommand(body: ["type": "logout", "sign_out": signOut]) }

    static func target(_ destination: FellixDestination) -> [String: Any] {
        switch destination {
        case .chat: ["view": "chat"]
        case .help: ["view": "help"]
        case .booking: ["view": "schedule"]
        case let .conversation(id): ["conversation_id": id]
        case let .article(id): ["article_id": id]
        case let .composer(text): ["view": "chat", "text": text]
        case let .button(key, text): text.map { ["button": key, "text": $0] } ?? ["button": key]
        }
    }

    private static func json(_ attributes: [String: FellixAttribute]) -> [String: Any] {
        attributes.compactMapValues { value -> Any? in
            switch value {
            case let .string(text): return text
            case let .number(number): return number.isFinite ? number : nil
            case let .bool(flag): return flag
            }
        }
    }
}

enum ChatEvent: Equatable {
    case loaded
    case ready
    case unread(Int)
    case close
    case tokenNeeded
    case tracked(String)
    case signedOut(String)
    case file(name: String, text: String)
    case proofNeeded(challenge: String)

    /// Nil for an event a later page may send that this version does not know.
    init?(json: String) {
        guard let body = (try? JSONSerialization.jsonObject(with: Data(json.utf8))) as? [String: Any],
              let type = body["type"] as? String else { return nil }
        switch type {
        case "loaded": self = .loaded
        case "ready": self = .ready
        case "unread": self = .unread(max(0, body["count"] as? Int ?? 0))
        case "close": self = .close
        case "token_needed": self = .tokenNeeded
        case "signed_out": self = .signedOut(body["id"] as? String ?? "")
        case "tracked":
            guard let id = body["id"] as? String else { return nil }
            self = .tracked(id)
        case "file":
            guard let name = body["name"] as? String, let text = body["text"] as? String else { return nil }
            self = .file(name: (name as NSString).lastPathComponent, text: text)
        case "proof_needed":
            guard let challenge = body["challenge"] as? String, !challenge.isEmpty else { return nil }
            self = .proofNeeded(challenge: challenge)
        default: return nil
        }
    }
}
