import CryptoKit
import Foundation

/// The encryption of everything this phone copies to the server for ChatGPT.
/// shared/chatgpt-link/README.md describes it, and examples.json is the example every side must match.
nonisolated enum ChatGPTLinkCrypto {
    static func newKey() -> Data { SymmetricKey(size: .bits256).withUnsafeBytes { Data($0) } }

    /// `kind` is `day:2026-12-30`, `state` or `op:17`.
    static func seal(_ plain: Data, key: Data, link: String, kind: String, nonce: AES.GCM.Nonce = AES.GCM.Nonce()) throws -> String {
        let box = try AES.GCM.seal(plain, using: SymmetricKey(data: key), nonce: nonce, authenticating: context(link, kind))
        return (Data(box.nonce) + box.ciphertext + box.tag).base64EncodedString()
    }

    static func open(_ blob: String, key: Data, link: String, kind: String) throws -> Data {
        guard let sealed = Data(base64Encoded: blob) else { throw CryptoKitError.incorrectParameterSize }
        return try AES.GCM.open(AES.GCM.SealedBox(combined: sealed), using: SymmetricKey(data: key), authenticating: context(link, kind))
    }

    private static func context(_ link: String, _ kind: String) -> Data { Data("fudai-link|v1|\(link)|\(kind)".utf8) }
}
