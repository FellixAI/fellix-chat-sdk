import UIKit
import WebKit

/// The full screen the chat stands on: the web view, a spinner until it is ready, and a way out at every moment.
final class ChatViewController: UIViewController {
    private let session: ChatSession
    private var words: ChatStrings
    private let spinner = UIActivityIndicatorView(style: .medium)
    private let message = UILabel()
    private let retry = UIButton(type: .system)
    private let close = UIButton(type: .system)
    private lazy var failure = UIStackView(arrangedSubviews: [message, retry])

    init(session: ChatSession, words: ChatStrings) {
        self.session = session
        self.words = words
        super.init(nibName: nil, bundle: nil)
        modalPresentationStyle = .fullScreen
    }

    @available(*, unavailable)
    required init?(coder: NSCoder) { fatalError("init(coder:) is not used") }

    override func viewDidLoad() {
        super.viewDidLoad()
        view.backgroundColor = .systemBackground
        view.accessibilityIdentifier = "fellix.chat"

        message.font = .preferredFont(forTextStyle: .body)
        message.adjustsFontForContentSizeCategory = true
        message.textColor = .secondaryLabel
        message.textAlignment = .center
        message.numberOfLines = 0
        retry.titleLabel?.font = .preferredFont(forTextStyle: .headline)
        retry.titleLabel?.adjustsFontForContentSizeCategory = true
        retry.accessibilityIdentifier = "fellix.chat.retry"
        retry.addAction(UIAction { [weak self] _ in self?.session.load() }, for: .touchUpInside)
        failure.axis = .vertical
        failure.spacing = 16

        close.setImage(UIImage(systemName: "xmark", withConfiguration: UIImage.SymbolConfiguration(pointSize: 17, weight: .semibold)),
                       for: .normal)
        close.tintColor = .label
        close.accessibilityIdentifier = "fellix.chat.close"
        close.addAction(UIAction { [weak self] _ in self?.dismiss(animated: true) }, for: .touchUpInside)

        if let web = session.webView {
            web.removeFromSuperview()
            pin(web, to: view)
        }
        for child in [spinner, failure, close] {
            child.translatesAutoresizingMaskIntoConstraints = false
            view.addSubview(child)
        }
        let safe = view.safeAreaLayoutGuide
        NSLayoutConstraint.activate([
            spinner.centerXAnchor.constraint(equalTo: view.centerXAnchor),
            spinner.centerYAnchor.constraint(equalTo: view.centerYAnchor),
            failure.centerYAnchor.constraint(equalTo: view.centerYAnchor),
            failure.leadingAnchor.constraint(equalTo: safe.leadingAnchor, constant: 32),
            failure.trailingAnchor.constraint(equalTo: safe.trailingAnchor, constant: -32),
            retry.heightAnchor.constraint(greaterThanOrEqualToConstant: 44),
            close.topAnchor.constraint(equalTo: safe.topAnchor, constant: 4),
            close.trailingAnchor.constraint(equalTo: safe.trailingAnchor, constant: -8),
            close.widthAnchor.constraint(equalToConstant: 44),
            close.heightAnchor.constraint(equalToConstant: 44),
        ])
        speak(words)
        show(session.loading)
    }

    override func viewDidDisappear(_ animated: Bool) {
        super.viewDidDisappear(animated)
        if isBeingDismissed || presentingViewController == nil { session.screenClosed() }
    }

    func speak(_ words: ChatStrings) {
        self.words = words
        message.text = words.loadFailed
        retry.setTitle(words.retry, for: .normal)
        close.accessibilityLabel = words.close
    }

    /// The page has its own close button once it is drawn; until then this screen offers one.
    func show(_ loading: ChatSession.Loading) {
        guard isViewLoaded else { return }
        let ready = loading == .ready
        session.webView?.alpha = ready ? 1 : 0
        session.webView?.accessibilityElementsHidden = !ready
        close.isHidden = ready
        failure.isHidden = loading != .failed
        if loading == .loading { spinner.startAnimating() } else { spinner.stopAnimating() }
        if loading == .failed { UIAccessibility.post(notification: .screenChanged, argument: message) }
    }

    func share(name: String, text: String) {
        let folder = FileManager.default.temporaryDirectory.appendingPathComponent("fellix-chat", isDirectory: true)
        let file = folder.appendingPathComponent(name)
        do {
            try FileManager.default.createDirectory(at: folder, withIntermediateDirectories: true)
            try Data(text.utf8).write(to: file, options: .atomic)
        } catch { return }
        let sheet = UIActivityViewController(activityItems: [file], applicationActivities: nil)
        sheet.popoverPresentationController?.sourceView = view
        sheet.popoverPresentationController?.sourceRect = CGRect(x: view.bounds.midX, y: view.bounds.maxY - 40, width: 1, height: 1)
        present(sheet, animated: true)
    }

    private func pin(_ child: UIView, to parent: UIView) {
        child.translatesAutoresizingMaskIntoConstraints = false
        parent.insertSubview(child, at: 0)
        NSLayoutConstraint.activate([
            child.topAnchor.constraint(equalTo: parent.topAnchor),
            child.bottomAnchor.constraint(equalTo: parent.bottomAnchor),
            child.leadingAnchor.constraint(equalTo: parent.leadingAnchor),
            child.trailingAnchor.constraint(equalTo: parent.trailingAnchor),
        ])
    }
}
