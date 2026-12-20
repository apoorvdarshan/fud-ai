import Foundation
import Security
import Testing
@testable import calorietracker

struct KeychainHelperTests {
    @Test func replacingAValuePreservesTheKeychainItem() throws {
        let account = UUID().uuidString
        defer { KeychainHelper.delete(key: account) }

        func persistentReference() throws -> Data {
            let query: [String: Any] = [
                kSecClass as String: kSecClassGenericPassword,
                kSecAttrService as String: "com.apoorvdarshan.calorietracker",
                kSecAttrAccount as String: account,
                kSecReturnPersistentRef as String: true,
            ]
            var result: CFTypeRef?
            let status = SecItemCopyMatching(query as CFDictionary, &result)
            try #require(status == errSecSuccess)
            return try #require(result as? Data)
        }

        try #require(KeychainHelper.save(key: account, value: "first"))
        let original = try persistentReference()
        try #require(KeychainHelper.save(key: account, value: "second"))
        let updated = try persistentReference()
        #expect(updated == original)
        #expect(KeychainHelper.load(key: account) == "second")
        #expect(KeychainHelper.delete(key: account))
        #expect(KeychainHelper.delete(key: account))
        #expect(KeychainHelper.load(key: account) == nil)
    }
}
