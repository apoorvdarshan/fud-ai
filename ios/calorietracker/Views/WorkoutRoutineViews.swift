import SwiftUI

/// Lists saved routines. Tapping one starts the selected day from it; rename
/// and delete live in each row's swipe actions and context menu.
struct WorkoutRoutinesSheet: View {
    @Environment(StrengthWorkoutStore.self) private var workoutStore
    let onApply: (StrengthWorkoutRoutine) -> Void
    let onClose: () -> Void

    @State private var renamingRoutine: StrengthWorkoutRoutine?
    @State private var renameText = ""
    @State private var pendingDeletion: StrengthWorkoutRoutine?

    private var isRenamePresented: Binding<Bool> {
        Binding(
            get: { renamingRoutine != nil },
            set: { if !$0 { renamingRoutine = nil } }
        )
    }

    private var isDeletePresented: Binding<Bool> {
        Binding(
            get: { pendingDeletion != nil },
            set: { if !$0 { pendingDeletion = nil } }
        )
    }

    var body: some View {
        NavigationStack {
            List {
                if workoutStore.routines.isEmpty {
                    AppEmptyState(
                        systemImage: "list.bullet.rectangle.portrait",
                        title: String(localized: "No Routines Yet"),
                        message: String(localized: "Log a workout, then choose Save as routine from the + menu.")
                    )
                    .listRowBackground(AppColors.appCard)
                } else {
                    Section {
                        ForEach(workoutStore.sortedRoutines) { routine in
                            Button {
                                onApply(routine)
                            } label: {
                                WorkoutRoutineRow(routine: routine)
                            }
                            .buttonStyle(.plain)
                            .listRowBackground(AppColors.appCard)
                            .swipeActions(edge: .trailing, allowsFullSwipe: false) {
                                Button {
                                    pendingDeletion = routine
                                } label: {
                                    Label("Delete", systemImage: "trash.fill")
                                }
                                .tint(Color(red: 0.58, green: 0.10, blue: 0.08))

                                Button {
                                    beginRename(routine)
                                } label: {
                                    Label("Rename", systemImage: "pencil")
                                }
                                .tint(Color.workoutAccent)
                            }
                            .contextMenu {
                                Button {
                                    beginRename(routine)
                                } label: {
                                    Label("Rename", systemImage: "pencil")
                                }
                                Button(role: .destructive) {
                                    pendingDeletion = routine
                                } label: {
                                    Label("Delete", systemImage: "trash")
                                }
                            }
                        }
                    } footer: {
                        Text("Adds the routine's exercises to the selected day. Sets you already logged stay as they are.")
                            .font(.system(.footnote, design: .rounded))
                            .foregroundStyle(.secondary)
                    }
                }
            }
            .scrollContentBackground(.hidden)
            .listStyle(.insetGrouped)
            .background(Color.workoutBackground)
            .navigationTitle("Routines")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .topBarTrailing) {
                    Button("Done", action: onClose)
                        .fontWeight(.semibold)
                        .tint(Color.workoutAccent)
                }
            }
            .alert("Rename Routine", isPresented: isRenamePresented, presenting: renamingRoutine) { routine in
                TextField("Routine name", text: $renameText)
                Button("Cancel", role: .cancel) { renamingRoutine = nil }
                Button("Save") {
                    workoutStore.renameRoutine(routine.id, to: renameText)
                    renamingRoutine = nil
                }
                .disabled(StrengthWorkoutRoutinePlanner.sanitizedName(renameText).isEmpty)
            }
            .alert("Delete Routine?", isPresented: isDeletePresented, presenting: pendingDeletion) { routine in
                Button("Cancel", role: .cancel) { pendingDeletion = nil }
                Button("Delete", role: .destructive) {
                    workoutStore.deleteRoutine(routine.id)
                    pendingDeletion = nil
                }
            } message: { _ in
                Text("Workouts you already logged are kept.")
            }
        }
    }

    private func beginRename(_ routine: StrengthWorkoutRoutine) {
        renameText = routine.name
        renamingRoutine = routine
    }
}

private struct WorkoutRoutineRow: View {
    let routine: StrengthWorkoutRoutine

    var body: some View {
        AppRow(
            systemImage: "list.bullet.rectangle.portrait",
            color: AppColors.energyBurn,
            title: routine.name,
            subtitle: routine.exerciseSummary
        ) {
            Image(systemName: "plus.circle.fill")
                .font(.system(size: 22, weight: .medium))
                .foregroundStyle(Color.workoutAccent)
                .accessibilityHidden(true)
        }
        .lineLimit(2)
        .contentShape(Rectangle())
        .accessibilityElement(children: .combine)
    }
}
