import Foundation

/// What a person's token says, read without checking it: the server checks.
struct ChatToken {
    let subject: String?

    init(_ jwt: String) {
        let parts = jwt.split(separator: ".", omittingEmptySubsequences: false)
        var text = parts.count > 1 ? parts[1].replacingOccurrences(of: "-", with: "+").replacingOccurrences(of: "_", with: "/") : ""
        text += String(repeating: "=", count: (4 - text.count % 4) % 4)
        let claims = Data(base64Encoded: text).flatMap { try? JSONSerialization.jsonObject(with: $0) as? [String: Any] }
        subject = (claims?["sub"] as? String) ?? (claims?["sub"] as? NSNumber)?.stringValue
    }
}
