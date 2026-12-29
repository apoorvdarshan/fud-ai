import SwiftUI
import PhotosUI

struct MealPhotoCaptureState: Equatable {
    var progressiveMeal = false

    mutating func updatePhotoCount(_ count: Int) {
        if count < 2 {
            progressiveMeal = false
        }
    }
}

// MARK: - Multi-photo Capture Review
struct MultiPhotoCaptureSheet: View {
    @Binding var images: [UIImage]
    let isImportingPhotos: Bool
    var photoLimit: Int = AIProvider.defaultMealPhotoLimit
    /// Hosted AI sets `photoLimit`: the note names it instead of the user's own setup (#801).
    /// It shows only below the usual ten, so only on the free scans' three.
    var photoLimitIsHosted = false
    @Binding var selectedPhotoItems: [PhotosPickerItem]
    @Binding var description: String
    let onAddPhoto: () -> Void
    let onRemove: (Int) -> Void
    let onAnalyze: (Bool) -> Void
    let onCancel: () -> Void
    @State private var showAdditionalPhotoPicker = false
    @Binding var captureState: MealPhotoCaptureState
    @State private var showProgressiveInfo = false
    @State private var dictation = NoteDictation()

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: AppLayout.cardSpacing) {
                    Group {
                        if photoLimit == AIProvider.defaultMealPhotoLimit {
                            Text("\(images.count) of 10 photos")
                                .font(.system(.subheadline, design: .rounded, weight: .semibold))
                                .foregroundStyle(.secondary)
                        } else {
                            Text("\(images.count) of \(photoLimit) photos")
                                .font(.system(.subheadline, design: .rounded, weight: .semibold))
                                .foregroundStyle(.secondary)
                            Group {
                                if photoLimitIsHosted {
                                    Text("Hosted AI accepts up to \(photoLimit) photos per request.")
                                } else {
                                    Text("Your AI setup accepts up to \(photoLimit) photos per request.")
                                }
                            }
                            .font(.system(.footnote, design: .rounded))
                            .foregroundStyle(.secondary)
                        }
                    }
                    .padding(.horizontal, AppLayout.cardPadding)

                    ScrollView(.horizontal, showsIndicators: false) {
                        LazyHStack(spacing: 12) {
                            ForEach(Array(images.enumerated()), id: \.offset) { index, image in
                                Image(uiImage: image)
                                    .resizable()
                                    .scaledToFill()
                                    .frame(width: 240, height: 260)
                                    .clipShape(RoundedRectangle(cornerRadius: AppLayout.cardCorner, style: .continuous))
                                    .overlay(alignment: .topTrailing) {
                                        Button {
                                            onRemove(index)
                                        } label: {
                                            Image(systemName: "xmark")
                                                .font(.caption.weight(.bold))
                                                .foregroundStyle(.white)
                                                .frame(width: 32, height: 32)
                                                .background(.black.opacity(0.6), in: Circle())
                                                .frame(width: 44, height: 44)
                                        }
                                        .padding(4)
                                    }
                                    .overlay(alignment: .bottomLeading) {
                                        Text("Photo \(index + 1)")
                                            .font(.caption.weight(.semibold))
                                            .foregroundStyle(.white)
                                            .padding(.horizontal, 10)
                                            .padding(.vertical, 6)
                                            .background(.black.opacity(0.55), in: Capsule())
                                            .padding(10)
                                    }
                            }
                        }
                        .scrollTargetLayout()
                    }
                    .scrollTargetBehavior(.viewAligned)

                    if images.count < photoLimit {
                        Button {
                            if isImportingPhotos {
                                showAdditionalPhotoPicker = true
                            } else {
                                onAddPhoto()
                            }
                        } label: {
                            Label(
                                isImportingPhotos ? "Add Photos" : "Add Photo",
                                systemImage: isImportingPhotos ? "photo.on.rectangle" : "camera.fill"
                            )
                        }
                        .buttonStyle(AppSecondaryButtonStyle())
                    }

                    HStack(spacing: 12) {
                        VStack(alignment: .leading, spacing: 5) {
                            HStack(spacing: 6) {
                                Text("Progressive Meal")
                                    .font(.system(.body, design: .rounded, weight: .semibold))
                                Button {
                                    showProgressiveInfo = true
                                } label: {
                                    Image(systemName: "info.circle")
                                        .foregroundStyle(.secondary)
                                }
                                .buttonStyle(.plain)
                                .accessibilityLabel("How Progressive Meal works")
                            }
                            Text("Photo 1 → 2 → 3 follows each ingredient added to the same plate. Visible scale differences become ingredient weights.")
                                .font(.system(.footnote, design: .rounded))
                                .foregroundStyle(.secondary)
                                .fixedSize(horizontal: false, vertical: true)
                        }
                        Spacer(minLength: 8)
                        Toggle("", isOn: $captureState.progressiveMeal)
                            .labelsHidden()
                            .tint(AppColors.calorie)
                            .disabled(images.count < 2)
                    }
                    .appCard()

                    VStack(alignment: .leading, spacing: 8) {
                        AppSectionTitle(String(localized: "Note for food analysis (optional)"))
                            .padding(.horizontal, AppLayout.cardPadding)
                        VStack(alignment: .leading, spacing: 4) {
                            TextField(
                                "e.g. chicken is 180g, rice is 220g, use half the sauce",
                                text: $description,
                                axis: .vertical
                            )
                            .lineLimit(3...6)
                            .font(.system(.body, design: .rounded))
                            .disabled(dictation.isActive)
                            NoteDictationBar(dictation: dictation, text: $description)
                        }
                        .appCard()
                    }
                }
                .padding()
            }
            .background(AppColors.appBackground)
            .navigationTitle("Meal Photos")
            .navigationBarTitleDisplayMode(.inline)
            .photosPicker(
                isPresented: $showAdditionalPhotoPicker,
                selection: $selectedPhotoItems,
                maxSelectionCount: max(1, photoLimit - images.count),
                selectionBehavior: .ordered,
                matching: .images
            )
            .toolbar {
                ToolbarItem(placement: .topBarLeading) {
                    Button("Cancel", action: onCancel)
                }
                ToolbarItem(placement: .topBarTrailing) {
                    FoodMainActionButton("Analyze") { onAnalyze(captureState.progressiveMeal && images.count > 1) }
                        // A hosted set over the limit stays here until photos are removed; the
                        // count and the hosted note above say why (#801).
                        .disabled(!AIProviderSettings.canAnalyzeMealPhotos(
                            count: images.count,
                            limit: photoLimit,
                            limitIsHosted: photoLimitIsHosted
                        ) || dictation.isActive)
                }
            }
            .onChange(of: images.count) { _, count in
                captureState.updatePhotoCount(count)
            }
            .alert("How Progressive Meal works", isPresented: $showProgressiveInfo) {
                Button("Done", role: .cancel) {}
            } message: {
                Text("Use this when every photo shows the same plate after another ingredient is added. Keep the photos in order and make the scale display visible. Fud AI uses the difference between consecutive scale totals to estimate each new ingredient. Leave this off when the photos are only different angles of the same meal.")
            }
        }
        .onDisappear { dictation.discard() }
    }
}

// MARK: - Context Description Sheet
struct ContextDescriptionSheet: View {
    let image: UIImage?
    @Binding var description: String
    let onAnalyze: () -> Void
    let onCancel: () -> Void

    @FocusState private var isFocused: Bool
    @State private var showError = false
    @State private var errorMessage = ""
    @State private var dictation = NoteDictation()

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(spacing: 20) {
                    if let image {
                        Image(uiImage: image)
                            .resizable()
                            .scaledToFit()
                            .frame(maxHeight: 240)
                            .clipShape(RoundedRectangle(cornerRadius: AppLayout.cardCorner, style: .continuous))
                    }

                    VStack(alignment: .leading, spacing: 8) {
                        AppSectionTitle(String(localized: "Note for food analysis (optional)"))
                            .padding(.horizontal, AppLayout.cardPadding)

                        VStack(alignment: .leading, spacing: 4) {
                            ZStack(alignment: .topLeading) {
                                if description.isEmpty {
                                    Text("e.g. \"This is a half portion\" or \"Cooked in olive oil\"")
                                        .foregroundStyle(.secondary)
                                        .allowsHitTesting(false)
                                }
                                TextField("", text: $description, axis: .vertical)
                                    .lineLimit(3...6)
                                    .textFieldStyle(.plain)
                                    .focused($isFocused)
                                    .disabled(dictation.isActive)
                            }
                            .font(.system(.body, design: .rounded))
                            NoteDictationBar(dictation: dictation, text: $description)
                        }
                        .appCard()
                    }

                }
                .padding()
            }
            .background(AppColors.appBackground)
            .navigationTitle("Add Description")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .topBarLeading) {
                    Button("Cancel", action: onCancel)
                }
                ToolbarItem(placement: .topBarTrailing) {
                    FoodMainActionButton("Analyze", action: onAnalyze)
                        .disabled(dictation.isActive)
                }
            }
            .onAppear { isFocused = true }
            .alert("Error", isPresented: $showError) {
                Button("OK") { }
            } message: {
                Text(errorMessage)
            }
        }
        .onDisappear { dictation.discard() }
    }
}
