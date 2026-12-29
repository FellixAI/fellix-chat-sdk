import XCTest
@testable import FellixChat

final class ChatPageTests: XCTestCase {
    private let host = URL(string: "https://widget.fellix.ai")!

    private func body(_ command: ChatCommand) throws -> NSDictionary {
        let script = ChatPage.script(command)
        let start = try XCTUnwrap(script.range(of: "receive("))
        let json = script[start.upperBound...].dropLast()
        return try XCTUnwrap(JSONSerialization.jsonObject(with: Data(json.utf8)) as? NSDictionary)
    }

    func testTheAddressNamesTheKeyAndTheAppButNeverThePerson() {
        let url = ChatPage.url(host: host, key: "wc_pk_1", app: "com.acme.app")
        XCTAssertEqual(url.absoluteString, "https://widget.fellix.ai/app?k=wc_pk_1&platform=ios&sdk=\(ChatPage.version)&app=com.acme.app")
    }

    func testBootCarriesWhatTheAppSaidBeforeThePageLoaded() throws {
        let boot = ChatCommand.boot(jwt: "signed", attributes: ["plan": "pro", "seats": 3, "trial": true, "bad": .number(.nan)],
                                    language: "tr", scheme: "dark", open: true, destination: .conversation(id: 42), reset: true)
        XCTAssertEqual(try body(boot), [
            "type": "boot", "jwt": "signed", "attributes": ["plan": "pro", "seats": 3, "trial": true] as NSDictionary,
            "language": "tr", "scheme": "dark", "open": true, "target": ["conversation_id": 42] as NSDictionary, "reset": true,
        ] as NSDictionary)
    }

    func testEachDestinationHasItsPlace() {
        XCTAssertEqual(ChatCommand.target(.help) as NSDictionary, ["view": "help"])
        XCTAssertEqual(ChatCommand.target(.booking) as NSDictionary, ["view": "schedule"])
        XCTAssertEqual(ChatCommand.target(.article(id: 7)) as NSDictionary, ["article_id": 7])
        XCTAssertEqual(ChatCommand.target(.button(key: "branded-app")) as NSDictionary, ["button": "branded-app"])
        XCTAssertEqual(ChatCommand.target(.button(key: "branded-app", text: "Hi")) as NSDictionary, ["button": "branded-app", "text": "Hi"])
        XCTAssertEqual(ChatCommand.target(.composer(text: "Hi")) as NSDictionary, ["view": "chat", "text": "Hi"])
    }

    func testAPushTokenSaysWhoseItIs() throws {
        let apple = try XCTUnwrap(ChatPushToken(text: " " + String(repeating: "AB", count: 32) + "\n"))
        XCTAssertEqual(apple.provider, "apns")
        XCTAssertEqual(apple.token, String(repeating: "ab", count: 32))
        XCTAssertEqual(ChatPushToken(text: "dQw4:APA91bE-x_1")?.provider, "fcm")
        XCTAssertNil(ChatPushToken(text: " "))
        XCTAssertEqual(try body(.push(ChatPushToken(provider: "apns", token: "ab", sandbox: true))), [
            "type": "push", "push": ["provider": "apns", "token": "ab", "sandbox": true] as NSDictionary,
        ] as NSDictionary)
    }

    func testABuildSaysWhichOfApplesServersItsPushesComeFrom() {
        func profile(_ entitlements: String) -> Data {
            Data([0x30, 0x82]) + Data("<?xml version=\"1.0\"?><plist version=\"1.0\"><dict><key>Entitlements</key><dict>\(entitlements)</dict></dict></plist>".utf8) + Data([0, 1])
        }
        XCTAssertEqual(ChatPush.environment(ofProfile: profile("<key>aps-environment</key><string>development</string>")), "development")
        XCTAssertNil(ChatPush.environment(ofProfile: profile("")))
        XCTAssertNil(ChatPush.environment(ofProfile: Data("nonsense".utf8)))
    }

    func testAPushNamesItsConversation() {
        XCTAssertEqual(ChatPush.destination(["conversation_id": "42"]), .conversation(id: 42))
        XCTAssertEqual(ChatPush.destination(["conversation_id": "x"]), .chat)
        XCTAssertTrue(FellixChat.isFellixPush(["fellix": "chat"]))
        XCTAssertFalse(FellixChat.isFellixPush(["aps": [:] as [String: Any]]))
    }

    func testTextCannotEndTheScriptItTravelsIn() throws {
        let text = "\"); alert(1); //\n</script>\u{2028}\u{2029}'"
        let script = ChatPage.script(.go(.composer(text: text)))
        XCTAssertFalse(script.contains("\u{2028}"))
        XCTAssertFalse(script.contains("\n"))
        let target = try XCTUnwrap(body(.go(.composer(text: text)))["target"] as? NSDictionary)
        XCTAssertEqual(target["text"] as? String, text)
    }

    func testEventsAreReadAndUnknownOnesPassedOver() {
        XCTAssertEqual(ChatEvent(json: #"{"type":"loaded","bridge":1}"#), .loaded)
        XCTAssertEqual(ChatEvent(json: #"{"type":"unread","count":3}"#), .unread(3))
        XCTAssertEqual(ChatEvent(json: #"{"type":"unread","count":-3}"#), .unread(0))
        XCTAssertEqual(ChatEvent(json: #"{"type":"file","name":"../../x.ics","mime":"text/calendar","text":"A"}"#), .file(name: "x.ics", text: "A"))
        XCTAssertNil(ChatEvent(json: #"{"type":"later"}"#))
        XCTAssertNil(ChatEvent(json: "nonsense"))
    }

    func testOnlyOurOwnOriginCountsAsThePage() {
        XCTAssertTrue(ChatPage.isSameOrigin(URL(string: "https://widget.fellix.ai:443/?k=1")!, host))
        XCTAssertFalse(ChatPage.isSameOrigin(URL(string: "http://widget.fellix.ai/")!, host))
        XCTAssertFalse(ChatPage.isSameOrigin(URL(string: "https://widget.fellix.ai.evil.example/")!, host))
        XCTAssertFalse(ChatPage.isSameOrigin(URL(string: "https://widget.fellix.ai:8443/")!, host))
    }

    func testAPageIsKnownWhenTheAppWroteItsHostWithCapitals() {
        let host = URL(string: "http://Macs-MacBook.local:3103")!
        XCTAssertTrue(ChatPage.isFrom("http", "macs-macbook.local", 3103, host))
        XCTAssertFalse(ChatPage.isFrom("http", "other.local", 3103, host))
        XCTAssertFalse(ChatPage.isFrom("http", "macs-macbook.local", 0, host))
        XCTAssertTrue(ChatPage.isFrom("http", "[::1]", 3103, URL(string: "http://[::1]:3103")!))
        XCTAssertFalse(ChatPage.isFrom("http", "", 3103, host))
        XCTAssertTrue(ChatPage.isFrom("https", "widget.fellix.ai", 0, URL(string: "https://widget.fellix.ai")!))
    }

    func testCodeAndLocalFilesOpenNowhere() {
        for link in ["https://acme.com", "mailto:a@acme.com", "tel:+15550100", "acme://order/1"] {
            XCTAssertTrue(ChatPage.opensOutside(URL(string: link)!), link)
        }
        for link in ["javascript:alert(1)", "file:///etc/hosts", "data:text/html,x", "about:blank"] {
            XCTAssertFalse(ChatPage.opensOutside(URL(string: link)!), link)
        }
    }

    func testTheWordsFollowTheLanguageAndFallBackToEnglish() {
        XCTAssertEqual(ChatStrings.speaking("tr-TR").launcher, "Bize yazın")
        XCTAssertEqual(ChatStrings.speaking("pt_BR"), ChatStrings.table["pt"])
        XCTAssertEqual(ChatStrings.speaking("ja"), ChatStrings.table["en"])
        XCTAssertEqual(ChatStrings.table.count, 17)
    }
}

@MainActor
final class FellixChatTests: XCTestCase {
    override func tearDown() async throws {
        await MainActor.run {
            FellixChat.session?.end()
            FellixChat.session = nil
        }
    }

    func testNothingWorksBeforeConfigure() {
        XCTAssertThrowsError(try FellixChat.login(userJwt: "x")) { XCTAssertEqual(($0 as? FellixChatError)?.code, "not_configured") }
        XCTAssertEqual(FellixChat.unreadCount, 0)
    }

    func testAKeyThatIsNoKeyIsRefused() {
        for key in ["", "  ", "a b", "k&x=1", "ключ"] {
            XCTAssertThrowsError(try FellixChat.configure(key: key), key) { XCTAssertEqual($0 as? FellixChatError, .invalidKey) }
        }
    }

    func testTheSameKeyKeepsTheSessionAndAnotherStartsOver() throws {
        try FellixChat.configure(key: "wc_pk_1", options: FellixOptions(preloads: false))
        let first = try XCTUnwrap(FellixChat.session)
        try FellixChat.configure(key: " wc_pk_1 ")
        XCTAssertTrue(FellixChat.session === first)
        try FellixChat.configure(key: "wc_pk_2", options: FellixOptions(preloads: false))
        XCTAssertFalse(FellixChat.session === first)
    }

    func testTheUnreadCountIsToldOncePerChange() throws {
        try FellixChat.configure(key: "wc_pk_1", options: FellixOptions(preloads: false))
        var told: [Int] = []
        let watch = NotificationCenter.default.addObserver(forName: FellixChat.unreadCountDidChange, object: nil, queue: nil) { _ in
            MainActor.assumeIsolated { told.append(FellixChat.unreadCount) }
        }
        defer { NotificationCenter.default.removeObserver(watch) }
        FellixChat.session?.receive(.unread(2))
        FellixChat.session?.receive(.unread(2))
        try FellixChat.logout()
        XCTAssertEqual(told, [2, 0])
    }

    func testASignOutWithNoPageOpenIsOwedToTheNextOne() throws {
        let defaults = try XCTUnwrap(UserDefaults(suiteName: "fellix.tests"))
        defaults.removePersistentDomain(forName: "fellix.tests")
        let session = ChatSession(key: "wc_pk_1", options: FellixOptions(preloads: false), defaults: defaults)
        session.logout()
        XCTAssertTrue(defaults.bool(forKey: "ai.fellix.chat.reset.wc_pk_1"))
        ChatSession(key: "wc_pk_1", options: FellixOptions(preloads: false), defaults: defaults).receive(.loaded)
        XCTAssertFalse(defaults.bool(forKey: "ai.fellix.chat.reset.wc_pk_1"))
    }

    @MainActor
    func testASignOutIsOwedUntilThePageSaysTheServerKnows() throws {
        let defaults = try XCTUnwrap(UserDefaults(suiteName: "fellix.tests"))
        defaults.removePersistentDomain(forName: "fellix.tests")
        let session = ChatSession(key: "wc_pk_1", options: FellixOptions(preloads: false), defaults: defaults)
        var cleared = 0
        session.clearPushes = { cleared += 1 }
        session.receive(.loaded)
        session.logout()
        XCTAssertEqual(cleared, 1)
        XCTAssertFalse(defaults.bool(forKey: "ai.fellix.chat.reset.wc_pk_1"))
        let owed = try XCTUnwrap(defaults.string(forKey: "ai.fellix.chat.signout.wc_pk_1"))
        session.receive(try XCTUnwrap(ChatEvent(json: #"{"type":"signed_out","id":"an older one"}"#)))
        XCTAssertNotNil(defaults.string(forKey: "ai.fellix.chat.signout.wc_pk_1"))

        var told: [ChatCommand] = []
        let next = ChatSession(key: "wc_pk_1", options: FellixOptions(preloads: false), defaults: defaults)
        next.onCommand = { told.append($0) }
        next.receive(.loaded)
        XCTAssertEqual(told.first?.body["sign_out"] as? String, owed)
        next.receive(.signedOut(owed))
        XCTAssertNil(defaults.string(forKey: "ai.fellix.chat.signout.wc_pk_1"))
    }

    private func token(_ claims: [String: Any]) throws -> String {
        let text = try JSONSerialization.data(withJSONObject: claims).base64EncodedString()
        return "h.\(text.replacingOccurrences(of: "+", with: "-").replacingOccurrences(of: "/", with: "_").replacingOccurrences(of: "=", with: "")).s"
    }

    func testATokenSaysWho() throws {
        XCTAssertEqual(ChatToken(try token(["sub": "Ayşe ğ?>", "exp": 2000])).subject, "Ayşe ğ?>")
        XCTAssertEqual(ChatToken(try token(["sub": 42])).subject, "42")
        for bad in ["", "a", "a.b.c", "a.%%.c"] { XCTAssertNil(ChatToken(bad).subject) }
    }

    @MainActor
    private func signedIn(_ jwt: String, _ provider: (@MainActor () async -> String?)?) -> (ChatSession, () -> [ChatCommand]) {
        let session = ChatSession(key: "wc_pk_1", options: FellixOptions(preloads: false))
        var sent: [ChatCommand] = []
        session.onCommand = { sent.append($0) }
        session.jwtProvider = provider
        session.login(jwt: jwt)
        session.receive(.loaded)
        sent = []
        return (session, { sent })
    }

    @MainActor
    private func until(_ holds: () -> Bool) async throws {
        for _ in 0 ..< 200 where !holds() { try await Task.sleep(nanoseconds: 10_000_000) }
    }

    @MainActor
    func testARefusedTokenIsAnsweredWithANewOne() async throws {
        let old = try token(["sub": "ada", "exp": 1]), new = try token(["sub": "ada", "exp": 2])
        let (session, sent) = signedIn(old) { new }
        session.receive(.tokenNeeded)
        try await until { !sent().isEmpty }
        XCTAssertEqual(sent().map(ChatPage.script), [ChatPage.script(.identify(new))])
        XCTAssertEqual(session.jwt, new)
    }

    @MainActor
    func testThePageHearsThePushTokenAtItsStartAndWhenItChanges() {
        let session = ChatSession(key: "wc_pk_1", options: FellixOptions(preloads: false))
        var sent: [ChatCommand] = []
        session.onCommand = { sent.append($0) }
        let first = ChatPushToken.firebase("one"), second = ChatPushToken.firebase("two")
        session.setPushToken(first)
        XCTAssertTrue(sent.isEmpty)
        session.receive(.loaded)
        XCTAssertEqual(sent.first?.body["push"] as? [String: String], ["provider": "fcm", "token": "one"])
        sent = []
        session.setPushToken(first)
        session.setPushToken(second)
        XCTAssertEqual(sent.map(ChatPage.script), [ChatPage.script(.push(second))])
    }

    @MainActor
    func testAConversationOpenedBeforeTheSignInIsOpenedAgainAfterIt() throws {
        let session = ChatSession(key: "wc_pk_1", options: FellixOptions(preloads: false))
        session.receive(.loaded)
        session.go(to: .conversation(id: 42))
        var sent: [ChatCommand] = []
        session.onCommand = { sent.append($0) }
        session.login(jwt: try token(["sub": "ada"]))
        XCTAssertEqual(sent.map { $0.body["type"] as? String }, ["identify", "go"])
        XCTAssertEqual(sent.last?.body["target"] as? [String: Int], ["conversation_id": 42])
        sent = []
        session.login(jwt: try token(["sub": "ada", "exp": 2]))
        XCTAssertEqual(sent.map { $0.body["type"] as? String }, ["identify"])
    }

    @MainActor
    func testThePageIsAnsweredAlsoWhenThereIsNoOtherToken() async throws {
        let old = try token(["sub": "ada"])
        let (session, sent) = signedIn(old, nil)
        session.receive(.tokenNeeded)
        XCTAssertEqual(sent().map(ChatPage.script), [ChatPage.script(.identify(old))])

        let (other, said) = signedIn(old) { nil }
        other.receive(.tokenNeeded)
        try await until { !said().isEmpty }
        XCTAssertEqual(said().map(ChatPage.script), [ChatPage.script(.identify(old))])
    }

    @MainActor
    func testAChallengeIsAnsweredWithTheProofOrWithNone() async throws {
        XCTAssertEqual(ChatEvent(json: #"{"type":"proof_needed","challenge":"one","play_project_number":"1"}"#), .proofNeeded(challenge: "one"))
        XCTAssertNil(ChatEvent(json: #"{"type":"proof_needed"}"#))
        for proof in ["signed", nil] {
            let (session, sent) = signedIn(try token(["sub": "ada"]), nil)
            session.prove = { $0 == "one" ? proof : "of another challenge" }
            session.receive(.proofNeeded(challenge: "one"))
            try await until { !sent().isEmpty }
            XCTAssertEqual(sent().map(ChatPage.script), [ChatPage.script(.proof(proof, for: "one"))])
        }
        let none = await ChatProof.make(for: "one")
        XCTAssertNil(none, "Apple gives the simulator no proof")
    }

    @MainActor
    func testASignOutWinsOverATokenStillOnItsWay() async throws {
        var answer: CheckedContinuation<String?, Never>?
        let (session, sent) = signedIn(try token(["sub": "ada"])) { await withCheckedContinuation { answer = $0 } }
        session.receive(.tokenNeeded)
        try await until { answer != nil }
        session.logout()
        answer?.resume(returning: try token(["sub": "ada", "exp": 2]))
        try await Task.sleep(nanoseconds: 50_000_000)
        XCTAssertNil(session.jwt)
        XCTAssertEqual(sent().map { $0.body["type"] as? String }, ["logout"])
    }
}
