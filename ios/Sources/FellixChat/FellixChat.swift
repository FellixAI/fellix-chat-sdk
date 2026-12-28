import UIKit

/// Where the chat opens.
public enum FellixDestination: Equatable, Sendable {
    /// The conversation the person is in, or a new one.
    case chat
    /// The help centre.
    case help
    /// The booking calendar.
    case booking
    case conversation(id: Int)
    case article(id: Int)
    /// The message box with this text in it. The person sends it; the SDK never does.
    case composer(text: String)
    /// Presses the chat button with this key, as its button on your website does: the button's message is sent, or `text`
    /// in its place. A key the chat does not have only opens the chat.
    case button(key: String, text: String? = nil)
}

/// A plain value the team sees beside the person: text, a number or yes/no.
public enum FellixAttribute: Equatable, Sendable {
    case string(String)
    case number(Double)
    case bool(Bool)
}

extension FellixAttribute: ExpressibleByStringLiteral, ExpressibleByIntegerLiteral, ExpressibleByFloatLiteral,
    ExpressibleByBooleanLiteral {
    public init(stringLiteral value: String) { self = .string(value) }
    public init(integerLiteral value: Int) { self = .number(Double(value)) }
    public init(floatLiteral value: Double) { self = .number(value) }
    public init(booleanLiteral value: Bool) { self = .bool(value) }
}

public enum FellixAppearance: Sendable {
    /// Follows the phone.
    case system
    case light
    case dark
}

public struct FellixOptions: Sendable {
    /// The chat's language as a tag ("tr", "pt-BR"). Nil follows the app's own language.
    public var language: String?
    public var appearance: FellixAppearance
    /// Loads the chat when it is configured, so it opens at once and the unread count is known. Off, it loads on the
    /// first `present`, and the unread count stays 0 until then.
    public var preloads: Bool
    /// Fellix's own address. Changed only to test against another environment.
    public var host: URL

    public init(language: String? = nil, appearance: FellixAppearance = .system, preloads: Bool = true,
                host: URL = URL(string: "https://widget.fellix.ai")!) {
        self.language = language
        self.appearance = appearance
        self.preloads = preloads
        self.host = host
    }
}

public enum FellixChatError: LocalizedError, Equatable {
    /// `configure` was not called.
    case notConfigured
    /// The channel key is empty, or holds something other than a key.
    case invalidKey
    /// No screen is there to present from.
    case noPresenter

    /// The same codes as the Android and React Native packages.
    public var code: String {
        switch self {
        case .notConfigured: "not_configured"
        case .invalidKey: "invalid_key"
        case .noPresenter: "no_presenter"
        }
    }

    public var errorDescription: String? {
        switch self {
        case .notConfigured: "Call FellixChat.configure(key:) first."
        case .invalidKey: "The Fellix channel key is not valid."
        case .noPresenter: "There is no screen to present the chat from."
        }
    }
}

/// The Fellix chat inside your app.
///
///     try FellixChat.configure(key: "wc_pk_…")
///     try FellixChat.login(userJwt: tokenFromYourServer)
///     try FellixChat.present()
@MainActor
public enum FellixChat {
    /// Posted on the main thread when `unreadCount` changes.
    public static let unreadCountDidChange = Notification.Name("ai.fellix.chat.unreadCountDidChange")

    /// Asked before a link of the chat opens outside the app. Return true when the app opened it itself.
    public static var onLink: ((URL) -> Bool)?

    static var session: ChatSession?

    /// Replies the person has not seen. It is live while the app runs and the chat is loaded.
    public static var unreadCount: Int { session?.unread ?? 0 }

    public static var isPresented: Bool { session?.isPresented ?? false }

    /// Call once, when the app starts. A second call with the same key changes nothing; another key starts over.
    public static func configure(key: String, options: FellixOptions = FellixOptions()) throws {
        let key = key.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !key.isEmpty, key.unicodeScalars.allSatisfy(ChatPage.keyCharacters.contains) else { throw FellixChatError.invalidKey }
        if session?.key == key { return }
        session?.end()
        let next = ChatSession(key: key, options: options)
        session = next
        if options.preloads { next.loadWhenActive() }
    }

    /// Names the person with a token your server signed with the channel's identity secret. Call it on each start of the
    /// app while the person is signed in: the SDK does not keep the token.
    public static func login(userJwt: String) throws { try configured().login(jwt: userJwt) }

    /// Asked for a new token when Fellix refuses the one from `login`, as it does once it ran out in an app that stays open
    /// for days. Answer nil when there is none.
    public static func setUserJwtProvider(_ provider: (@MainActor () async -> String?)?) throws {
        try configured().jwtProvider = provider
    }

    /// The person signed out: their conversation leaves this device, and the next person starts a new one.
    public static func logout() throws { try configured().logout() }

    /// Adds to what the team sees beside the person. These are the app's claims; what must be trusted goes in the token.
    public static func setAttributes(_ attributes: [String: FellixAttribute]) throws { try configured().merge(attributes) }

    /// Records something the person did, for targeting rules and analytics.
    public static func track(_ name: String) throws { try configured().track(name) }

    public static func setLanguage(_ language: String?) throws { try configured().setLanguage(language) }

    public static func setAppearance(_ appearance: FellixAppearance) throws { try configured().setAppearance(appearance) }

    /// Opens the chat over the current screen, or moves an open chat to `destination`.
    public static func present(_ destination: FellixDestination = .chat, from presenter: UIViewController? = nil) throws {
        try configured().present(destination, from: presenter)
    }

    /// The phone's token, as `application(_:didRegisterForRemoteNotificationsWithDeviceToken:)` gives it. Give it on each
    /// start: replies then reach the person as a push while the app is closed. Upload your Apple key in Fellix first.
    public static func setPushToken(_ deviceToken: Data) throws {
        try configured().setPushToken(.apple(deviceToken.map { String(format: "%02x", $0) }.joined()))
    }

    /// The same for an app that takes its pushes through Firebase: the token of `Messaging.messaging().token`.
    public static func setPushToken(firebase token: String) throws {
        let token = token.trimmingCharacters(in: .whitespacesAndNewlines)
        if !token.isEmpty { try configured().setPushToken(.firebase(token)) }
    }

    /// For React Native: either token as text. Apple's is hex.
    static func setPushToken(text: String) throws {
        if let token = ChatPushToken(text: text) { try configured().setPushToken(token) }
    }

    /// Whether a push is the chat's, for an app that takes pushes of its own.
    nonisolated public static func isFellixPush(_ userInfo: [AnyHashable: Any]) -> Bool { ChatPush.isOurs(userInfo) }

    /// Opens the conversation of the push the person pressed. False, and nothing happens, when the push is not the chat's.
    @discardableResult
    public static func handlePush(_ userInfo: [AnyHashable: Any]) throws -> Bool {
        guard ChatPush.isOurs(userInfo) else { return false }
        try configured().open(push: userInfo)
        return true
    }

    public static func dismiss(animated: Bool = true) { session?.dismiss(animated: animated) }

    /// Shows or hides a round chat button above every screen. Hidden until this asks for it.
    public static func setLauncherVisible(_ visible: Bool) throws { try configured().setLauncherVisible(visible) }

    /// Lifts the launcher off the bottom, for a tab bar.
    public static func setLauncherBottomPadding(_ padding: CGFloat) throws { try configured().setLauncherBottomPadding(padding) }

    private static func configured() throws -> ChatSession {
        guard let session else { throw FellixChatError.notConfigured }
        return session
    }
}
