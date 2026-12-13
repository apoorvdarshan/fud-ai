import Foundation

enum WidgetWaterQuickAdd {
    static let milliliters = 250

    struct Request: Codable, Equatable {
        let id: UUID
        let date: Date
        let milliliters: Int

        var fileName: String { "\(id.uuidString).json" }
    }

    private static var queueDirectory: URL? {
        FileManager.default
            .containerURL(forSecurityApplicationGroupIdentifier: WidgetSnapshot.appGroupID)?
            .appendingPathComponent("Library/Application Support/FudAIWidgets/WaterQuickAdd", isDirectory: true)
    }

    // Each tap gets its own file so draining the queue can't overwrite a new tap.
    static func enqueue(date: Date = .now, directory: URL? = queueDirectory) throws -> Request {
        guard let directory else { throw CocoaError(.fileNoSuchFile) }
        try FileManager.default.createDirectory(at: directory, withIntermediateDirectories: true)
        let request = Request(id: UUID(), date: date, milliliters: milliliters)
        try JSONEncoder().encode(request).write(
            to: directory.appendingPathComponent(request.fileName),
            options: [.atomic, .completeFileProtectionUntilFirstUserAuthentication]
        )
        return request
    }

    static func pending(directory: URL? = queueDirectory) -> [Request] {
        guard let directory,
              let files = try? FileManager.default.contentsOfDirectory(
                  at: directory, includingPropertiesForKeys: nil, options: .skipsHiddenFiles
              ) else { return [] }
        let decoder = JSONDecoder()
        return files.compactMap { file -> Request? in
            guard file.pathExtension == "json",
                  let data = try? Data(contentsOf: file),
                  let request = try? decoder.decode(Request.self, from: data),
                  request.fileName == file.lastPathComponent else { return nil }
            return request
        }.sorted { $0.date < $1.date }
    }

    static func remove(_ request: Request, directory: URL? = queueDirectory) {
        guard let directory else { return }
        try? FileManager.default.removeItem(at: directory.appendingPathComponent(request.fileName))
    }

    static func drain(directory: URL? = queueDirectory, add: (Request) -> Bool) {
        for request in pending(directory: directory) where add(request) {
            remove(request, directory: directory)
        }
    }

    static func removeAll(directory: URL? = queueDirectory) {
        guard let directory else { return }
        try? FileManager.default.removeItem(at: directory)
    }
}
