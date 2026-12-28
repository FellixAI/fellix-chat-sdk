import UIKit

/// A window that takes only the touches on its button, so the app below stays in the person's hands.
final class ChatLauncherWindow: UIWindow {
    override func hitTest(_ point: CGPoint, with event: UIEvent?) -> UIView? {
        let hit = super.hitTest(point, with: event)
        return hit is UIControl ? hit : nil
    }
}

/// The round chat button above the app's screens, with the unread count on it.
@MainActor
final class ChatLauncher {
    private static let size: CGFloat = 56

    private let button = UIButton(type: .custom)
    private let count = UILabel()
    private let root = UIViewController()
    private var window: ChatLauncherWindow?
    private var bottom: NSLayoutConstraint?
    private var sceneWatch: NSObjectProtocol?

    var label: String { didSet { describe() } }
    var style: UIUserInterfaceStyle { didSet { window?.overrideUserInterfaceStyle = style } }
    var bottomPadding: CGFloat { didSet { bottom?.constant = -16 - bottomPadding } }
    var isCovered = false { didSet { window?.isHidden = isCovered } }
    var badge = 0 { didSet { describe() } }

    init(label: String, style: UIUserInterfaceStyle, bottomPadding: CGFloat, onTap: @escaping () -> Void) {
        self.label = label
        self.style = style
        self.bottomPadding = bottomPadding
        build(onTap)
        attach()
        sceneWatch = NotificationCenter.default.addObserver(forName: UIScene.didActivateNotification, object: nil, queue: .main) {
            [weak self] _ in MainActor.assumeIsolated { self?.attach() }
        }
    }

    func remove() {
        if let sceneWatch { NotificationCenter.default.removeObserver(sceneWatch) }
        window?.isHidden = true
        window = nil
    }

    private func attach() {
        guard window == nil, let scene = UIApplication.shared.connectedScenes.compactMap({ $0 as? UIWindowScene })
            .first(where: { $0.activationState == .foregroundActive }) else { return }
        let window = ChatLauncherWindow(windowScene: scene)
        window.windowLevel = .normal + 1
        window.backgroundColor = .clear
        window.overrideUserInterfaceStyle = style
        window.rootViewController = root
        window.isHidden = isCovered
        self.window = window
    }

    private func build(_ onTap: @escaping () -> Void) {
        button.backgroundColor = .label
        button.tintColor = .systemBackground
        button.setImage(UIImage(systemName: "bubble.left.fill", withConfiguration: UIImage.SymbolConfiguration(pointSize: 24)), for: .normal)
        button.layer.cornerRadius = Self.size / 2
        button.layer.shadowColor = UIColor.black.cgColor
        button.layer.shadowOpacity = 0.2
        button.layer.shadowRadius = 8
        button.layer.shadowOffset = CGSize(width: 0, height: 4)
        button.accessibilityIdentifier = "fellix.launcher"
        button.addAction(UIAction { _ in onTap() }, for: .touchUpInside)

        count.font = .systemFont(ofSize: 12, weight: .semibold)
        count.textColor = .white
        count.textAlignment = .center
        count.backgroundColor = .systemRed
        count.layer.cornerRadius = 10
        count.clipsToBounds = true
        count.isUserInteractionEnabled = false

        root.view.backgroundColor = .clear
        for child in [button, count] {
            child.translatesAutoresizingMaskIntoConstraints = false
            root.view.addSubview(child)
        }
        let safe = root.view.safeAreaLayoutGuide
        let bottom = button.bottomAnchor.constraint(equalTo: safe.bottomAnchor, constant: -16 - bottomPadding)
        self.bottom = bottom
        NSLayoutConstraint.activate([
            bottom,
            button.trailingAnchor.constraint(equalTo: safe.trailingAnchor, constant: -16),
            button.widthAnchor.constraint(equalToConstant: Self.size),
            button.heightAnchor.constraint(equalToConstant: Self.size),
            count.topAnchor.constraint(equalTo: button.topAnchor, constant: -4),
            count.trailingAnchor.constraint(equalTo: button.trailingAnchor, constant: 4),
            count.heightAnchor.constraint(equalToConstant: 20),
            count.widthAnchor.constraint(greaterThanOrEqualToConstant: 20),
        ])
        describe()
    }

    private func describe() {
        count.isHidden = badge == 0
        count.text = badge > 99 ? " 99+ " : " \(badge) "
        button.accessibilityLabel = label
        button.accessibilityValue = badge == 0 ? nil : "\(badge)"
    }
}
