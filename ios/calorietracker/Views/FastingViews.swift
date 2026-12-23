import SwiftUI

struct ActiveFastingRow: View {
    let session: FastingSession

    var body: some View {
        TimelineView(.periodic(from: .now, by: 1)) { context in
            let elapsed = session.duration(at: context.date)
            let progress = min(1, elapsed / TimeInterval(session.goalMinutes * 60))
            HStack(spacing: DiaryRowLayout.spacing) {
                DiaryIconRow(
                    systemImage: "timer", color: AppColors.fasting, title: Text("Fast in progress"),
                    value: FastingDurationFormatter.compact(seconds: elapsed),
                    detail: String(localized: "\(FastingDurationFormatter.goal(minutes: session.goalMinutes)) goal")
                ) {
                    SlantedProgressBar(
                        progress: progress, colors: [AppColors.fasting], height: 6, count: 16,
                        glows: false, track: Color.primary.opacity(0.1)
                    )
                    .padding(.vertical, 4)
                    Text("Started \(session.startedAt.formatted(date: .omitted, time: .shortened))")
                        .font(.system(.caption, design: .rounded))
                        .foregroundStyle(.secondary)
                }
                DiaryRowChevron()
            }
        }
    }
}

/// At the end of a diary row that opens an editor.
private struct DiaryRowChevron: View {
    var body: some View {
        Image(systemName: "chevron.right")
            .font(.caption.weight(.semibold))
            .foregroundStyle(.tertiary)
            .accessibilityHidden(true)
    }
}

struct CompletedFastingRow: View {
    let session: FastingSession

    var body: some View {
        HStack(spacing: DiaryRowLayout.spacing) {
            DiaryIconRow(
                systemImage: "timer", color: AppColors.fasting,
                title: Text("\(FastingDurationFormatter.compact(seconds: session.duration())) fast"),
                value: String(localized: "\(FastingDurationFormatter.goal(minutes: session.goalMinutes)) goal"),
                detail: session.endedAt.map { endedAt in
                    "\(session.startedAt.formatted(date: .omitted, time: .shortened)) – \(endedAt.formatted(date: .omitted, time: .shortened))"
                }
            )
            DiaryRowChevron()
        }
    }
}

struct FastingStartSheet: View {
    @Environment(\.dismiss) private var dismiss
    let defaultGoalMinutes: Int
    let onStart: (Int) -> Void
    @State private var selectedHours: Int

    init(defaultGoalMinutes: Int, onStart: @escaping (Int) -> Void) {
        self.defaultGoalMinutes = defaultGoalMinutes
        self.onStart = onStart
        _selectedHours = State(initialValue: min(168, max(1, defaultGoalMinutes / 60)))
    }

    var body: some View {
        NavigationStack {
            VStack(spacing: 22) {
                AppIconTile("timer", color: AppColors.fasting, size: 56)

                Text("Choose a fasting goal")
                    .font(.system(.title2, design: .rounded, weight: .bold))

                HStack(spacing: 4) {
                    Picker("Hours", selection: $selectedHours) {
                        ForEach(1...168, id: \.self) { hours in
                            Text("\(hours)").tag(hours)
                        }
                    }
                    .pickerStyle(.wheel)
                    .frame(width: 150, height: 170)
                    .clipped()
                    Text("hours")
                        .font(.system(.title3, design: .rounded))
                        .foregroundStyle(.secondary)
                }

                Button {
                    onStart(selectedHours * 60)
                    dismiss()
                } label: {
                    Label("Start Fast", systemImage: "play.fill")
                }
                .buttonStyle(AppPrimaryButtonStyle())
                .padding(.horizontal, 20)
                Spacer()
            }
            .padding(.top, 24)
            .background(AppColors.appBackground)
            .navigationTitle("Start Fast")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("Cancel") { dismiss() }
                }
            }
        }
        .presentationDetents([.medium])
    }
}

struct FastingGoalPickerSheet: View {
    let onSave: (Int) -> Void
    @State private var selectedHours: Int

    init(currentGoalMinutes: Int, onSave: @escaping (Int) -> Void) {
        self.onSave = onSave
        _selectedHours = State(initialValue: min(168, max(1, currentGoalMinutes / 60)))
    }

    var body: some View {
        WheelSheet(title: String(localized: "Default Fasting Goal")) {
            onSave(selectedHours * 60)
        } wheel: {
            HStack(spacing: 0) {
                WheelColumn(title: Text("Hours"), selection: $selectedHours, values: Array(1...168))
                WheelUnit(Text("hours"))
            }
        }
        .presentationDetents([.medium])
    }
}

struct FastingSessionEditorView: View {
    @Environment(\.dismiss) private var dismiss
    let session: FastingSession
    let onSave: (FastingSession) -> Bool
    let onEndNow: (FastingSession) -> Bool
    let onDelete: (FastingSession) -> Void

    @State private var startedAt: Date
    @State private var endedAt: Date
    @State private var goalHours: Int
    @State private var showOverlapError = false

    init(
        session: FastingSession,
        onSave: @escaping (FastingSession) -> Bool,
        onEndNow: @escaping (FastingSession) -> Bool,
        onDelete: @escaping (FastingSession) -> Void
    ) {
        self.session = session
        self.onSave = onSave
        self.onEndNow = onEndNow
        self.onDelete = onDelete
        _startedAt = State(initialValue: session.startedAt)
        _endedAt = State(initialValue: session.endedAt ?? .now)
        _goalHours = State(initialValue: min(168, max(1, session.goalMinutes / 60)))
    }

    var body: some View {
        NavigationStack {
            Form {
                Section("Fast") {
                    DatePicker("Started", selection: $startedAt)
                    if !session.isActive {
                        DatePicker("Ended", selection: $endedAt, in: startedAt...)
                    }
                    Stepper(value: $goalHours, in: 1...168) {
                        HStack {
                            Text("Goal")
                            Spacer()
                            Text("\(goalHours)")
                            Text("hours")
                                .foregroundStyle(.secondary)
                        }
                    }
                }
                .listRowBackground(AppColors.appCard)

                Section {
                    if session.isActive {
                        Button {
                            var updated = session
                            updated.startedAt = startedAt
                            updated.goalMinutes = goalHours * 60
                            if onEndNow(updated) {
                                dismiss()
                            } else {
                                showOverlapError = true
                            }
                        } label: {
                            Label("End Fast Now", systemImage: "stop.fill")
                                .frame(maxWidth: .infinity)
                        }
                    }
                    Button(role: .destructive) {
                        onDelete(session)
                        dismiss()
                    } label: {
                        Label(
                            session.isActive ? String(localized: "Cancel Fast") : String(localized: "Delete Fast"),
                            systemImage: "trash"
                        )
                            .frame(maxWidth: .infinity)
                    }
                }
                .listRowBackground(AppColors.appCard)
            }
            .scrollContentBackground(.hidden)
            .background(AppColors.appBackground)
            .navigationTitle(
                session.isActive ? String(localized: "Active Fast") : String(localized: "Edit Fast")
            )
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("Cancel") { dismiss() }
                }
                ToolbarItem(placement: .confirmationAction) {
                    Button("Save") {
                        var updated = session
                        updated.startedAt = startedAt
                        updated.endedAt = session.isActive ? nil : max(endedAt, startedAt)
                        updated.goalMinutes = goalHours * 60
                        if onSave(updated) {
                            dismiss()
                        } else {
                            showOverlapError = true
                        }
                    }
                }
            }
            .alert("Fast overlaps another session", isPresented: $showOverlapError) {
                Button("OK", role: .cancel) { }
            } message: {
                Text("Adjust the start or end time so fasting sessions do not overlap.")
            }
        }
    }
}
