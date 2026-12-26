import Foundation

/// Downloads the AI model lists from the website, so a retired model can be replaced without an app
/// update. A new list is used from the next launch, never in the middle of a session.
nonisolated enum AIModelListUpdate {
    static let nextCheckKey = "aiModelListNextCheck"
    private static let address = URL(string: "https://www.fud-ai.app/ai-models/v1.json")!
    private static var file: URL { .applicationSupportDirectory.appending(path: "ai-models.json") }

    static func applySaved(to bundled: AIProviderCatalog) -> AIProviderCatalog {
        guard let data = try? Data(contentsOf: file) else { return bundled }
        return (try? bundled.updated(with: data)) ?? bundled
    }

    /// Looks for a newer list a day after the last successful check, or an hour after a failed one.
    static func checkIfDue(defaults: UserDefaults = .standard) async {
        guard !SimulatorTestEnvironment.isRunningTests, let bundled = AIProviderCatalog.bundled else { return }
        let now = Date.now.timeIntervalSince1970
        let hour: TimeInterval = 3_600
        // Further ahead than a day means the clock was moved back.
        let wait = defaults.double(forKey: nextCheckKey) - now
        guard wait <= 0 || wait > 24 * hour else { return }
        defaults.set(now + hour, forKey: nextCheckKey)
        guard let data = try? await download() else { return }
        let current = applySaved(to: bundled)
        guard let new = try? current.updated(with: data) else { return }
        if new.revision > current.revision {
            guard (try? save(data)) != nil else { return }
        }
        defaults.set(now + 24 * hour, forKey: nextCheckKey)
    }

    private static func save(_ data: Data) throws {
        var file = file
        try FileManager.default.createDirectory(at: .applicationSupportDirectory, withIntermediateDirectories: true)
        try data.write(to: file, options: .atomic)
        var values = URLResourceValues()
        values.isExcludedFromBackup = true
        try file.setResourceValues(values)
    }

    private static func download() async throws -> Data {
        let configuration = URLSessionConfiguration.ephemeral
        configuration.httpCookieStorage = nil
        configuration.timeoutIntervalForRequest = 15
        configuration.timeoutIntervalForResource = 15
        let session = URLSession(configuration: configuration, delegate: SameHostRedirects(), delegateQueue: nil)
        defer { session.invalidateAndCancel() }
        let (bytes, response) = try await session.bytes(from: address)
        guard (response as? HTTPURLResponse)?.statusCode == 200 else { throw URLError(.badServerResponse) }
        var data = Data()
        for try await byte in bytes {
            data.append(byte)
            guard data.count <= AIProviderCatalog.maxDownloadBytes else { throw URLError(.dataLengthExceedsMaximum) }
        }
        return data
    }

    private final class SameHostRedirects: NSObject, URLSessionTaskDelegate {
        func urlSession(
            _ session: URLSession, task: URLSessionTask, willPerformHTTPRedirection response: HTTPURLResponse,
            newRequest request: URLRequest, completionHandler: @escaping (URLRequest?) -> Void
        ) {
            let isAllowed = request.url?.scheme == "https" && request.url?.host() == address.host()
            completionHandler(isAllowed ? request : nil)
        }
    }
}
