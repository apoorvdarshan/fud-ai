import AVKit
import SwiftUI

struct MascotCafeInvite: View {
    let onWatched: () -> Void
    let finish: () -> Void
    nonisolated enum Page {
        case preview, video, community, tips, rating

        var ask: UpdateAsk? {
            switch self {
            case .community: .follow
            case .tips: .support
            case .preview, .video, .rating: nil
            }
        }
    }
    @State private var page: Page = .preview
    /// What other popups had already asked when this one opened.
    @State private var askedBefore = PostUpdatePrompts.asked()
    @Environment(\.openURL) private var openURL

    /// The pages after the video, without what was already asked. Rating always ends them.
    static func pagesAfterVideo(asked: Set<UpdateAsk>) -> [Page] {
        [Page.community, .tips, .rating].filter { !($0.ask.map(asked.contains) ?? false) }
    }

    /// The first page after the video, or the one after `current`.
    private func showNextPage(after current: Page? = nil) {
        let pages = Self.pagesAfterVideo(asked: askedBefore)
        let next = current.flatMap(pages.firstIndex(of:)).map { $0 + 1 } ?? 0
        guard pages.indices.contains(next) else { return }
        page = pages[next]
        if let ask = page.ask { PostUpdatePrompts.markAsked(ask) }
    }

    var body: some View {
        if page == .video, let url = Bundle.main.url(forResource: "mascot_cafe", withExtension: "mp4") {
            MascotCafeIntro(url: url) {
                onWatched()
                showNextPage()
            }
                .presentationDetents([.large])
        } else if page == .community || page == .tips || page == .rating {
            VStack(spacing: 12) {
                if page == .tips {
                    List { TipJarSettingsSection() }
                } else {
                    ScrollView {
                        VStack(spacing: 18) {
                            AppIconTile(page == .community ? "person.3.fill" : "star.fill", size: 56)
                            if page == .community {
                                Text("Community")
                                    .font(.system(.title2, design: .rounded, weight: .bold))
                                    .accessibilityAddTraits(.isHeader)
                                FollowLinksCard()
                            } else {
                                Button("Rate the App") { AppRating.rate(openURL: openURL) }
                                    .buttonStyle(AppPrimaryButtonStyle())
                            }
                        }
                        .padding(.horizontal, AppLayout.sideMargin)
                        .padding(.vertical, 24)
                    }
                }
                VStack(spacing: 4) {
                    if page != .rating {
                        Button("Continue") { showNextPage(after: page) }
                            .buttonStyle(AppPrimaryButtonStyle())
                    }
                    Button("Done", action: finish)
                        .buttonStyle(PopupQuietButtonStyle())
                }
                .padding(.horizontal, AppLayout.sideMargin)
            }
            .padding(.vertical, 12)
            .background(AppColors.appBackground.ignoresSafeArea())
            .presentationDetents([.medium, .large])
            .presentationDragIndicator(.visible)
        } else {
            ScrollView {
              VStack(spacing: 14) {
                Button { page = .video } label: {
                    Image("MascotCafePreview")
                        .resizable()
                        .scaledToFit()
                        .overlay(alignment: .bottomLeading) {
                            Label {
                                Text("Play video", tableName: "MascotCafe")
                            } icon: { Image(systemName: "play.fill") }
                                .font(.system(.headline, design: .rounded))
                                .padding(.horizontal, 14).padding(.vertical, 9)
                                .foregroundStyle(.white)
                                .background(.black.opacity(0.8), in: Capsule())
                                .padding(12)
                        }
                        .clipShape(RoundedRectangle(cornerRadius: AppLayout.cardCorner, style: .continuous))
                }
                .buttonStyle(.plain)
                .accessibilityLabel(Text("Play video", tableName: "MascotCafe"))
                Text("Meet the voice mascots", tableName: "MascotCafe")
                    .font(.system(.title2, design: .rounded, weight: .bold))
                    .multilineTextAlignment(.center)
                    .accessibilityAddTraits(.isHeader)
                Button("Not now", action: finish)
                    .buttonStyle(PopupQuietButtonStyle())
              }
              .frame(maxWidth: 390)
              .padding(AppLayout.sideMargin)
              .padding(.top, 8)
              .frame(maxWidth: .infinity)
            }
            .background(AppColors.appBackground.ignoresSafeArea())
            .presentationDetents([.height(355), .large])
            .presentationDragIndicator(.visible)
        }
    }
}

/// Where to follow Fud AI, as the pop-ups that ask for it show it.
struct FollowLinksCard: View {
    var body: some View {
        VStack(spacing: 0) {
            row(String(localized: "Follow on X"), systemImage: "at", url: FudAILinks.x)
            Divider().padding(.leading, 48)
            row(String(localized: "Follow on Instagram"), systemImage: "camera.fill", url: FudAILinks.instagram)
            Divider().padding(.leading, 48)
            row(String(localized: "Join Discord"), systemImage: "bubble.left.and.bubble.right.fill", url: FudAILinks.discord)
        }
        .padding(.vertical, 4)
        .padding(.horizontal, AppLayout.cardPadding)
        .appCard(padding: 0)
    }

    private func row(_ title: String, systemImage: String, url: URL) -> some View {
        Link(destination: url) {
            AppRow(systemImage: systemImage, title: title) {
                Image(systemName: "arrow.up.right")
                    .font(.system(.footnote, weight: .semibold))
                    .foregroundStyle(.tertiary)
                    .accessibilityHidden(true)
            }
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
    }
}

/// The plain button under a pop-up's main one.
struct PopupQuietButtonStyle: ButtonStyle {
    func makeBody(configuration: Configuration) -> some View {
        configuration.label
            .font(.system(.body, design: .rounded, weight: .semibold))
            .foregroundStyle(AppColors.calorie)
            .frame(maxWidth: .infinity, minHeight: 44)
            .contentShape(Rectangle())
            .opacity(configuration.isPressed ? 0.6 : 1)
    }
}

private struct MascotCafeIntro: View {
    let url: URL
    let finish: () -> Void
    @Environment(\.scenePhase) private var phase
    @State private var player: AVPlayer?

    var body: some View {
        VStack(alignment: .trailing) {
            Button("Skip", action: finish)
                .buttonStyle(.bordered)
                .tint(.white)
                .padding(.horizontal)
            if let player {
                VideoPlayer(player: player)
                    .onReceive(NotificationCenter.default.publisher(
                        for: .AVPlayerItemDidPlayToEndTime, object: player.currentItem
                    )) { _ in finish() }
                    .onReceive(NotificationCenter.default.publisher(
                        for: .AVPlayerItemFailedToPlayToEndTime, object: player.currentItem
                    )) { _ in finish() }
            } else {
                Spacer()
            }
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity)
        .background(Color.black.ignoresSafeArea())
        .onAppear {
            let introPlayer = AVPlayer(url: url)
            introPlayer.isMuted = false
            player = introPlayer
            if phase == .active { startPlayback() }
        }
        .onChange(of: phase) { _, phase in
            if phase == .active { startPlayback() } else { stopPlayback() }
        }
        .onDisappear { stopPlayback() }
    }

    private func startPlayback() {
        WhatsNewAudio.apply(.on)
        player?.play()
    }

    private func stopPlayback() {
        player?.pause()
        WhatsNewAudio.end()
    }
}
