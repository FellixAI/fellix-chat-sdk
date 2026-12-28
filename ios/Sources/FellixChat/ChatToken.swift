import Foundation

/// What a person's token says, read without checking it: the server checks.
struct ChatToken {
    let subject: String?
    private let expiry: TimeInterval?

    init(_ jwt: String) {
        let parts = jwt.split(separator: ".", omittingEmptySubsequences: false)
        var text = parts.count > 1 ? parts[1].replacingOccurrences(of: "-", with: "+").replacingOccurrences(of: "_", with: "/") : ""
        text += String(repeating: "=", count: (4 - text.count % 4) % 4)
        let claims = Data(base64Encoded: text).flatMap { try? JSONSerialization.jsonObject(with: $0) as? [String: Any] }
        subject = (claims?["sub"] as? String) ?? (claims?["sub"] as? NSNumber)?.stringValue
        expiry = (claims?["exp"] as? NSNumber)?.doubleValue
    }

    /// Also in the last minute: the chat has to be opened with it yet.
    func isExpired(at now: Date = Date()) -> Bool { expiry.map { $0 < now.timeIntervalSince1970 + 60 } ?? false }
}
