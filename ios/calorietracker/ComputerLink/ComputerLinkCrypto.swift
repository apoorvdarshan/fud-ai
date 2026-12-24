import CryptoKit
import Foundation

/// The encryption between this phone and a computer. shared/computer-link/README.md describes
/// it, and shared/computer-link/examples.json is the example every platform must match.
nonisolated enum ComputerLinkCrypto {
    static let version = 1
    static let nonceLength = 32

    struct Keys {
        let fromComputer: SymmetricKey
        let toComputer: SymmetricKey
    }

    static func randomBytes(_ count: Int = nonceLength) -> Data {
        SymmetricKey(size: .init(bitCount: count * 8)).withUnsafeBytes { Data($0) }
    }

    /// The phone's promise about its nonce, sent before it sees the computer's.
    static func commitment(phoneKey: Data, computerKey: Data, phoneNonce: Data) -> Data {
        Data(SHA256.hash(data: Data("fudai commit".utf8) + phoneKey + computerKey + phoneNonce))
    }

    /// The six digits both screens show.
    static func code(computerKey: Data, phoneKey: Data, computerNonce: Data, phoneNonce: Data) -> String {
        let hash = SHA256.hash(data: Data("fudai code".utf8) + computerKey + phoneKey + computerNonce + phoneNonce)
        let number = hash.prefix(4).reduce(UInt32(0)) { $0 << 8 | UInt32($1) }
        return String(format: "%06u", number % 1_000_000)
    }

    static func sharedSecret(_ key: P256.KeyAgreement.PrivateKey, with computerKey: Data) throws -> Data {
        try key.sharedSecretFromKeyAgreement(with: .init(x963Representation: computerKey)).withUnsafeBytes { Data($0) }
    }

    static func keys(input: Data, plainMessages: [Data], info: String) -> Keys {
        let transcript = Data(SHA256.hash(data: plainMessages.reduce(Data(), +)))
        let bytes = HKDF<SHA256>.deriveKey(
            inputKeyMaterial: SymmetricKey(data: input), salt: transcript, info: Data(info.utf8), outputByteCount: 64
        ).withUnsafeBytes { Data($0) }
        return Keys(fromComputer: SymmetricKey(data: bytes.prefix(32)), toComputer: SymmetricKey(data: bytes.suffix(32)))
    }

    static func seal(_ plain: Data, key: SymmetricKey, counter: UInt64) throws -> Data {
        let box = try AES.GCM.seal(plain, using: key, nonce: nonce(counter))
        return box.ciphertext + box.tag
    }

    static func open(_ sealed: Data, key: SymmetricKey, counter: UInt64) throws -> Data {
        guard sealed.count >= 16 else { throw CryptoKitError.incorrectParameterSize }
        let box = try AES.GCM.SealedBox(nonce: nonce(counter), ciphertext: sealed.dropLast(16), tag: sealed.suffix(16))
        return try AES.GCM.open(box, using: key)
    }

    private static func nonce(_ counter: UInt64) throws -> AES.GCM.Nonce {
        try AES.GCM.Nonce(data: Data(count: 4) + withUnsafeBytes(of: counter.bigEndian) { Data($0) })
    }
}
