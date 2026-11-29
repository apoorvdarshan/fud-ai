import UIKit

/// A single protected, atomic snapshot keeps image order and never enters the diary.
nonisolated enum FoodCaptureArchive {
    private static let queue = DispatchQueue(label: "food.capture.archive", qos: .utility)
    private static var url: URL { URL.applicationSupportDirectory.appending(path: "food-capture.plist") }

    static func deleteAll() {
        queue.sync { writeSnapshot([]) }
    }

    static var hasSnapshot: Bool {
        queue.sync { FileManager.default.fileExists(atPath: url.path) }
    }

    static func load() -> [UIImage] {
        queue.sync { readSnapshot() }
    }

    private static func readSnapshot() -> [UIImage] {
        guard let data = try? Data(contentsOf: url),
              let photos = try? PropertyListDecoder().decode([Data].self, from: data) else { return [] }
        return photos.compactMap { UIImage(data: $0) }
    }

    static func save(_ images: [UIImage]) {
        queue.async { writeSnapshot(images) }
    }

    private static func writeSnapshot(_ images: [UIImage]) {
        do {
            if images.isEmpty {
                if FileManager.default.fileExists(atPath: url.path) { try FileManager.default.removeItem(at: url) }
                return
            }
            let photos = images.compactMap { $0.jpegData(compressionQuality: 0.95) }
            guard photos.count == images.count else { return }
            try FileManager.default.createDirectory(at: url.deletingLastPathComponent(), withIntermediateDirectories: true)
            try PropertyListEncoder().encode(photos).write(to: url, options: [.atomic, .completeFileProtection])
        } catch {
            NSLog("Could not persist pending food photos")
        }
    }
}
