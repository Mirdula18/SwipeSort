import SwiftUI

/// One photo card: the whole photo (aspect-fit) on a dark background, plus date / size / album.
/// Port of android/.../ui/swipe/SwipeCard.kt.
struct SwipeCard: View {
    let item: MediaItem
    let sizeBytes: Int64?
    /// Top card only: -1 = dragged left to the delete line, +1 = dragged right to the keep line.
    let dragProgress: Double?

    @Environment(AppContainer.self) private var container
    @State private var albumName: String?
    @State private var albumLoaded = false

    var body: some View {
        VStack(spacing: 0) {
            ZStack {
                AssetImageView(id: item.id)
                if item.isVideo {
                    VideoBadge(duration: item.duration)
                        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .bottomLeading)
                        .padding(12)
                }
                if let dragProgress {
                    Stamp(text: "KEEP", color: Theme.keep, angle: -14)
                        .opacity(min(1, max(0, dragProgress)))
                        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topLeading)
                        .padding(24)
                    Stamp(text: "DELETE", color: Theme.delete, angle: 14)
                        .opacity(min(1, max(0, -dragProgress)))
                        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .topTrailing)
                        .padding(24)
                }
            }
            .frame(maxWidth: .infinity, maxHeight: .infinity)

            VStack(alignment: .leading, spacing: 2) {
                Text(infoLine)
                    .font(.body)
                    .foregroundStyle(.white)
                Text(albumLoaded ? (albumName ?? "No album") : " ")
                    .font(.subheadline)
                    .foregroundStyle(Theme.cardSecondaryText)
                    .lineLimit(1)
            }
            .frame(maxWidth: .infinity, alignment: .leading)
            .padding(.horizontal, 16)
            .padding(.vertical, 12)
        }
        .background(Theme.cardBackground)
        .clipShape(RoundedRectangle(cornerRadius: Theme.cardCornerRadius, style: .continuous))
        .shadow(color: .black.opacity(0.35), radius: 8, y: 4)
        .accessibilityElement(children: .ignore)
        .accessibilityLabel(accessibilityText)
        .task(id: item.id) {
            albumName = await container.media.albumName(for: item.id)
            albumLoaded = true
        }
    }

    /// "12 Mar 2024 · ≈ 3.2 MB" (no size when it can't be read).
    private var infoLine: String {
        guard let sizeBytes else { return Format.date(item.date) }
        return "\(Format.date(item.date)) · ≈ \(Format.size(sizeBytes))"
    }

    private var accessibilityText: String {
        var parts = [item.isVideo ? "Video, \(Format.duration(item.duration))" : "Photo", Format.date(item.date)]
        if let sizeBytes { parts.append("about \(Format.size(sizeBytes))") }
        if albumLoaded { parts.append(albumName.map { "album \($0)" } ?? "no album") }
        return parts.joined(separator: ", ")
    }
}

private struct VideoBadge: View {
    let duration: TimeInterval

    var body: some View {
        HStack(spacing: 4) {
            Image(systemName: "play.fill")
                .font(.system(size: 13, weight: .bold))
            Text(Format.duration(duration))
                .font(.subheadline.weight(.semibold).monospacedDigit())
        }
        .foregroundStyle(.white)
        .padding(.horizontal, 10)
        .padding(.vertical, 4)
        .background(Color(hex: 0x000000, alpha: 0.6), in: Capsule())
    }
}

private struct Stamp: View {
    let text: String
    let color: Color
    let angle: Double

    var body: some View {
        Text(text)
            .font(.system(size: 34, weight: .black))
            .foregroundStyle(color)
            .padding(.horizontal, 14)
            .padding(.vertical, 4)
            .background(Color(hex: 0x000000, alpha: 0.4), in: RoundedRectangle(cornerRadius: 10))
            .overlay(RoundedRectangle(cornerRadius: 10).stroke(color, lineWidth: 4))
            .rotationEffect(.degrees(angle))
            .accessibilityHidden(true)
    }
}
