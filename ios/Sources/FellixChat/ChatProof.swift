import CryptoKit
import DeviceCheck
import Foundation

/// Apple's word that this is the business's own app, for a chat that opens in verified apps only.
enum ChatProof {
    /// Nil where Apple gives none: the simulator, an app extension, a phone without a network.
    static func make(for challenge: String) async -> String? {
        let service = DCAppAttestService.shared
        guard service.isSupported else { return nil }
        // A new key for each challenge, so neither the phone nor the server keeps one.
        guard let key = try? await service.generateKey(),
              let statement = try? await service.attestKey(key, clientDataHash: Data(SHA256.hash(data: Data(challenge.utf8))))
        else { return nil }
        return statement.base64EncodedString()
    }
}
