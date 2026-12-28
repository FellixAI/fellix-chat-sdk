import UIKit

/// What Objective-C can reach of the Swift package.
@MainActor
@objc(RNFellixChatAdapter)
public final class RNFellixChatAdapter: NSObject {
    private let onLink: (String) -> Void
    private let onUserJwtNeeded: (String) -> Void
    private var observer: NSObjectProtocol?
    private var questions: [String: CheckedContinuation<String?, Never>] = [:]

    @objc public init(onUnread: @escaping (Int) -> Void, onLink: @escaping (String) -> Void,
                      onUserJwtNeeded: @escaping (String) -> Void) {
        self.onLink = onLink
        self.onUserJwtNeeded = onUserJwtNeeded
        super.init()
        observer = NotificationCenter.default.addObserver(forName: FellixChat.unreadCountDidChange, object: nil, queue: .main) { _ in
            MainActor.assumeIsolated { onUnread(FellixChat.unreadCount) }
        }
    }

    @objc public static var unreadCount: Int { FellixChat.unreadCount }

    /// The JavaScript side went away, as it does on a reload. The chat itself stays.
    @objc public func stop() {
        observer.map(NotificationCenter.default.removeObserver)
        observer = nil
        FellixChat.onLink = nil
        try? FellixChat.setUserJwtProvider(nil)
        for id in questions.keys { answerUserJwt(id, userJwt: nil) }
    }

    @objc public func setProvidesUserJwt(_ provides: Bool) throws {
        let provider: @MainActor () async -> String? = { [weak self] in
            guard let self else { return nil }
            return await self.ask()
        }
        try coded { try FellixChat.setUserJwtProvider(provides ? provider : nil) }
    }

    @objc public func answerUserJwt(_ id: String, userJwt: String?) {
        questions.removeValue(forKey: id)?.resume(returning: userJwt)
    }

    private func ask() async -> String? {
        await withCheckedContinuation { answer in
            let id = UUID().uuidString
            questions[id] = answer
            onUserJwtNeeded(id)
        }
    }

    @objc public func configure(_ key: String, options: [String: Any]) throws {
        var chosen = FellixOptions(language: options["language"] as? String)
        chosen.appearance = Self.appearance(options["appearance"] as? String)
        chosen.preloads = options["preloads"] as? Bool ?? true
        if let host = (options["host"] as? String).flatMap(URL.init(string:)) { chosen.host = host }
        try coded { try FellixChat.configure(key: key, options: chosen) }
    }

    @objc public func login(_ userJwt: String) throws { try coded { try FellixChat.login(userJwt: userJwt) } }
    @objc public func logout() throws { try coded { try FellixChat.logout() } }
    @objc public func track(_ name: String) throws { try coded { try FellixChat.track(name) } }
    @objc public func dismiss() { FellixChat.dismiss() }
    @objc public func setLanguage(_ language: String?) throws { try coded { try FellixChat.setLanguage(language) } }

    @objc public func setAppearance(_ appearance: String) throws {
        try coded { try FellixChat.setAppearance(Self.appearance(appearance)) }
    }

    @objc public func setAttributes(_ attributes: [String: Any]) throws {
        let plain = attributes.compactMapValues { value -> FellixAttribute? in
            if let text = value as? String { return .string(text) }
            guard let number = value as? NSNumber else { return nil }
            return CFGetTypeID(number) == CFBooleanGetTypeID() ? .bool(number.boolValue) : .number(number.doubleValue)
        }
        try coded { try FellixChat.setAttributes(plain) }
    }

    @objc public func present(_ destination: [String: Any]) throws {
        let id = (destination["id"] as? NSNumber)?.intValue ?? 0
        let place: FellixDestination = switch destination["view"] as? String {
        case "help": .help
        case "booking": .booking
        case "conversation": .conversation(id: id)
        case "article": .article(id: id)
        case "composer": .composer(text: destination["text"] as? String ?? "")
        case "button": .button(key: destination["key"] as? String ?? "", text: destination["text"] as? String)
        default: .chat
        }
        try coded { try FellixChat.present(place) }
    }

    @objc public func setLauncherVisible(_ visible: Bool) throws { try coded { try FellixChat.setLauncherVisible(visible) } }

    @objc public func setLauncherBottomPadding(_ padding: Double) throws {
        try coded { try FellixChat.setLauncherBottomPadding(padding) }
    }

    @objc public func setPushToken(_ token: String) throws { try coded { try FellixChat.setPushToken(text: token) } }

    @objc public func setHandlesLinks(_ handles: Bool) {
        FellixChat.onLink = handles ? { [onLink] url in
            onLink(url.absoluteString)
            return true
        } : nil
    }

    private static func appearance(_ name: String?) -> FellixAppearance {
        switch name {
        case "light": .light
        case "dark": .dark
        default: .system
        }
    }

    private func coded(_ work: () throws -> Void) throws {
        do {
            try work()
        } catch let error as FellixChatError {
            throw NSError(domain: "ai.fellix.chat", code: 1,
                          userInfo: ["code": error.code, NSLocalizedDescriptionKey: error.localizedDescription])
        }
    }
}
