import XCTest

/// The SDK against a real panel: FELLIX_KEY and FELLIX_HOST name the channel and the server
/// (`TEST_RUNNER_FELLIX_KEY=… TEST_RUNNER_FELLIX_HOST=http://localhost:3103 xcodebuild test …`).
final class ChatFlowUITests: XCTestCase {
    private var app: XCUIApplication!

    override func setUpWithError() throws {
        continueAfterFailure = false
        app = XCUIApplication()
    }

    private func launch(host: String? = nil, language: String = "en") throws {
        let environment = ProcessInfo.processInfo.environment
        guard let key = environment["FELLIX_KEY"] else { throw XCTSkip("FELLIX_KEY names no channel") }
        app.launchEnvironment = ["FELLIX_KEY": key, "FELLIX_HOST": host ?? environment["FELLIX_HOST"] ?? "", "FELLIX_LANGUAGE": language]
        app.launchEnvironment["FELLIX_JWT"] = environment["FELLIX_JWT"]
        app.launch()
    }

    private func keep(_ name: String) {
        let shot = XCTAttachment(screenshot: XCUIScreen.main.screenshot())
        shot.name = name
        shot.lifetime = .keepAlways
        add(shot)
    }

    private var box: XCUIElement { app.webViews.textViews.firstMatch }

    func testAWrittenMessageWaitsInTheBoxAndThePersonSendsIt() throws {
        try launch()
        app.buttons["Write a message"].tap()
        XCTAssertTrue(box.waitForExistence(timeout: 30))
        keep("composer")
        XCTAssertEqual(box.value as? String, "My card does not scan")

        box.tap()
        XCTAssertTrue(app.keyboards.firstMatch.waitForExistence(timeout: 5))
        keep("keyboard")
        XCTAssertLessThanOrEqual(box.frame.maxY, app.keyboards.firstMatch.frame.minY + 1, "the keyboard covers the message box")
        app.webViews.buttons["Send"].firstMatch.tap()
        XCTAssertTrue(app.webViews.staticTexts["My card does not scan"].waitForExistence(timeout: 15))
        keep("sent")

        app.webViews.buttons["Close chat"].firstMatch.tap()
        XCTAssertTrue(app.buttons["Write a message"].waitForExistence(timeout: 5))
    }

    func testTheHelpCentreOpensAndTheChatIsWarmTheSecondTime() throws {
        try launch()
        app.buttons["Help centre"].tap()
        XCTAssertTrue(app.webViews.buttons["Close chat"].firstMatch.waitForExistence(timeout: 30))
        keep("help")
        app.webViews.buttons["Close chat"].firstMatch.tap()
        XCTAssertTrue(app.buttons["Chat"].waitForExistence(timeout: 5))
        app.buttons["Chat"].tap()
        XCTAssertTrue(app.webViews.buttons["Close chat"].firstMatch.waitForExistence(timeout: 3))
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
