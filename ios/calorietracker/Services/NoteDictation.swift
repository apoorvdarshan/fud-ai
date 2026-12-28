import AVFoundation
import Combine
import SwiftUI

/// Dictation into a note box: tap to start, tap to stop, and the words are added to the text.
///
/// Coach's recorder does the work, with the provider and language from Settings → Speech-to-Text.
/// Every recording gets a new recorder, so whatever a discarded one still delivers is dropped.
/// The screen that holds the box calls `discard()` when it goes away.
@Observable
final class NoteDictation {
    /// From the tap until the words are in the box, or the recording failed or was discarded.
    private(set) var isActive = false
    private(set) var errorMessage: String?
    private var recorder = CoachVoiceRecorder()

    @ObservationIgnored private var text: Binding<String>?
    @ObservationIgnored private var interruptions: AnyCancellable?

    var isTranscribing: Bool { isActive && recorder.phase == .transcribing }
    var elapsed: TimeInterval { recorder.elapsed }
    var liveText: String { recorder.liveText }

    func start(addingTo text: Binding<String>) {
        guard !isActive else { return }
        let recorder = CoachVoiceRecorder()
        follow(recorder, addingTo: text)
        recorder.begin()
        // Hands-free from the first tap, as after a quick tap in Coach.
        recorder.lock()
    }

    func stop() {
        guard isActive, recorder.isRecording else { return }
        recorder.stopAndSend()
    }

    /// Turns the microphone off and leaves the text alone.
    func discard() {
        guard isActive else { return }
        if recorder.isRecording { recorder.cancel() }
        recorder = CoachVoiceRecorder()
        finish()
    }

    /// `start` without the microphone.
    func follow(_ recorder: CoachVoiceRecorder, addingTo text: Binding<String>) {
        self.recorder = recorder
        self.text = text
        errorMessage = nil
        isActive = true
        interruptions = Self.interruptions.sink { [weak self] _ in
            // A finished recording may still be transcribed: its microphone is already off.
            guard let self, self.recorder.isRecording else { return }
            self.discard()
        }
        waitForResult(of: recorder)
    }

    /// The recorder sets its last values one after another, so they are read once it is done.
    private func waitForResult(of recorder: CoachVoiceRecorder) {
        withObservationTracking {
            _ = recorder.phase
            _ = recorder.submittedTranscript
        } onChange: { [weak self, weak recorder] in
            Task { @MainActor [weak self, weak recorder] in
                guard let self, let recorder, self.isActive, recorder === self.recorder else { return }
                if let transcript = recorder.submittedTranscript {
                    if let text = self.text {
                        text.wrappedValue = Self.adding(transcript, to: text.wrappedValue)
                    }
                    self.finish()
                } else if recorder.phase == .idle {
                    self.errorMessage = recorder.errorMessage
                        ?? String(localized: "No speech was detected in this recording.")
                    self.finish()
                } else {
                    self.waitForResult(of: recorder)
                }
            }
        }
    }

    private func finish() {
        isActive = false
        text = nil
        interruptions = nil
    }

    /// The app went to the background, or a call or another app took the microphone.
    private static var interruptions: AnyPublisher<Notification, Never> {
        let center = NotificationCenter.default
        return center.publisher(for: UIApplication.didEnterBackgroundNotification)
            .merge(with: center.publisher(for: AVAudioSession.interruptionNotification)
                .filter {
                    let type = $0.userInfo?[AVAudioSessionInterruptionTypeKey] as? UInt
                    return type.flatMap(AVAudioSession.InterruptionType.init) == .began
                }
                .receive(on: DispatchQueue.main))
            .eraseToAnyPublisher()
    }

    /// Spoken words go after what is already there, one space apart.
    nonisolated static func adding(_ spoken: String, to text: String) -> String {
        let spoken = spoken.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !spoken.isEmpty else { return text }
        guard let last = text.last, !last.isWhitespace else { return text + spoken }
        return text + " " + spoken
    }
}
