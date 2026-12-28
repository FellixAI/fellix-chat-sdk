import FellixChat
import SwiftUI

/// FELLIX_KEY and FELLIX_HOST come from the scheme's environment; FELLIX_JWT names a person when it is set.
@main
struct ExampleApp: App {
    init() {
        let environment = ProcessInfo.processInfo.environment
        var options = FellixOptions(language: environment["FELLIX_LANGUAGE"])
        if let host = environment["FELLIX_HOST"].flatMap(URL.init(string:)) { options.host = host }
        try? FellixChat.configure(key: environment["FELLIX_KEY"] ?? "", options: options)
        try? FellixChat.setUserJwtProvider { environment["FELLIX_JWT"] }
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
                    try FellixChat.present(.button(key: ProcessInfo.processInfo.environment["FELLIX_BUTTON"] ?? "talk-to-us"))
                }
            }
            Section("Person") {
                button("Sign in") { try FellixChat.login(userJwt: ProcessInfo.processInfo.environment["FELLIX_JWT"] ?? "") }
                button("Sign in with a refused token") { try FellixChat.login(userJwt: refused(ProcessInfo.processInfo.environment["FELLIX_JWT"] ?? "")) }
                button("Sign out") { try FellixChat.logout() }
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
