import FellixChat
import SwiftUI
import UserNotifications

/// FELLIX_KEY and FELLIX_HOST come from the scheme's environment; FELLIX_JWT names a person when it is set. They are kept for
/// a start by a pressed push, which has no environment.
private let settings: [String: String] = {
    let given = ProcessInfo.processInfo.environment.filter { $0.key.hasPrefix("FELLIX_") }
    if given["FELLIX_KEY"] != nil { UserDefaults.standard.set(given, forKey: "settings") }
    return UserDefaults.standard.dictionary(forKey: "settings") as? [String: String] ?? given
}()

final class ExampleDelegate: NSObject, UIApplicationDelegate, UNUserNotificationCenterDelegate {
    func application(_ application: UIApplication, didFinishLaunchingWithOptions options: [UIApplication.LaunchOptionsKey: Any]?) -> Bool {
        UNUserNotificationCenter.current().delegate = self
        // An app that asks its server for the token has it a little later than its first screen.
        if UserDefaults.standard.bool(forKey: "signedIn"), let jwt = settings["FELLIX_JWT"] {
            DispatchQueue.main.asyncAfter(deadline: .now() + 4) { try? FellixChat.login(userJwt: jwt) }
        }
        if let token = settings["FELLIX_PUSH_TOKEN"] { try? FellixChat.setPushToken(firebase: token) }
        return true
    }

    func application(_ application: UIApplication, didRegisterForRemoteNotificationsWithDeviceToken deviceToken: Data) {
        try? FellixChat.setPushToken(deviceToken)
    }

    @MainActor
    func userNotificationCenter(_ center: UNUserNotificationCenter, didReceive response: UNNotificationResponse) async {
        _ = try? FellixChat.handlePush(response.notification.request.content.userInfo)
    }

    @MainActor
    func userNotificationCenter(_ center: UNUserNotificationCenter, willPresent notification: UNNotification) async -> UNNotificationPresentationOptions {
        FellixChat.isPresented && FellixChat.isFellixPush(notification.request.content.userInfo) ? [] : [.banner, .list]
    }
}

/// The push Fellix sends, made on the phone itself: in 4 seconds, so the app can be closed first.
private func takeAPush() {
    let content = UNMutableNotificationContent()
    content.title = "Acme"
    content.body = "Your refund is on its way."
    content.userInfo = ["fellix": "chat", "conversation_id": settings["FELLIX_CONVERSATION"] ?? "", "unread_count": "1"]
    UNUserNotificationCenter.current().add(
        UNNotificationRequest(identifier: UUID().uuidString, content: content, trigger: UNTimeIntervalNotificationTrigger(timeInterval: 4, repeats: false)))
}

@main
struct ExampleApp: App {
    @UIApplicationDelegateAdaptor(ExampleDelegate.self) private var delegate

    init() {
        var options = FellixOptions(language: settings["FELLIX_LANGUAGE"])
        if let host = settings["FELLIX_HOST"].flatMap(URL.init(string:)) { options.host = host }
        try? FellixChat.configure(key: settings["FELLIX_KEY"] ?? "", options: options)
        try? FellixChat.setUserJwtProvider { settings["FELLIX_JWT"] }
    }

    var body: some Scene { WindowGroup { ExampleView() } }
}

/// The same person, with a signature the server refuses, as it refuses a token that ran out.
private func refused(_ jwt: String) -> String {
    guard let dot = jwt.lastIndex(of: ".") else { return jwt }
    return jwt[...dot] + String(jwt[jwt.index(after: dot)...].reversed())
}

struct ExampleView: View {
    @State private var unread = 0
    @State private var launcher = false
    @State private var problem = ""

    var body: some View {
        List {
            Section("Open") {
                button("Chat") { try FellixChat.present() }
                button("Help centre") { try FellixChat.present(.help) }
                button("Book") { try FellixChat.present(.booking) }
                button("Write a message") { try FellixChat.present(.composer(text: "My card does not scan")) }
                button("Press a chat button") {
                    try FellixChat.present(.button(key: settings["FELLIX_BUTTON"] ?? "talk-to-us"))
                }
            }
            Section("Push") {
                button("Allow pushes") {
                    UNUserNotificationCenter.current().requestAuthorization(options: [.alert, .sound]) { allowed, _ in
                        if allowed { DispatchQueue.main.async { UIApplication.shared.registerForRemoteNotifications() } }
                    }
                }
                button("Take a push") { takeAPush() }
            }
            Section("Person") {
                button("Sign in") {
                    try FellixChat.login(userJwt: settings["FELLIX_JWT"] ?? "")
                    UserDefaults.standard.set(true, forKey: "signedIn")
                }
                button("Sign in with a refused token") { try FellixChat.login(userJwt: refused(settings["FELLIX_JWT"] ?? "")) }
                button("Sign out") {
                    try FellixChat.logout()
                    UserDefaults.standard.set(false, forKey: "signedIn")
                }
                button("Send attributes") { try FellixChat.setAttributes(["plan": "pro", "seats": 3]) }
                button("Track order_placed") { try FellixChat.track("order_placed") }
            }
            Section("State") {
                Text("Unread: \(unread)").accessibilityIdentifier("unread")
                button("Launcher") {
                    launcher.toggle()
                    try FellixChat.setLauncherVisible(launcher)
                }
                if !problem.isEmpty { Text(problem).accessibilityIdentifier("problem") }
            }
        }
        .onReceive(NotificationCenter.default.publisher(for: FellixChat.unreadCountDidChange)) { _ in unread = FellixChat.unreadCount }
    }

    private func button(_ title: String, _ action: @escaping () throws -> Void) -> some View {
        Button(title) { run(action) }
    }

    private func run(_ action: () throws -> Void) {
        do { try action() } catch { problem = error.localizedDescription }
    }
}
