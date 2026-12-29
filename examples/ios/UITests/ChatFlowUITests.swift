import XCTest

/// The SDK against a real panel: FELLIX_KEY and FELLIX_HOST name the channel and the server
/// (`TEST_RUNNER_FELLIX_KEY=… TEST_RUNNER_FELLIX_HOST=http://localhost:3103 xcodebuild test …`). With
/// TEST_RUNNER_FELLIX_APP=ai.fellix.chat.rnexample the same flows drive the React Native example, already installed.
final class ChatFlowUITests: XCTestCase {
    private var app: XCUIApplication!

    override func setUpWithError() throws {
        continueAfterFailure = false
        app = ProcessInfo.processInfo.environment["FELLIX_APP"].map(XCUIApplication.init(bundleIdentifier:)) ?? XCUIApplication()
    }

    private func launch(host: String? = nil, language: String = "en", button: String? = nil) throws {
        let environment = ProcessInfo.processInfo.environment
        guard let key = environment["FELLIX_KEY"] else { throw XCTSkip("FELLIX_KEY names no channel") }
        app.launchEnvironment = ["FELLIX_KEY": key, "FELLIX_HOST": host ?? environment["FELLIX_HOST"] ?? "", "FELLIX_LANGUAGE": language]
        app.launchEnvironment["FELLIX_JWT"] = environment["FELLIX_JWT"]
        app.launchEnvironment["FELLIX_BUTTON"] = button
        app.launchEnvironment["FELLIX_PUSH_TOKEN"] = environment["FELLIX_PUSH_TOKEN"]
        app.launchEnvironment["FELLIX_CONVERSATION"] = environment["FELLIX_CONVERSATION"]
        app.launch()
    }

    private func keep(_ name: String) {
        let shot = XCTAttachment(screenshot: XCUIScreen.main.screenshot())
        shot.name = name
        shot.lifetime = .keepAlways
        add(shot)
    }

    /// A phone asks once before the app may reach a computer on its own network, as a test against a local server does.
    private func allowLocalNetwork() {
        let allow = XCUIApplication(bundleIdentifier: "com.apple.springboard").alerts.buttons["Allow"]
        if allow.waitForExistence(timeout: 2) { allow.tap() }
    }

    private var box: XCUIElement { app.webViews.textViews.firstMatch }

    func testAWrittenMessageWaitsInTheBoxAndThePersonSendsIt() throws {
        try launch()
        app.buttons["Write a message"].tap()
        XCTAssertTrue(box.waitForExistence(timeout: 30))
        keep("composer")
        XCTAssertTrue(box.wait(for: \.stringValue, toEqual: "My card does not scan", timeout: 5))

        box.tap()
        XCTAssertTrue(app.keyboards.firstMatch.waitForExistence(timeout: 5))
        keep("keyboard")
        XCTAssertLessThanOrEqual(box.frame.maxY, app.keyboards.firstMatch.frame.minY + 1, "the keyboard covers the message box")
        app.webViews.buttons["Send"].firstMatch.tap()
        // The box holds the same words as a text of its own until they are sent.
        let emptied = NSPredicate { [box] _, _ in box.stringValue != "My card does not scan" }
        wait(for: [expectation(for: emptied, evaluatedWith: nil)], timeout: 15)
        XCTAssertTrue(app.webViews.staticTexts["My card does not scan"].waitForExistence(timeout: 15))
        keep("sent")

        app.webViews.buttons["Close chat"].firstMatch.tap()
        XCTAssertTrue(app.buttons["Write a message"].waitForExistence(timeout: 5))
    }

    /// The person has two conversations. FELLIX_CONVERSATION is the older one, and FELLIX_CONVERSATION_TEXT its last reply.
    func testAPressedPushOpensItsConversationWhereverTheAppIs() throws {
        let environment = ProcessInfo.processInfo.environment
        guard let reply = environment["FELLIX_CONVERSATION_TEXT"], environment["FELLIX_JWT"] != nil else { throw XCTSkip("FELLIX_CONVERSATION names no conversation") }
        let springboard = XCUIApplication(bundleIdentifier: "com.apple.springboard")
        let said = app.webViews.staticTexts[reply]
        try launch()
        app.buttons["Allow pushes"].tap()
        let allow = springboard.alerts.buttons["Allow"]
        if allow.waitForExistence(timeout: 5) { allow.tap() }
        app.buttons["Sign in"].tap()

        for closed in [false, true] {
            app.buttons["Take a push"].tap()
            if closed { app.terminate() } else { XCUIDevice.shared.press(.home) }
            let banner = springboard.descendants(matching: .any)["NotificationShortLookView"].firstMatch
            XCTAssertTrue(banner.waitForExistence(timeout: 15), closed ? "closed" : "behind")
            banner.tap()
            XCTAssertTrue(said.waitForExistence(timeout: 40), closed ? "closed" : "behind")
            // The app signs the person in after the chat has opened, and the conversation stays.
            sleep(8)
            XCTAssertTrue(said.exists, closed ? "closed" : "behind")
            keep(closed ? "push-closed" : "push-behind")
            app.webViews.buttons["Close chat"].firstMatch.tap()
            XCTAssertTrue(app.buttons["Take a push"].waitForExistence(timeout: 5))
        }
        app.buttons["Sign out"].tap()
        sleep(5)
    }

    /// On a real phone, with an Apple key in Fellix: the pushes come from Apple. FELLIX_REAL_PUSH names two replies, split by a
    /// bar, that the server sends to the older conversation: one when the phone is registered, one when the first was read.
    func testAPushFromAppleOpensItsConversation() throws {
        let environment = ProcessInfo.processInfo.environment
        guard let replies = environment["FELLIX_REAL_PUSH"]?.components(separatedBy: "|"), replies.count == 2 else { throw XCTSkip("FELLIX_REAL_PUSH names no replies") }
        let springboard = XCUIApplication(bundleIdentifier: "com.apple.springboard")
        try launch()
        allowLocalNetwork()
        app.buttons["Allow pushes"].tap()
        let allow = springboard.alerts.buttons["Allow"]
        if allow.waitForExistence(timeout: 5) { allow.tap() }
        app.buttons["Sign in"].tap()
        sleep(8)

        for (reply, closed) in zip(replies, [false, true]) {
            if closed { app.terminate() } else { XCUIDevice.shared.press(.home) }
            let banner = springboard.descendants(matching: .any)["NotificationShortLookView"].firstMatch
            XCTAssertTrue(banner.waitForExistence(timeout: 60), reply)
            XCTAssertTrue(banner.label.contains(reply), banner.label)
            keep(closed ? "apple-banner-closed" : "apple-banner-behind")
            banner.tap()
            XCTAssertTrue(app.webViews.staticTexts[reply].waitForExistence(timeout: 40), reply)
            keep(closed ? "apple-closed" : "apple-behind")
            app.webViews.buttons["Close chat"].firstMatch.tap()
            XCTAssertTrue(app.buttons["Take a push"].waitForExistence(timeout: 5))
        }
        app.buttons["Sign out"].tap()
        sleep(5)
    }

    /// For the React Native example. Its `settings.ts` names the person and their older conversation.
    func testTheReactNativePushCallsAnswer() throws {
        let environment = ProcessInfo.processInfo.environment
        guard environment["FELLIX_APP"] != nil, let reply = environment["FELLIX_CONVERSATION_TEXT"] else { throw XCTSkip("for the React Native example") }
        try launch()
        XCTAssertTrue(app.staticTexts["Ready"].waitForExistence(timeout: 60))
        app.buttons["Sign in"].tap()
        XCTAssertTrue(app.staticTexts["Sign in: done"].waitForExistence(timeout: 5))
        app.buttons["Give a push token"].tap()
        XCTAssertTrue(app.staticTexts["Give a push token: done"].waitForExistence(timeout: 5))
        app.buttons["Press a push"].tap()
        XCTAssertTrue(app.webViews.staticTexts[reply].waitForExistence(timeout: 40))
        keep("react-native-push")
        app.webViews.buttons["Close chat"].firstMatch.tap()
        XCTAssertTrue(app.staticTexts["Press a push: done"].waitForExistence(timeout: 5))
        app.buttons["Sign out"].tap()
        sleep(5)
    }

    func testTheHelpCentreOpensAndTheChatIsWarmTheSecondTime() throws {
        try launch()
        app.buttons["Help centre"].tap()
        XCTAssertTrue(app.webViews.buttons["Schedule"].firstMatch.waitForExistence(timeout: 30))
        keep("help")
        app.webViews.buttons["Close chat"].firstMatch.tap()
        XCTAssertTrue(app.buttons["Write a message"].waitForExistence(timeout: 5))
        app.buttons["Write a message"].tap()
        XCTAssertTrue(box.waitForExistence(timeout: 5))
        XCTAssertTrue(box.wait(for: \.stringValue, toEqual: "My card does not scan", timeout: 5))
    }

    func testTheLauncherOpensTheChatAndLeavesTheAppBelowUsable() throws {
        try launch()
        app.buttons["Launcher"].tap()
        let launcher = app.buttons["fellix.launcher"]
        XCTAssertTrue(launcher.waitForExistence(timeout: 5))
        keep("launcher")
        app.buttons["Send attributes"].tap()
        XCTAssertFalse(app.staticTexts["problem"].exists)
        launcher.tap()
        XCTAssertTrue(app.webViews.buttons["Close chat"].firstMatch.waitForExistence(timeout: 30))
    }

    /// Needs FELLIX_JWT, signed for this channel.
    func testAPersonsConversationLeavesWithThem() throws {
        guard ProcessInfo.processInfo.environment["FELLIX_JWT"] != nil else { throw XCTSkip("FELLIX_JWT names nobody") }
        try launch()
        let text = "Signed in \(Int(Date().timeIntervalSince1970))"
        app.buttons["Sign in"].tap()
        app.buttons["Send attributes"].tap()
        app.buttons["Chat"].tap()
        XCTAssertTrue(box.waitForExistence(timeout: 30))
        box.tap()
        box.typeText(text)
        app.webViews.buttons["Send"].firstMatch.tap()
        XCTAssertTrue(app.webViews.staticTexts[text].waitForExistence(timeout: 15))
        keep("signed-in")
        app.webViews.buttons["Close chat"].firstMatch.tap()

        app.buttons["Sign out"].tap()
        app.buttons["Chat"].tap()
        XCTAssertTrue(box.waitForExistence(timeout: 30))
        sleep(3)
        XCTAssertFalse(app.webViews.staticTexts[text].exists)
        keep("signed-out")
        app.webViews.buttons["Close chat"].firstMatch.tap()

        app.buttons["Sign in"].tap()
        app.buttons["Chat"].tap()
        XCTAssertTrue(app.webViews.staticTexts[text].waitForExistence(timeout: 30))
        keep("signed-in-again")
    }

    /// The chat opens at the second start too. On a channel that opens in verified apps only, look at the server's log to see
    /// that the second start sent a ticket and no proof: this test cannot tell.
    func testASignedInPersonsNextStartOpensTheChat() throws {
        guard ProcessInfo.processInfo.environment["FELLIX_JWT"] != nil else { throw XCTSkip("FELLIX_JWT names nobody") }
        try launch()
        app.buttons["Sign in"].tap()
        app.buttons["Chat"].tap()
        XCTAssertTrue(box.waitForExistence(timeout: 30))
        app.terminate()

        try launch()
        sleep(5) // The app signs its person in 4 seconds after its start.
        app.buttons["Chat"].tap()
        XCTAssertTrue(box.waitForExistence(timeout: 30))
        keep("next-start")
    }

    func testTheReactNativeCallsAnswer() throws {
        guard ProcessInfo.processInfo.environment["FELLIX_APP"] != nil else { throw XCTSkip("for the React Native example") }
        try launch()
        XCTAssertTrue(app.staticTexts["Ready"].waitForExistence(timeout: 30))
        app.buttons["Wrong id"].tap()
        XCTAssertTrue(app.staticTexts["Wrong id: invalid_argument"].waitForExistence(timeout: 5))
        app.buttons["Send attributes"].tap()
        XCTAssertTrue(app.staticTexts["Send attributes: done"].waitForExistence(timeout: 5))
        app.buttons["Intercom compose"].tap()
        XCTAssertTrue(box.waitForExistence(timeout: 30))
        XCTAssertTrue(box.wait(for: \.stringValue, toEqual: "From the old name", timeout: 5))
    }

    func testAnAppWithANewerTokenIsAskedForIt() throws {
        guard ProcessInfo.processInfo.environment["FELLIX_JWT"] != nil else { throw XCTSkip("FELLIX_JWT names nobody") }
        try launch()
        app.buttons["Sign in with a refused token"].tap()
        app.buttons["Chat"].tap()
        XCTAssertTrue(box.waitForExistence(timeout: 30))
        keep("renewed")
    }

    /// Needs FELLIX_BUTTON, the key of a chat button of this channel, and FELLIX_BUTTON_MESSAGE, its message. With
    /// FELLIX_BUTTON_QUESTION it also waits for the button's question.
    func testAChatButtonSendsItsMessageAndAnUnknownKeySendsNothing() throws {
        let environment = ProcessInfo.processInfo.environment
        guard let key = environment["FELLIX_BUTTON"], let message = environment["FELLIX_BUTTON_MESSAGE"] else {
            throw XCTSkip("FELLIX_BUTTON names no chat button")
        }
        let said = app.webViews.staticTexts.matching(NSPredicate(format: "label == %@", message))
        func open(_ button: String) {
            app.buttons[button].tap()
            XCTAssertTrue(box.waitForExistence(timeout: 30))
            sleep(3)
        }
        func close() {
            app.webViews.buttons["Close chat"].firstMatch.tap()
            XCTAssertTrue(app.buttons["Chat"].wait(for: \.isHittable, toEqual: true, timeout: 5), "the chat did not close")
        }

        // A sign-out makes a new visitor: the last run's conversation would count here.
        try launch(button: "no-such-button")
        allowLocalNetwork()
        app.buttons["Sign out"].tap()
        open("Press a chat button")
        keep("unknown-key")
        XCTAssertEqual(said.count, 0, "an unknown key sent a message")
        close()
        app.terminate()

        try launch(button: key)
        open("Press a chat button")
        keep("button-sent")
        XCTAssertEqual(said.count, 1)
        guard let question = environment["FELLIX_BUTTON_QUESTION"] else { return close() }
        XCTAssertTrue(app.webViews.staticTexts[question].firstMatch.waitForExistence(timeout: 30))
        keep("button-asked")
        close()

        open("Press a chat button")
        keep("button-again")
        XCTAssertEqual(said.count, 1, "a second press sent the message again while its question waits")
        close()
    }

    func testAServerThatDoesNotAnswerOffersARetryAndAWayOut() throws {
        try launch(host: "http://localhost:9", language: "tr")
        app.buttons["Chat"].tap()
        let retry = app.buttons["fellix.chat.retry"]
        XCTAssertTrue(retry.waitForExistence(timeout: 25))
        keep("failed")
        XCTAssertEqual(retry.label, "Tekrar dene")
        app.buttons["fellix.chat.close"].tap()
        XCTAssertTrue(app.buttons["Chat"].waitForExistence(timeout: 5))
    }
}

private extension XCUIElement {
    var stringValue: String? { value as? String }
}
