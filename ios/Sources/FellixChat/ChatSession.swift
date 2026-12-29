import UIKit
import WebKit

/// One channel's chat: its web view, what the app has told it, and what it has told the app.
@MainActor
final class ChatSession: NSObject {
    enum Loading: Equatable { case idle, loading, ready, failed }

    /// Longer than a slow phone needs on a slow network; past it the person is offered a retry.
    static let loadDeadline: TimeInterval = 20

    let key: String
    private let options: FellixOptions
    private let defaults: UserDefaults
    var jwtProvider: (@MainActor () async -> String?)?
    private(set) var jwt: String?
    /// Moves on with each sign-in and sign-out, so a token asked for one person is never given to the next.
    private var signIns = 0
    private var attributes: [String: FellixAttribute] = [:]
    private var moments: [(id: String, name: String)] = []
    private var language: String?
    private(set) var appearance: FellixAppearance
    private var pendingDestination: FellixDestination?
    /// A conversation opened before anybody signed in. A push starts the app, and the app's token comes later.
    private var openedEarly: FellixDestination?
    /// A push opened the app, whose screen is not there yet.
    private var waitingPush: FellixDestination?
    private var pushToken: ChatPushToken?
    private var deadline: Task<Void, Never>?
    private var pageBooted = false
    private var launcher: ChatLauncher?
    private var launcherPadding: CGFloat = 0
    private weak var screen: ChatViewController?

    private(set) var webView: WKWebView?
    private(set) var loading = Loading.idle { didSet { if loading != oldValue { screen?.show(loading) } } }
    private(set) var unread = 0 {
        didSet {
            guard unread != oldValue else { return }
            launcher?.badge = unread
            NotificationCenter.default.post(name: FellixChat.unreadCountDidChange, object: nil)
        }
    }

    var isPresented: Bool { screen != nil }

    init(key: String, options: FellixOptions, defaults: UserDefaults = .standard) {
        self.key = key
        self.options = options
        self.defaults = defaults
        language = options.language
        appearance = options.appearance
        super.init()
        let center = NotificationCenter.default
        center.addObserver(self, selector: #selector(cameToFront), name: UIApplication.didBecomeActiveNotification, object: nil)
        center.addObserver(self, selector: #selector(leftFront), name: UIApplication.didEnterBackgroundNotification, object: nil)
    }

    // MARK: What the app says

    func login(jwt: String) {
        guard self.jwt != jwt else { return }
        signIns += 1
        take(jwt)
        send(.identify(jwt))
        // The page starts over for the person who signed in, and would show their newest conversation.
        if let openedEarly { land(on: openedEarly) }
        openedEarly = nil
    }

    private func take(_ next: String) {
        // What the app said about one person, and what it had the chat hold for them, is not the next one's.
        if let jwt, ChatToken(jwt).subject != ChatToken(next).subject {
            attributes = [:]
            moments = []
            pendingDestination = nil
        }
        jwt = next
    }

    /// The server refused the token, as it does once it ran out. The page waits for an answer, also when there is no other
    /// token. One that comes late still signs the person in.
    private func renewToken() {
        guard let jwt else { return }
        guard let jwtProvider else { return send(.identify(jwt)) }
        let asked = signIns
        Task {
            let next = await jwtProvider()
            guard asked == signIns else { return }
            if let next { take(next) }
            send(.identify(next ?? jwt))
        }
    }

    func logout() {
        jwt = nil
        signIns += 1
        attributes = [:]
        moments = []
        pendingDestination = nil
        openedEarly = nil
        waitingPush = nil
        unread = 0
        clearPushes()
        let signOut = UUID().uuidString
        owedSignOut = signOut
        // Kept until a page has heard it: the app may stop before the chat ever loads again, and the last person's
        // conversation must not be there for the next one.
        if pageBooted { return send(.logout(signOut)) }
        owesReset = true
        endPushes()
    }

    // MARK: Pushes

    func setPushToken(_ token: ChatPushToken) {
        guard token != pushToken else { return }
        pushToken = token
        send(.push(token))
        endPushes()
    }

    /// Only the page tells Fellix that the person left, and until then their pushes come to this phone.
    private func endPushes() {
        if owesReset || owedSignOut != nil, pushToken != nil, !pageBooted { loadWhenActive() }
    }

    func open(push userInfo: [AnyHashable: Any]) {
        waitingPush = ChatPush.destination(userInfo)
        if UIApplication.shared.applicationState == .active { openWaitingPush() }
    }

    private func openWaitingPush() {
        guard let destination = waitingPush else { return }
        waitingPush = nil
        try? present(destination, from: nil)
    }

    /// For the tests, which have no Notification Centre.
    var clearPushes: () -> Void = ChatPush.clearDelivered

    private func shown() {
        send(.visibility(true))
        clearPushes()
    }

    func merge(_ given: [String: FellixAttribute]) {
        attributes.merge(given) { $1 }
        send(.attributes(given))
    }

    func track(_ name: String) {
        let name = name.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !name.isEmpty else { return }
        let moment = (id: UUID().uuidString, name: name)
        moments = Array((moments + [moment]).suffix(50))
        send(.track(id: moment.id, name: name))
    }

    func setLanguage(_ language: String?) {
        self.language = language
        sendContext()
        launcher?.label = words.launcher
        screen?.speak(words)
    }

    func setAppearance(_ appearance: FellixAppearance) {
        self.appearance = appearance
        sendContext()
        screen?.overrideUserInterfaceStyle = style
        launcher?.style = style
    }

    // MARK: The screen

    func present(_ destination: FellixDestination, from given: UIViewController?) throws {
        if let screen {
            go(to: destination)
            // Asked for again while it closes: it comes back when it has gone.
            if screen.isBeingDismissed { returnsTo = given }
            reopens = screen.isBeingDismissed
            return
        }
        guard let presenter = given ?? Self.topScreen() else { throw FellixChatError.noPresenter }
        go(to: destination)
        load()
        let screen = ChatViewController(session: self, words: words)
        screen.overrideUserInterfaceStyle = style
        self.screen = screen
        shown()
        launcher?.isCovered = true
        presenter.present(screen, animated: true)
    }

    private var reopens = false
    private weak var returnsTo: UIViewController?

    /// From the presenter: asked of the screen itself, a share sheet above it would close and the chat stay.
    func dismiss(animated: Bool) {
        reopens = false
        screen?.presentingViewController?.dismiss(animated: animated)
    }

    func screenClosed() {
        screen = nil
        if !reopens { openedEarly = nil }
        send(.visibility(false))
        launcher?.isCovered = false
        guard reopens else { return }
        reopens = false
        DispatchQueue.main.async { [weak self] in
            guard let self else { return }
            try? self.present(self.openedEarly ?? .chat, from: self.returnsTo)
        }
    }

    func go(to destination: FellixDestination) {
        if jwt == nil, case .conversation = destination { openedEarly = destination } else { openedEarly = nil }
        land(on: destination)
    }

    private func land(on destination: FellixDestination) {
        // `chat` on an open or a loaded chat keeps the place the person left it in, as a website's bubble does.
        if destination == .chat { return }
        if pageBooted { send(.go(destination)) } else { pendingDestination = destination }
    }

    func setLauncherVisible(_ visible: Bool) {
        guard visible != (launcher != nil) else { return }
        guard visible else {
            launcher?.remove()
            launcher = nil
            return
        }
        let launcher = ChatLauncher(label: words.launcher, style: style, bottomPadding: launcherPadding) { [weak self] in
            try? self?.present(.chat, from: nil)
        }
        launcher.badge = unread
        launcher.isCovered = isPresented
        self.launcher = launcher
    }

    func setLauncherBottomPadding(_ padding: CGFloat) {
        launcherPadding = max(0, padding)
        launcher?.bottomPadding = launcherPadding
    }

    // MARK: The page

    /// A web view made before the app is on screen can be stopped by the system, so the first load waits for that.
    func loadWhenActive() {
        if UIApplication.shared.applicationState == .active { load() } else { preloadsOnFront = true }
    }

    private var preloadsOnFront = false

    func load() {
        guard loading == .idle || loading == .failed else { return }
        let view = webView ?? makeWebView()
        webView = view
        pageBooted = false
        loading = .loading
        view.load(URLRequest(url: ChatPage.url(host: options.host, key: key, app: Bundle.main.bundleIdentifier)))
        deadline?.cancel()
        deadline = Task { [weak self] in
            try? await Task.sleep(nanoseconds: UInt64(Self.loadDeadline * 1_000_000_000))
            guard !Task.isCancelled else { return }
            self?.fail()
        }
    }

    func fail() {
        guard loading == .loading else { return }
        deadline?.cancel()
        webView?.stopLoading()
        pageBooted = false
        loading = .failed
    }

    /// Stops this session for good: another key takes its place.
    func end() {
        dismiss(animated: false)
        deadline?.cancel()
        jwtProvider = nil
        jwt = nil
        signIns += 1
        launcher?.remove()
        launcher = nil
        webView?.configuration.userContentController.removeScriptMessageHandler(forName: ChatPage.handlerName)
        webView?.stopLoading()
        webView = nil
        NotificationCenter.default.removeObserver(self)
        unread = 0
    }

    private func makeWebView() -> WKWebView {
        let configuration = WKWebViewConfiguration()
        configuration.allowsInlineMediaPlayback = true
        configuration.userContentController.add(WeakMessageHandler(self), name: ChatPage.handlerName)
        let view = WKWebView(frame: UIScreen.main.bounds, configuration: configuration)
        view.navigationDelegate = self
        view.uiDelegate = self
        view.isOpaque = false
        view.backgroundColor = .clear
        view.scrollView.contentInsetAdjustmentBehavior = .never
        view.scrollView.isScrollEnabled = false
        view.scrollView.bounces = false
        #if DEBUG
        if #available(iOS 16.4, *) { view.isInspectable = true }
        #endif
        return view
    }

    func receive(_ event: ChatEvent) {
        switch event {
        case .loaded: boot()
        case .tokenNeeded: renewToken()
        case .ready:
            guard loading == .loading else { return }
            deadline?.cancel()
            loading = .ready
        case let .unread(count): unread = count
        // One press can say it twice.
        case .close: if screen?.isBeingDismissed == false { dismiss(animated: true) }
        case let .signedOut(id): if id == owedSignOut { owedSignOut = nil }
        case let .tracked(id): moments.removeAll { $0.id == id }
        case let .file(name, text): screen?.share(name: name, text: text)
        case let .proofNeeded(challenge): Task { send(.proof(await prove(challenge), for: challenge)) }
        }
    }

    /// For the tests: Apple gives the simulator no proof.
    var prove: (String) async -> String? = ChatProof.make

    private func boot() {
        guard loading != .failed else { return }
        let destination = pendingDestination
        pendingDestination = nil
        run(.boot(jwt: jwt, attributes: attributes, language: tag, scheme: scheme, open: isPresented,
                  destination: destination, push: pushToken, reset: owesReset, signOut: owedSignOut))
        pageBooted = true
        owesReset = false
        for moment in moments { run(.track(id: moment.id, name: moment.name)) }
    }

    private func send(_ command: ChatCommand) {
        guard pageBooted else { return }
        run(command)
    }

    private func run(_ command: ChatCommand) {
        onCommand?(command)
        webView?.evaluateJavaScript(ChatPage.script(command), completionHandler: nil)
    }

    /// For the tests: what the page is told.
    var onCommand: ((ChatCommand) -> Void)?

    private func sendContext() { send(.context(language: tag, scheme: scheme)) }

    /// The next page must forget the thread it kept.
    private var owesReset: Bool {
        get { defaults.bool(forKey: "ai.fellix.chat.reset.\(key)") }
        set { newValue ? defaults.set(true, forKey: "ai.fellix.chat.reset.\(key)") : defaults.removeObject(forKey: "ai.fellix.chat.reset.\(key)") }
    }

    /// The name of the last sign-out, while the server may not know of it. The page gives it back when the server does.
    private var owedSignOut: String? {
        get { defaults.string(forKey: "ai.fellix.chat.signout.\(key)") }
        set { defaults.set(newValue, forKey: "ai.fellix.chat.signout.\(key)") }
    }

    // MARK: Language and look

    /// The app's own language, which is not always the phone's: `preferredLocalizations` is what its texts show in.
    var tag: String { language ?? Bundle.main.preferredLocalizations.first ?? Locale.preferredLanguages.first ?? "en" }
    var words: ChatStrings { .speaking(tag) }

    var style: UIUserInterfaceStyle {
        switch appearance {
        case .system: .unspecified
        case .light: .light
        case .dark: .dark
        }
    }

    private var scheme: String? {
        switch appearance {
        case .system: nil
        case .light: "light"
        case .dark: "dark"
        }
    }

    // MARK: The app comes and goes

    @objc private func cameToFront() {
        if preloadsOnFront {
            preloadsOnFront = false
            load()
        }
        endPushes()
        if isPresented { shown() }
        openWaitingPush()
    }

    @objc private func leftFront() {
        if isPresented { send(.visibility(false)) }
    }

    static func topScreen() -> UIViewController? {
        let scenes = UIApplication.shared.connectedScenes.compactMap { $0 as? UIWindowScene }
        let scene = scenes.first { $0.activationState == .foregroundActive } ?? scenes.first
        let window = scene?.windows.first { $0.isKeyWindow && !($0 is ChatLauncherWindow) }
            ?? scene?.windows.first { !($0 is ChatLauncherWindow) && !$0.isHidden }
        var top = window?.rootViewController
        while let next = top?.presentedViewController, !next.isBeingDismissed { top = next }
        return top
    }
}

extension ChatSession: WKNavigationDelegate, WKUIDelegate {
    func webView(_ webView: WKWebView, decidePolicyFor action: WKNavigationAction,
                 decisionHandler: @escaping (WKNavigationActionPolicy) -> Void) {
        guard let url = action.request.url else { return decisionHandler(.cancel) }
        if ChatPage.isSameOrigin(url, options.host), action.targetFrame != nil { return decisionHandler(.allow) }
        // A frame inside the page, such as a video in a help article. Only the page itself can speak to the app.
        if action.targetFrame?.isMainFrame == false, ["https", "http", "about"].contains(url.scheme?.lowercased() ?? "") {
            return decisionHandler(.allow)
        }
        decisionHandler(.cancel)
        openOutside(url)
    }

    func webView(_ webView: WKWebView, createWebViewWith configuration: WKWebViewConfiguration, for action: WKNavigationAction,
                 windowFeatures: WKWindowFeatures) -> WKWebView? {
        if let url = action.request.url { openOutside(url) }
        return nil
    }

    func webView(_ webView: WKWebView, decidePolicyFor response: WKNavigationResponse,
                 decisionHandler: @escaping (WKNavigationResponsePolicy) -> Void) {
        if response.isForMainFrame, let status = (response.response as? HTTPURLResponse)?.statusCode, status >= 400 {
            decisionHandler(.cancel)
            return fail()
        }
        decisionHandler(.allow)
    }

    func webView(_ webView: WKWebView, didFail navigation: WKNavigation!, withError error: Error) { failed(error) }
    func webView(_ webView: WKWebView, didFailProvisionalNavigation navigation: WKNavigation!, withError error: Error) { failed(error) }

    /// iOS ends a web view's process to free memory. The page is loaded again, now or when the chat is next opened.
    func webViewWebContentProcessDidTerminate(_ webView: WKWebView) {
        pageBooted = false
        loading = .idle
        if isPresented { load() } else { preloadsOnFront = options.preloads }
    }

    private func failed(_ error: Error) {
        if (error as NSError).code == NSURLErrorCancelled { return }
        fail()
    }

    private func openOutside(_ url: URL) {
        guard ChatPage.opensOutside(url), FellixChat.onLink?(url) != true else { return }
        UIApplication.shared.open(url)
    }
}

extension ChatSession: WKScriptMessageHandler {
    func userContentController(_ controller: WKUserContentController, didReceive message: WKScriptMessage) {
        let origin = message.frameInfo.securityOrigin
        guard message.frameInfo.isMainFrame, ChatPage.isFrom(origin.protocol, origin.host, origin.port, options.host),
              let text = message.body as? String, let event = ChatEvent(json: text)
        else { return }
        receive(event)
    }
}

/// `WKUserContentController` keeps its handler alive, and the session keeps the web view: this breaks the ring.
private final class WeakMessageHandler: NSObject, WKScriptMessageHandler {
    private weak var target: ChatSession?
    init(_ target: ChatSession) { self.target = target }
    func userContentController(_ controller: WKUserContentController, didReceive message: WKScriptMessage) {
        target?.userContentController(controller, didReceive: message)
    }
}
