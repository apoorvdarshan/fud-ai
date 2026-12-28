import SwiftUI
import Testing
@testable import calorietracker

/// The microphone in the note boxes only ever adds to the text. No test here records.
@MainActor
struct NoteDictationTests {
    @Test func spokenWordsGoAfterTheText() {
        #expect(NoteDictation.adding("  half the sauce\n", to: "") == "half the sauce")
        #expect(NoteDictation.adding("half the sauce", to: "Rice 200 g,") == "Rice 200 g, half the sauce")
        #expect(NoteDictation.adding("half the sauce", to: "Rice 200 g, ") == "Rice 200 g, half the sauce")
        #expect(NoteDictation.adding("half the sauce", to: "Rice 200 g\n") == "Rice 200 g\nhalf the sauce")
        #expect(NoteDictation.adding(" \n", to: "Rice 200 g") == "Rice 200 g")
    }

    @Test func transcriptIsAddedToWhatIsInTheBoxAtThatMoment() async throws {
        let box = Box("Rice")
        let (dictation, recorder) = transcribing(into: box)
        #expect(dictation.isActive && dictation.isTranscribing)

        box.text = "Rice 200 g"
        recorder.phase = .idle
        recorder.submittedTranscript = "half the sauce"
        #expect(dictation.isActive, "Analyze stays off until the words are in the box")
        try await waitUntilDone(dictation)
        #expect(box.text == "Rice 200 g half the sauce")
        #expect(dictation.errorMessage == nil)
    }

    @Test func failureShowsItsMessageAndKeepsTheText() async throws {
        let box = Box("Rice")
        let (dictation, recorder) = transcribing(into: box)
        recorder.errorMessage = "No internet"
        recorder.phase = .idle
        try await waitUntilDone(dictation)
        #expect(box.text == "Rice")
        #expect(dictation.errorMessage == "No internet")

        // The next try starts clean, and hearing nothing says so.
        let second = CoachVoiceRecorder()
        second.phase = .transcribing
        dictation.follow(second, addingTo: box.binding)
        #expect(dictation.errorMessage == nil)
        second.phase = .idle
        try await waitUntilDone(dictation)
        #expect(box.text == "Rice")
        #expect(dictation.errorMessage?.isEmpty == false)
    }

    @Test func transcriptAfterTheScreenIsGoneIsDropped() async throws {
        let box = Box("Rice")
        let (dictation, recorder) = transcribing(into: box)
        dictation.discard()
        #expect(!dictation.isActive)

        recorder.phase = .idle
        recorder.submittedTranscript = "half the sauce"
        try await Task.sleep(for: .milliseconds(50))
        #expect(box.text == "Rice")
        #expect(dictation.errorMessage == nil)
    }

    @Test func goingToTheBackgroundDiscardsARecordingButNotATranscription() {
        let box = Box("Rice")
        let (dictation, recorder) = transcribing(into: box)
        NotificationCenter.default.post(name: UIApplication.didEnterBackgroundNotification, object: nil)
        #expect(dictation.isActive)

        recorder.phase = .locked
        NotificationCenter.default.post(name: UIApplication.didEnterBackgroundNotification, object: nil)
        #expect(!dictation.isActive)
        #expect(recorder.phase == .idle)
        #expect(box.text == "Rice")
    }

    private func transcribing(into box: Box) -> (NoteDictation, CoachVoiceRecorder) {
        let recorder = CoachVoiceRecorder()
        recorder.phase = .transcribing
        let dictation = NoteDictation()
        dictation.follow(recorder, addingTo: box.binding)
        return (dictation, recorder)
    }

    private func waitUntilDone(_ dictation: NoteDictation) async throws {
        for _ in 0..<200 where dictation.isActive { try await Task.sleep(for: .milliseconds(5)) }
        #expect(!dictation.isActive)
    }
}

@MainActor
private final class Box {
    var text: String
    init(_ text: String) { self.text = text }
    var binding: Binding<String> { Binding(get: { self.text }, set: { self.text = $0 }) }
}
