import AVKit
import SwiftUI

/// Full-screen viewer: photos can be pinched to zoom (up to 5×, double-tap 2.5×), videos play with
/// controls. Port of android/.../ui/viewer/ViewerScreen.kt.
struct ViewerView: View {
    let item: MediaItem

    @Environment(\.dismiss) private var dismiss

    var body: some View {
        ZStack(alignment: .topLeading) {
            Color.black.ignoresSafeArea()
            if item.isVideo {
                VideoView(id: item.id)
            } else {
                ZoomableImage(id: item.id)
            }
            Button {
                dismiss()
            } label: {
                Image(systemName: "xmark")
                    .font(.system(size: 17, weight: .bold))
                    .foregroundStyle(.white)
                    .frame(width: 44, height: 44)
                    .background(Color(hex: 0x000000, alpha: 0.6), in: Circle())
            }
            .padding(12)
            .accessibilityLabel("Close")
        }
        .statusBarHidden()
    }
}

private struct ZoomableImage: View {
    let id: String

    static let maxZoom: CGFloat = 5
    static let doubleTapZoom: CGFloat = 2.5

    @State private var scale: CGFloat = 1
    @State private var baseScale: CGFloat = 1
    @State private var offset: CGSize = .zero
    @State private var baseOffset: CGSize = .zero

    var body: some View {
        GeometryReader { geometry in
            AssetImageView(id: id, contentMode: .fit, detail: 3)
                .scaleEffect(scale)
                .offset(offset)
                .frame(width: geometry.size.width, height: geometry.size.height)
                .contentShape(Rectangle())
                .gesture(
                    MagnifyGesture()
                        .onChanged { value in
                            scale = min(Self.maxZoom, max(1, baseScale * value.magnification))
                        }
                        .onEnded { _ in
                            baseScale = scale
                            if scale == 1 { resetOffset() }
                            clampOffset(in: geometry.size)
                        }
                        .simultaneously(with:
                            DragGesture()
                                .onChanged { value in
                                    guard scale > 1 else { return }
                                    offset = CGSize(width: baseOffset.width + value.translation.width,
                                                    height: baseOffset.height + value.translation.height)
                                }
                                .onEnded { _ in
                                    clampOffset(in: geometry.size)
                                    baseOffset = offset
                                }
                        )
                )
                .onTapGesture(count: 2) {
                    withAnimation(.spring(response: 0.3, dampingFraction: 0.85)) {
                        if scale > 1 {
                            scale = 1
                            baseScale = 1
                            resetOffset()
                        } else {
                            scale = Self.doubleTapZoom
                            baseScale = Self.doubleTapZoom
                        }
                    }
                }
                .accessibilityLabel("Photo. Pinch or double-tap to zoom.")
        }
    }

    private func resetOffset() {
        offset = .zero
        baseOffset = .zero
    }

    /// Don't let the photo be dragged completely off the screen.
    private func clampOffset(in size: CGSize) {
        let maxX = size.width * (scale - 1) / 2
        let maxY = size.height * (scale - 1) / 2
        withAnimation(.easeOut(duration: 0.2)) {
            offset = CGSize(width: min(maxX, max(-maxX, offset.width)),
                            height: min(maxY, max(-maxY, offset.height)))
        }
        baseOffset = offset
    }
}

private struct VideoView: View {
    let id: String

    @Environment(AppContainer.self) private var container
    @Environment(\.scenePhase) private var scenePhase
    @State private var player: AVPlayer?
    @State private var failed = false

    var body: some View {
        Group {
            if let player {
                VideoPlayer(player: player)
                    .onAppear { player.play() }
            } else if failed {
                Text("This video can't be played.")
                    .foregroundStyle(.white)
                    .frame(maxWidth: .infinity, maxHeight: .infinity)
            } else {
                ProgressView().tint(.white)
                    .frame(maxWidth: .infinity, maxHeight: .infinity)
            }
        }
        .task {
            if let item = await container.images.playerItem(for: id) {
                player = AVPlayer(playerItem: item)
            } else {
                failed = true
            }
        }
        // Pause when the app goes to the background; stop when the viewer closes.
        .onChange(of: scenePhase) { _, phase in
            if phase != .active { player?.pause() }
        }
        .onDisappear { player?.pause() }
    }
}
