import Foundation

/// Water taps from the Water widget's + button, waiting for the app to save them.
///
/// The widget extension cannot write the water diary, so each tap becomes a small file in
/// the shared App Group container. The app saves the taps into the diary the next time it
/// is in front, then deletes the files. Until then the widgets show them on top of the
/// app's saved total.
///
/// Each side writes only its own data: the widget adds files here and never writes the
/// snapshot, and the app writes the snapshot and never counts these files in it. Neither
/// can overwrite the other, so the two processes need no lock. The snapshot lists the IDs
/// of the logs in its total, so a tap is never counted in both.
///
/// Compiled into both the app and the widget extension (see the target membership
/// exception in the project). Keep this file free of app-only types.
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
    @discardableResult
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

    /// The water tapped on the diary's `day` that is still waiting in the queue. The widgets add it to
    /// the app's saved total for that day. `savedIDs` are the logs already in that total:
    /// the app saves a tap just before it deletes the tap's file, and for that moment the
    /// tap is in both places.
    static func pendingMilliliters(
        on day: Date = .now,
        excluding savedIDs: Set<UUID> = [],
        dayStartMinutes: Int = 0,
        calendar: Calendar = .current,
        directory: URL? = queueDirectory
    ) -> Int {
        pending(directory: directory)
            .filter {
                !savedIDs.contains($0.id)
                    && DiaryDay.isToday(day, now: $0.date, startMinutes: dayStartMinutes, calendar: calendar)
            }
            .reduce(0) { $0 + $1.milliliters }
    }

    static func remove(_ request: Request, directory: URL? = queueDirectory) {
        guard let directory else { return }
        try? FileManager.default.removeItem(at: directory.appendingPathComponent(request.fileName))
    }

    /// Hands each waiting tap to `add` and deletes the ones it saved. A tap `add` refuses
    /// stays queued for the next try. `add` must be safe to call twice for the same request.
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
