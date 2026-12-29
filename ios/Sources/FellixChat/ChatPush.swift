import Foundation
import UserNotifications

/// Where this phone's pushes go: Apple's own token, or Firebase's.
struct ChatPushToken: Equatable {
    let provider: String
    let token: String
    var sandbox = false

    static func apple(_ token: String) -> ChatPushToken {
        ChatPushToken(provider: "apns", token: token.lowercased(), sandbox: ChatPush.isDevelopmentBuild)
    }

    static func firebase(_ token: String) -> ChatPushToken { ChatPushToken(provider: "fcm", token: token) }

    /// For React Native, whose libraries give either kind as text. Apple's is hex; a Firebase token never is.
    init?(text: String) {
        let text = text.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !text.isEmpty else { return nil }
        self = text.count >= 64 && text.utf8.allSatisfy(Self.hex.contains) ? .apple(text) : .firebase(text)
    }

    init(provider: String, token: String, sandbox: Bool = false) {
        self.provider = provider
        self.token = token
        self.sandbox = sandbox
    }

    private static let hex = Set("0123456789abcdefABCDEF".utf8)

    var body: [String: Any] {
        var body: [String: Any] = ["provider": provider, "token": token]
        if sandbox { body["sandbox"] = true }
        return body
    }
}

enum ChatPush {
    /// Set on every push of the chat, so an app that takes pushes of its own can tell them apart.
    static func isOurs(_ userInfo: [AnyHashable: Any]) -> Bool { userInfo["fellix"] as? String == "chat" }

    static func destination(_ userInfo: [AnyHashable: Any]) -> FellixDestination {
        let id = (userInfo["conversation_id"] as? String).flatMap(Int.init) ?? userInfo["conversation_id"] as? Int ?? 0
        return id > 0 ? .conversation(id: id) : .chat
    }

    /// Apple takes the pushes of a development build on another server. The build says which in its provisioning profile;
    /// an App Store build has none.
    static let isDevelopmentBuild: Bool = {
        #if targetEnvironment(simulator)
        return true
        #else
        guard let url = Bundle.main.url(forResource: "embedded", withExtension: "mobileprovision"),
              let profile = try? Data(contentsOf: url) else { return false }
        return environment(ofProfile: profile) == "development"
        #endif
    }()

    /// The profile is a signed envelope with a property list inside.
    static func environment(ofProfile profile: Data) -> String? {
        guard let start = profile.range(of: Data("<?xml".utf8)),
              let end = profile.range(of: Data("</plist>".utf8), in: start.lowerBound..<profile.endIndex),
              let plist = try? PropertyListSerialization.propertyList(from: profile[start.lowerBound..<end.upperBound], format: nil),
              let entitlements = (plist as? [String: Any])?["Entitlements"] as? [String: Any]
        else { return nil }
        return entitlements["aps-environment"] as? String
    }

    /// What the person now reads in the chat need not wait in Notification Centre.
    static func clearDelivered() {
        // A test bundle without an app has no Notification Centre, and asking for it ends the process.
        guard Bundle.main.bundleURL.pathExtension == "app" else { return }
        let center = UNUserNotificationCenter.current()
        center.getDeliveredNotifications { delivered in
            let read = delivered.filter { isOurs($0.request.content.userInfo) }.map(\.request.identifier)
            if !read.isEmpty { center.removeDeliveredNotifications(withIdentifiers: read) }
        }
    }
}
