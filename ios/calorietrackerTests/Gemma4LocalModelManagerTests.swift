import Foundation
import LiteRTLM
import Testing
@testable import calorietracker

@MainActor
struct Gemma4LocalModelManagerTests {
    @Test func approvedArtifactMetadataIsImmutable() {
        #expect(Gemma4LocalModelManager.modelID == "gemma-4-E2B-it")
        #expect(Gemma4LocalModelManager.artifactFilename == "gemma-4-E2B-it.litertlm")
        #expect(Gemma4LocalModelManager.sourceRevision == "6b78abd019e61a1ca4cbe3b212d2c9ce8ff38a94")
        #expect(Gemma4LocalModelManager.artifactByteCount == 2_588_147_712)
        #expect(Gemma4LocalModelManager.artifactSHA256 == "181938105e0eefd105961417e8da75903eacda102c4fce9ce90f50b97139a63c")
        #expect(Gemma4LocalModelManager.artifactURL.absoluteString.contains(Gemma4LocalModelManager.sourceRevision))
        #expect(Gemma4LocalModelManager.sourceURL.absoluteString.contains(Gemma4LocalModelManager.sourceRevision))
        #expect(Gemma4LocalModelManager.licenseURL.host == "ai.google.dev")
    }

    @Test func contextWindowMatchesStableMobileLimit() {
        #expect(Gemma4LocalModelManager.maxContextTokens == 4_096)
    }

    @Test func iosVisionEncoderUsesCPUWhileTextKeepsRequestedBackend() throws {
        let gpuConfig = try Gemma4LocalModelManager.engineConfig(
            modelPath: "/model.litertlm",
            backend: .gpu,
            cacheDir: "/cache"
        )
        let cpuConfig = try Gemma4LocalModelManager.engineConfig(
            modelPath: "/model.litertlm",
            backend: .cpu(threadCount: 2),
            cacheDir: "/cache"
        )

        #expect(gpuConfig.backend == .gpu)
        #expect(gpuConfig.visionBackend == .cpu(threadCount: 4))
        #expect(cpuConfig.backend == .cpu(threadCount: 2))
        #expect(cpuConfig.visionBackend == .cpu(threadCount: 4))
        // 16-bit numbers, the default on the graphics chip, break digits past 2,048 tokens.
        #expect(gpuConfig.activationDataType == .float32)
        #expect(cpuConfig.activationDataType == nil)
    }

    @Test func gpuCacheIsNewAndTheOld16BitOneIsRemoved() throws {
        let cache = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString, isDirectory: true)
        defer { try? FileManager.default.removeItem(at: cache) }
        let old = cache.appendingPathComponent("GPUText-CPUVision", isDirectory: true)
        try FileManager.default.createDirectory(at: old, withIntermediateDirectories: true)

        func prepare(_ backend: Backend) throws -> URL {
            try Gemma4LocalModelManager.prepareCacheDirectory(in: cache, for: backend, fileManager: .default)
        }
        let gpu = try prepare(.gpu)
        let kept = gpu.appendingPathComponent("weights")
        try Data([1]).write(to: kept)
        let cpu = try prepare(.cpu())

        #expect(!FileManager.default.fileExists(atPath: old.path))
        #expect(gpu != old && gpu != cpu)
        #expect(try prepare(.gpu) == gpu)
        #expect(FileManager.default.fileExists(atPath: kept.path))
    }

    @Test func eligibilityUsesMarketedMemoryClass() {
        let gib: UInt64 = 1_024 * 1_024 * 1_024

        #expect(Gemma4LocalModelManager.memoryClassGB(physicalMemoryBytes: 0) == 0)
        #expect(Gemma4LocalModelManager.memoryClassGB(physicalMemoryBytes: 7 * gib) == 7)
        #expect(Gemma4LocalModelManager.memoryClassGB(physicalMemoryBytes: 7 * gib + 1) == 8)
        #expect(!Gemma4LocalModelManager.isEligible(physicalMemoryBytes: 7 * gib))
        #expect(Gemma4LocalModelManager.isEligible(physicalMemoryBytes: 7 * gib + 1))
        #expect(Gemma4LocalModelManager.isEligible(physicalMemoryBytes: 8 * gib))
    }

    @Test func storageCheckIncludesInstallationHeadroom() {
        let required = Gemma4LocalModelManager.artifactByteCount
            + Gemma4LocalModelManager.installationHeadroomBytes
        #expect(!Gemma4LocalModelManager.hasRequiredStorage(availableBytes: required - 1))
        #expect(Gemma4LocalModelManager.hasRequiredStorage(availableBytes: required))
    }

    @Test func storageCheckCountsBytesKeptForResume() {
        // A resume only needs room for the rest of the artifact, not the whole 2.59 GB again.
        let kept: Int64 = 2_000_000_000
        let required = Gemma4LocalModelManager.artifactByteCount - kept
            + Gemma4LocalModelManager.installationHeadroomBytes

        #expect(Gemma4LocalModelManager.requiredStorageBytes(keptBytes: kept) == required)
        #expect(!Gemma4LocalModelManager.hasRequiredStorage(availableBytes: required - 1, keptBytes: kept))
        #expect(Gemma4LocalModelManager.hasRequiredStorage(availableBytes: required, keptBytes: kept))
        #expect(
            Gemma4LocalModelManager.requiredStorageBytes(keptBytes: .max)
                == Gemma4LocalModelManager.installationHeadroomBytes
        )
    }

    @Test func verificationStreamsExactBytesAndSHA256() throws {
        let root = makeTemporaryDirectory()
        defer { try? FileManager.default.removeItem(at: root) }
        let file = root.appendingPathComponent("fixture.bin")
        try Data("abc".utf8).write(to: file)

        let verification = try Gemma4LocalModelManager.verifyArtifact(
            at: file,
            chunkSize: 2
        )

        #expect(verification.byteCount == 3)
        #expect(verification.sha256 == "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad")
    }

    /// #846: the checksum kept the whole downloaded model in memory, so iOS closed the app.
    @Test func verificationDoesNotKeepTheFileInMemory() throws {
        let root = makeTemporaryDirectory()
        defer { try? FileManager.default.removeItem(at: root) }
        let file = root.appendingPathComponent("large.bin")
        #expect(FileManager.default.createFile(atPath: file.path, contents: nil))
        let handle = try FileHandle(forWritingTo: file)
        // An empty file of this length takes no space on disk.
        let size: Int64 = 1_024 * 1_024 * 1_024
        try handle.truncate(atOffset: UInt64(size))
        try handle.close()

        let before = peakMemoryBytes()
        let verification = try Gemma4LocalModelManager.verifyArtifact(at: file)

        #expect(verification.byteCount == size)
        #expect(before > 0)
        #expect(peakMemoryBytes() - before < size / 2)
    }

    @Test func engineOnlyUsesBackendsThatFitInMemory() {
        let gb = 1_000_000_000
        func backends(_ variant: Gemma4LocalModelManager.Variant, _ memory: Int) -> [Backend] {
            Gemma4LocalModelManager.backends(for: variant, availableMemory: memory)
        }

        #expect(backends(.e4b, 6 * gb) == [.gpu, .cpu()])
        #expect(backends(.e4b, 3 * gb) == [.cpu()])
        #expect(backends(.e4b, 1 * gb) == [])
        #expect(backends(.e2b, 3 * gb) == [.gpu, .cpu()])
        #expect(backends(.e2b, 1 * gb) == [])
        // Enough for 16-bit numbers on the graphics chip, but not for 32-bit ones.
        #expect(backends(.e4b, 4_100_000_000) == [.cpu()])
        #expect(backends(.e2b, 2_100_000_000) == [.cpu()])
        // The simulator doesn't know its limit.
        #expect(backends(.e4b, 0) == [.gpu, .cpu()])
    }

    @Test func downloadReportsAboutOneProgressStepForEveryPercent() {
        let e4b = Gemma4LocalModelManager.Variant.e4b.byteCount
        let step = GemmaArtifactDownloadOperation.progressStepBytes(expectedByteCount: e4b)
        #expect(e4b / step == 100)
        #expect(GemmaArtifactDownloadOperation.progressStepBytes(expectedByteCount: 10) == 1_024 * 1_024)
    }

    @Test func installRequiresBothExactSizeAndVerifiedMarker() throws {
        let root = makeTemporaryDirectory()
        defer { try? FileManager.default.removeItem(at: root) }
        let model = root.appendingPathComponent("model.litertlm")
        let marker = root.appendingPathComponent("verified.sha256")
        try Data([0x01, 0x02, 0x03]).write(to: model)

        #expect(!Gemma4LocalModelManager.hasVerifiedInstall(
            modelURL: model,
            verificationMarkerURL: marker,
            expectedByteCount: 3,
            expectedSHA256: "approved",
            fileManager: .default
        ))

        try Data("wrong".utf8).write(to: marker)
        #expect(!Gemma4LocalModelManager.hasVerifiedInstall(
            modelURL: model,
            verificationMarkerURL: marker,
            expectedByteCount: 3,
            expectedSHA256: "approved",
            fileManager: .default
        ))

        try Data("approved".utf8).write(to: marker)
        #expect(Gemma4LocalModelManager.hasVerifiedInstall(
            modelURL: model,
            verificationMarkerURL: marker,
            expectedByteCount: 3,
            expectedSHA256: "approved",
            fileManager: .default
        ))
    }

    @Test func providerSelectionAlsoRequiresSuccessfulRuntimeMarker() throws {
        let root = makeTemporaryDirectory()
        defer { try? FileManager.default.removeItem(at: root) }
        let model = root.appendingPathComponent("model.litertlm")
        let verificationMarker = root.appendingPathComponent("verified.sha256")
        let preparedMarker = root.appendingPathComponent("prepared.version")
        try Data([0x01, 0x02, 0x03]).write(to: model)
        try Data("approved".utf8).write(to: verificationMarker)

        #expect(!Gemma4LocalModelManager.hasPreparedInstall(
            modelURL: model,
            verificationMarkerURL: verificationMarker,
            preparedMarkerURL: preparedMarker,
            expectedByteCount: 3,
            expectedSHA256: "approved",
            fileManager: .default
        ))

        try Data("wrong-runtime".utf8).write(to: preparedMarker)
        #expect(!Gemma4LocalModelManager.hasPreparedInstall(
            modelURL: model,
            verificationMarkerURL: verificationMarker,
            preparedMarkerURL: preparedMarker,
            expectedByteCount: 3,
            expectedSHA256: "approved",
            fileManager: .default
        ))

        try Data(Gemma4LocalModelManager.preparedMarkerContents.utf8).write(to: preparedMarker)
        #expect(Gemma4LocalModelManager.hasPreparedInstall(
            modelURL: model,
            verificationMarkerURL: verificationMarker,
            preparedMarkerURL: preparedMarker,
            expectedByteCount: 3,
            expectedSHA256: "approved",
            fileManager: .default
        ))
    }

    @Test func deletionRemovesOnlyTheDedicatedModelRoot() throws {
        let parent = makeTemporaryDirectory()
        defer { try? FileManager.default.removeItem(at: parent) }
        let modelRoot = parent.appendingPathComponent("Gemma4E2B", isDirectory: true)
        let sibling = parent.appendingPathComponent("keep.txt")
        try FileManager.default.createDirectory(at: modelRoot, withIntermediateDirectories: true)
        try Data([0x01]).write(to: modelRoot.appendingPathComponent("partial.bin"))
        try Data([0x02]).write(to: sibling)

        let manager = Gemma4LocalModelManager(
            rootDirectory: modelRoot,
            physicalMemoryBytes: Gemma4LocalModelManager.minimumPhysicalMemoryBytes
        )
        #expect(manager.hasStoredData)

        try manager.delete()

        #expect(!FileManager.default.fileExists(atPath: modelRoot.path))
        #expect(FileManager.default.fileExists(atPath: sibling.path))
        #expect(manager.state == .notDownloaded)
    }

    @Test func cancellingOutsideAnActiveDownloadNeverDeletesStoredData() throws {
        let root = makeTemporaryDirectory()
        defer { try? FileManager.default.removeItem(at: root) }
        let storedFile = root.appendingPathComponent("keep.partial")
        try Data([0x01]).write(to: storedFile)
        let manager = Gemma4LocalModelManager(
            rootDirectory: root,
            physicalMemoryBytes: Gemma4LocalModelManager.minimumPhysicalMemoryBytes
        )

        manager.cancelDownload()

        #expect(FileManager.default.fileExists(atPath: storedFile.path))
        #expect(manager.hasStoredData)
    }

    @Test func onlyAttemptsWithoutLastingProgressSpendTheRetryBudget() {
        var retry = GemmaDownloadRetryState(delays: [1, 2])
        let timeout = URLError(.timedOut)

        #expect(retry.recordFailure(timeout, lastingProgressBytes: 0) == .retry(after: 1))
        #expect(retry.recordFailure(timeout, lastingProgressBytes: 0) == .retry(after: 2))
        #expect(retry.recordFailure(timeout, lastingProgressBytes: 512) == .retry(after: 1))
        #expect(retry.recordFailure(timeout, lastingProgressBytes: 0) == .retry(after: 2))
        #expect(retry.recordFailure(timeout, lastingProgressBytes: 0) == .fail)
    }

    @Test func restartThatEndsBelowTheOldPartialSpendsTheRetryBudget() {
        // A server that ignores Range replaces the partial; dropping before the old length leaves
        // less than the attempt started with, even though it received bytes.
        var retry = GemmaDownloadRetryState(delays: [1])
        let dropped = URLError(.networkConnectionLost)

        #expect(retry.recordFailure(dropped, lastingProgressBytes: -4_096) == .retry(after: 1))
        #expect(retry.recordFailure(dropped, lastingProgressBytes: -4_096) == .fail)
    }

    @Test func permanentFailuresAreNotRetried() {
        var retry = GemmaDownloadRetryState(delays: [1, 2])

        #expect(retry.recordFailure(
            GemmaArtifactDownloadOperation.DownloadError.httpStatus(404),
            lastingProgressBytes: 0
        ) == .fail)
        #expect(retry.recordFailure(
            GemmaArtifactDownloadOperation.DownloadError.httpStatus(403),
            lastingProgressBytes: 0
        ) == .fail)
        #expect(retry.recordFailure(URLError(.badURL), lastingProgressBytes: 0) == .fail)
    }

    @Test func transientClassificationCoversNetworkDropsAndServerErrors() {
        #expect(GemmaDownloadRetryState.isTransient(URLError(.networkConnectionLost)))
        #expect(GemmaDownloadRetryState.isTransient(URLError(.timedOut)))
        #expect(GemmaDownloadRetryState.isTransient(
            GemmaArtifactDownloadOperation.DownloadError.httpStatus(503)
        ))
        #expect(GemmaDownloadRetryState.isTransient(
            GemmaArtifactDownloadOperation.DownloadError.httpStatus(429)
        ))
        // The partial was reset to zero, so the retry starts over instead of failing.
        #expect(GemmaDownloadRetryState.isTransient(
            GemmaArtifactDownloadOperation.DownloadError.unexpectedRange
        ))
        #expect(!GemmaDownloadRetryState.isTransient(
            GemmaArtifactDownloadOperation.DownloadError.httpStatus(404)
        ))
        #expect(!GemmaDownloadRetryState.isTransient(
            GemmaArtifactDownloadOperation.DownloadError.invalidHTTPResponse
        ))
        #expect(!GemmaDownloadRetryState.isTransient(URLError(.cancelled)))
        #expect(!GemmaDownloadRetryState.isTransient(CancellationError()))
    }

    @Test func noticesAreBundledForOfflineViewing() throws {
        let url = try #require(LiteRTLMNoticesView.noticesURL(in: .main))
        let attributes = try FileManager.default.attributesOfItem(atPath: url.path)
        let size = try #require((attributes[.size] as? NSNumber)?.intValue)
        #expect(size > 1_000_000)
    }

    /// The most memory this process has used so far.
    private func peakMemoryBytes() -> Int64 {
        var info = task_vm_info_data_t()
        var count = mach_msg_type_number_t(MemoryLayout<task_vm_info_data_t>.size / MemoryLayout<natural_t>.size)
        let result = withUnsafeMutablePointer(to: &info) {
            $0.withMemoryRebound(to: integer_t.self, capacity: Int(count)) {
                task_info(mach_task_self_, task_flavor_t(TASK_VM_INFO), $0, &count)
            }
        }
        return result == KERN_SUCCESS ? info.ledger_phys_footprint_peak : 0
    }

    private func makeTemporaryDirectory() -> URL {
        let directory = FileManager.default.temporaryDirectory
            .appendingPathComponent("Gemma4LocalModelManagerTests-\(UUID().uuidString)", isDirectory: true)
        try? FileManager.default.createDirectory(at: directory, withIntermediateDirectories: true)
        return directory
    }
}
