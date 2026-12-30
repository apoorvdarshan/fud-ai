import SwiftUI

struct WorkoutTextView: View {
    @Environment(\.dismiss) private var dismiss
    @Environment(StrengthWorkoutStore.self) private var workoutStore
    @AppStorage(EnergyUnit.storageKey) private var energyUnit = EnergyUnit.defaultUnit
    let selectedDate: Date
    let unit: WeightUnit
    let bodyWeightKg: Double
    let onAdded: (Date) -> Void
    var startsWithVoice = false
    @State private var description = ""
    @State private var draft: WorkoutTextDraft?
    @State private var followUps: [WorkoutFollowUp] = []
    @State private var clarification: WorkoutClarification?
    @State private var reply = ""
    @State private var voiceReply = false
    @State private var requestID = UUID()
    @FocusState private var inputFocused: Bool
    @State private var busy = false
    @State private var error: String?
    @State private var request: Task<Void, Never>?
    private var library: [ExerciseLibraryItem] { workoutStore.exerciseLibrary.exercises }

    var body: some View {
        VStack(spacing: 0) {
            if voiceReply {
                VoiceInputView(onCancel: { voiceReply = false }, onSubmit: { text in
                    voiceReply = false
                    answer(text)
                })
            } else if draft == nil && !busy && error == nil && description.isEmpty {
                if startsWithVoice {
                    VoiceInputView(onCancel: { dismiss() }, onSubmit: submit)
                } else {
                    TextFoodInputView(onCancel: { dismiss() }, onSubmit: submit, placeholders: [
                        String(localized: "20 minutes of rope skipping"),
                        String(localized: "3 sets of 10 bench presses at 40 kg"),
                        String(localized: "Standing calf raise machine, 3 sets of 20, RPE 6")
                    ])
                }
            } else {
                reviewContent.frame(width: 340, height: 480)
            }
        }
        .onDisappear { request?.cancel() }
    }

    private func submit(_ text: String) {
        description = String(text.prefix(4000))
        analyze()
    }

    private var reviewContent: some View {
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 16) {
                    if let binding = Binding($draft) {
                        WorkoutTextReview(draft: binding)
                        if let planned = try? binding.wrappedValue.planned(library: library),
                           let estimate = StrengthWorkoutBurnEstimator.estimate(exercises: planned, bodyWeightKg: bodyWeightKg,
                               defaultWeightUnit: unit, defaultRPEScale: workoutStore.preferences.rpeScale) {
                            HStack(spacing: 12) {
                                AppIconTile("flame.fill", color: AppColors.energyBurn)
                                Text("Estimated burn: \(energyUnit.format(kcal: estimate.calories))")
                                    .font(.system(.headline, design: .rounded, weight: .bold))
                            }
                            .appCard(padding: 12)
                        }
                        Text("Calories are estimates. Use Calculate in the diary after adding your workout.")
                            .font(.footnote).foregroundStyle(.secondary)
                        Button("Add to diary", action: save).buttonStyle(AppPrimaryButtonStyle())
                            .disabled(binding.wrappedValue.exercises.isEmpty)
                        Button("Edit description") { draft = nil; error = nil; clarification = nil; followUps = [] }
                            .buttonStyle(AppSecondaryButtonStyle())
                    } else if clarification != nil || !followUps.isEmpty {
                        followUpContent(clarification)
                    } else {
                        Text("Describe what you did. Review the details before adding them to your workout diary.")
                        TextField("20 minutes of rope skipping, then 3 sets of 10 bench presses at 40 kg",
                                  text: $description, axis: .vertical)
                            .lineLimit(2...5).textFieldStyle(.plain)
                            .autocorrectionDisabled().focused($inputFocused)
                            .appCard()
                            .accessibilityLabel("Workout description")
                            .onChange(of: description) { _, value in
                                if value.count > 4000 { description = String(value.prefix(4000)) }
                                error = nil
                                followUps = []
                                clarification = nil
                            }
                        analyzeButton
                        .disabled(description.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty)
                        Button("Cancel") { dismiss() }
                            .foregroundStyle(.secondary)
                            .frame(maxWidth: .infinity, minHeight: 44)
                        if busy { ProgressView().frame(maxWidth: .infinity) }
                    }
                    if let error { Text(error).foregroundStyle(.red) }
                }
                .font(.system(.body, design: .rounded))
                .padding(AppLayout.sideMargin)
                .disabled(busy)
            }
            .background(AppColors.appBackground)
            // The review has its own heading; beside two buttons the title would be cut.
            .navigationTitle(draft == nil ? (startsWithVoice ? "Voice workout" : "Describe workout") : "")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("Close") { dismiss() } }
                ToolbarItem(placement: .primaryAction) { Button("Start over", action: startOver) }
            }
        }
    }

    private var analyzeButton: some View {
        Button(action: analyze) {
            Text(busy ? "Finding exercises…" : (error == nil ? "Analyze" : "Retry"))
        }
        .buttonStyle(AppPrimaryButtonStyle(isBusy: busy))
    }

    @ViewBuilder
    private func followUpContent(_ question: WorkoutClarification?) -> some View {
        Text(description).font(.subheadline).foregroundStyle(.secondary)
        ForEach(followUps.indices, id: \.self) { index in
            Text(ExerciseLabels.term(followUps[index].answer)).font(.subheadline).foregroundStyle(.secondary)
        }
        if let question {
            Text(question.question).font(.system(.headline, design: .rounded, weight: .bold))
            LazyVGrid(columns: [GridItem(.flexible()), GridItem(.flexible())], spacing: 8) {
                ForEach(question.options, id: \.self) { option in
                    Button(ExerciseLabels.term(option)) { answer(option) }.buttonStyle(AppSecondaryButtonStyle())
                }
            }
            TextField("Your answer", text: $reply, axis: .vertical)
                .lineLimit(1...3).textFieldStyle(.plain)
                .appCard(padding: 14)
                .accessibilityLabel("Your answer")
                .onChange(of: reply) { _, value in
                    if value.count > 500 { reply = String(value.prefix(500)) }
                }
            Button("Continue") { answer(reply) }.buttonStyle(AppPrimaryButtonStyle())
                .disabled(reply.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty)
            Button("Voice reply", systemImage: "mic") { voiceReply = true }.buttonStyle(AppSecondaryButtonStyle())
        } else {
            analyzeButton
            if busy { ProgressView().frame(maxWidth: .infinity) }
        }
    }

    private func answer(_ text: String) {
        guard let clarification else { return }
        do {
            let conversation = try WorkoutConversation(original: description, turns: followUps)
                .answering(question: clarification.question, answer: text)
            followUps = conversation.turns
            self.clarification = nil
            reply = ""
            analyze()
        } catch { self.error = error.localizedDescription }
    }

    private func startOver() {
        requestID = UUID()
        request?.cancel()
        request = nil
        description = ""
        followUps = []
        clarification = nil
        reply = ""
        draft = nil
        error = nil
        busy = false
        voiceReply = false
    }

    private func analyze() {
        inputFocused = false
        busy = true; error = nil
        let id = UUID()
        requestID = id
        request = Task { @MainActor in
            defer { if requestID == id { busy = false } }
            do {
                let context = try WorkoutConversation(original: description, turns: followUps).requestDescription()
                let result = try await GeminiService.analyzeWorkout(description: context, date: selectedDate,
                                                                     unit: unit, library: library)
                try Task.checkCancellation()
                guard requestID == id else { return }
                clarification = nil
                draft = result
            } catch is CancellationError { }
            catch let question as WorkoutClarification {
                guard requestID == id, !Task.isCancelled else { return }
                clarification = question
                reply = ""
            }
            catch {
                guard requestID == id, !Task.isCancelled else { return }
                self.error = error.localizedDescription
            }
        }
    }

    private func save() {
        guard let draft else { return }
        do {
            try workoutStore.addTextWorkout(draft, library: library)
            if let date = StrengthWorkoutDate.date(for: draft.date) { onAdded(date) }
            dismiss()
        } catch { self.error = error.localizedDescription }
    }
}

private struct WorkoutTextReview: View {
    @Binding var draft: WorkoutTextDraft
    @AppStorage(HeightUnit.storageKey) private var heightUnit = HeightUnit.ftin
    @Environment(\.dynamicTypeSize) private var typeSize

    var body: some View {
        VStack(alignment: .leading, spacing: 16) {
            AppSectionTitle(String(localized: "Review workout"))
            TextField("Date (YYYY-MM-DD)", text: $draft.date)
                .appCard(padding: 14)
                .accessibilityLabel("Date (YYYY-MM-DD)")
            ForEach($draft.exercises) { $exercise in
                VStack(alignment: .leading, spacing: 10) {
                    Text(exercise.name).font(.system(.headline, design: .rounded, weight: .bold))
                    if exercise.exerciseID == nil {
                        Text("Custom timed activity · calorie estimate uses a general activity rate")
                            .font(.footnote).foregroundStyle(.secondary)
                    }
                    if !exercise.minutes.isEmpty || exercise.sets.isEmpty {
                        HStack {
                            Text("Minutes")
                            Spacer()
                            TextField("Minutes", text: $exercise.minutes).keyboardType(.decimalPad)
                                .accessibilityLabel("Minutes")
                                .workoutReviewField()
                                .frame(width: 96)
                        }
                    }
                    if let sport = exercise.cardioSport {
                        HStack {
                            Text(verbatim: "\(String(localized: "Distance", table: CardioDistance.table)) (\(CardioDistance.unit(sport, metric: heightUnit == .cm).symbol))")
                                .accessibilityHidden(true)
                            Spacer()
                            CardioDistanceField(meters: exercise.distance, sport: sport, isMetric: heightUnit == .cm) {
                                exercise.distanceMeters = $0
                            }
                            .frame(width: 96)
                        }
                    }
                    if !exercise.minutes.isEmpty {
                        Text("Effort (moderate if unspecified)").font(.system(.footnote, design: .rounded)).foregroundStyle(.secondary)
                        Picker("Effort", selection: $exercise.intensity) {
                            // Effort-specific keys: the plain "Light" key is the appearance option.
                            ForEach(StrengthWorkoutIntensity.allCases) { option in
                                Text(option.localizedTitle).tag(option.rawValue)
                            }
                        }.pickerStyle(.segmented)
                    }
                    if !exercise.sets.isEmpty {
                        Picker("Weight unit", selection: $exercise.unit) {
                            Text("kg").tag("kg")
                            Text("lbs").tag("lbs")
                        }.pickerStyle(.segmented)
                        VStack(spacing: 6) {
                            WorkoutLogSetHeadings(weightUnit: WeightUnit(rawValue: exercise.unit) ?? .kg, showsRest: false)
                            ForEach($exercise.sets) { $set in
                                // As in the diary, large numbers get the whole width and the set's name goes above them.
                                let stacks = typeSize.isAccessibilitySize
                                let row = stacks
                                    ? AnyLayout(VStackLayout(alignment: .leading, spacing: 4))
                                    : AnyLayout(HStackLayout(spacing: WorkoutLogSetLayout.spacing))
                                row {
                                    Text("Set \((exercise.sets.firstIndex { $0.id == set.id } ?? 0) + 1)")
                                        .font(.system(.footnote, design: .rounded)).foregroundStyle(.secondary)
                                        .lineLimit(1).minimumScaleFactor(0.6)
                                        .frame(width: stacks ? nil : WorkoutLogSetLayout.nameWidth, alignment: .leading)
                                    HStack(spacing: WorkoutLogSetLayout.spacing) {
                                        TextField("Weight (\(exercise.unit))", text: $set.weight)
                                            .keyboardType(.decimalPad).accessibilityLabel("Weight (\(exercise.unit))")
                                            .workoutReviewField()
                                        TextField("Reps", text: $set.reps).keyboardType(.numberPad).accessibilityLabel("Reps")
                                            .workoutReviewField()
                                        TextField("RPE 1–10", text: $set.rpe).keyboardType(.decimalPad).accessibilityLabel("RPE 1–10")
                                            .workoutReviewField()
                                    }
                                }
                            }
                        }
                    }
                    Button("Remove exercise", role: .destructive) {
                        let id = exercise.id
                        draft.exercises.removeAll { $0.id == id }
                    }
                    .font(.system(.subheadline, design: .rounded, weight: .semibold))
                    .frame(minHeight: 44)
                }
                .appCard()
            }
        }
    }
}

private extension View {
    /// A small number field, like the ones on the diary's exercise cards.
    func workoutReviewField() -> some View {
        font(.system(.body, design: .rounded, weight: .semibold).monospacedDigit())
            .multilineTextAlignment(.center)
            .padding(.horizontal, 6)
            .frame(minHeight: 40)
            .background(
                Color.primary.opacity(0.06),
                in: RoundedRectangle(cornerRadius: AppLayout.fieldCorner, style: .continuous)
            )
    }
}
