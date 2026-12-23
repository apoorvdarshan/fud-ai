import SwiftUI

struct RecordedSpeechModelPicker: View {
    let provider: SpeechProvider
    @AppStorage private var selectedModel: String

    init(provider: SpeechProvider) {
        self.provider = provider
        _selectedModel = AppStorage(wrappedValue: provider.defaultModel, SpeechSettings.recordedModelKey(for: provider))
    }

    var body: some View {
        let model = provider.recordedModelOrDefault(selectedModel)
        SettingsMenu(
            title: "Model", systemImage: "brain", value: model,
            selection: Binding(get: { model }, set: { selectedModel = provider.recordedModelOrDefault($0) })
        ) {
            ForEach(provider.recordedModelChoices, id: \.self) { model in
                Text(verbatim: model).tag(model)
            }
        }
    }
}
