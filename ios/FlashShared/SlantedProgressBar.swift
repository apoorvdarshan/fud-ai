import SwiftUI

/// Slanted segments in a row, like a loading bar. Shared by the app, its widgets and the Watch.
struct SlantedSegments: Shape {
    var count = 10
    var gap: CGFloat = 2.5
    /// Draw only the first segments (for whole-step fills like days of a week); nil draws all.
    var upTo: Int? = nil

    func path(in rect: CGRect) -> Path {
        var path = Path()
        guard count > 0 else { return path }
        let skew = rect.height * 0.45
        let width = (rect.width - skew - gap * CGFloat(count - 1)) / CGFloat(count)
        for index in 0..<min(upTo ?? count, count) {
            let x = rect.minX + CGFloat(index) * (width + gap)
            path.move(to: CGPoint(x: x + skew, y: rect.minY))
            path.addLine(to: CGPoint(x: x + skew + width, y: rect.minY))
            path.addLine(to: CGPoint(x: x + width, y: rect.maxY))
            path.addLine(to: CGPoint(x: x, y: rect.maxY))
            path.closeSubpath()
        }
        return path
    }
}

/// A progress bar of slanted segments, filled from the leading edge to `progress` (0–1).
/// With `wholeSegments` it fills only complete segments (`progress × count`, rounded down).
/// The caller animates `progress`; the bar has no accessibility element of its own.
struct SlantedProgressBar: View {
    let progress: Double
    let colors: [Color]
    var height: CGFloat = 9
    var count = 10
    var gap: CGFloat = 2.5
    var glows = true
    var wholeSegments = false
    /// The empty segments' color; a faint tint of the fill by default.
    var track: Color? = nil

    var body: some View {
        let tint = colors.first ?? .pink
        let fraction = CGFloat(min(max(progress, 0), 1))
        let fill = LinearGradient(colors: colors, startPoint: .leading, endPoint: .trailing)
        ZStack(alignment: .leading) {
            SlantedSegments(count: count, gap: gap).fill(track ?? tint.opacity(0.14))
            Group {
                if wholeSegments {
                    SlantedSegments(count: count, gap: gap, upTo: Int((fraction * CGFloat(count)).rounded(.down)))
                        .fill(fill)
                } else {
                    SlantedSegments(count: count, gap: gap)
                        .fill(fill)
                        .mask(alignment: .leading) {
                            GeometryReader { proxy in Rectangle().frame(width: proxy.size.width * fraction) }
                        }
                }
            }
            .shadow(color: tint.opacity(glows ? 0.35 : 0), radius: 3)
        }
        .frame(height: height)
        .accessibilityHidden(true)
    }
}
