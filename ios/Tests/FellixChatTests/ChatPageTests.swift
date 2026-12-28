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
        XCTAssertEqual(ChatCommand.target(.composer(text: "Hi")) as NSDictionary, ["view": "chat", "text": "Hi"])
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

    private func token(_ claims: [String: Any]) throws -> String {
        let text = try JSONSerialization.data(withJSONObject: claims).base64EncodedString()
        return "h.\(text.replacingOccurrences(of: "+", with: "-").replacingOccurrences(of: "/", with: "_").replacingOccurrences(of: "=", with: "")).s"
    }

    func testATokenSaysWhoAndUntilWhen() throws {
        let now = Date(timeIntervalSince1970: 1000)
        XCTAssertEqual(ChatToken(try token(["sub": "Ayşe ğ?>", "exp": 2000])).subject, "Ayşe ğ?>")
        XCTAssertEqual(ChatToken(try token(["sub": 42])).subject, "42")
        XCTAssertFalse(ChatToken(try token(["exp": 2000])).isExpired(at: now))
        XCTAssertTrue(ChatToken(try token(["exp": 1050])).isExpired(at: now))
        XCTAssertFalse(ChatToken(try token(["sub": "a"])).isExpired(at: now))
        for bad in ["", "a", "a.b.c", "a.%%.c"] { XCTAssertNil(ChatToken(bad).subject); XCTAssertFalse(ChatToken(bad).isExpired(at: now)) }
    }

    @MainActor
    func testATokenThatRanOutIsAskedForAgainWhenThePageLoads() async throws {
        let session = ChatSession(key: "wc_pk_1", options: FellixOptions(preloads: false))
        let old = try token(["sub": "ada", "exp": 1]), new = try token(["sub": "ada", "exp": 4_000_000_000])
        var asked = 0
        session.jwtProvider = { asked += 1; return new }
        session.login(jwt: old)
        session.receive(.loaded)
        for _ in 0 ..< 100 where session.jwt == old { try await Task.sleep(nanoseconds: 10_000_000) }
        XCTAssertEqual(session.jwt, new)
        session.receive(.loaded)
        try await Task.sleep(nanoseconds: 50_000_000)
        XCTAssertEqual(asked, 1, "a token that still holds is not asked for")
    }

    @MainActor
    func testASignOutWinsOverATokenStillOnItsWay() async throws {
        let session = ChatSession(key: "wc_pk_1", options: FellixOptions(preloads: false))
        let old = try token(["sub": "ada", "exp": 1])
        var answer: CheckedContinuation<String?, Never>?
        session.jwtProvider = { await withCheckedContinuation { answer = $0 } }
        session.login(jwt: old)
        session.receive(.loaded)
        for _ in 0 ..< 100 where answer == nil { try await Task.sleep(nanoseconds: 10_000_000) }
        session.logout()
        answer?.resume(returning: old)
        try await Task.sleep(nanoseconds: 50_000_000)
        XCTAssertNil(session.jwt)
    }
}
