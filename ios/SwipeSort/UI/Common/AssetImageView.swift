import Photos
import SwiftUI

/// Shows one photo (or a video's first frame) from the library at the size it is drawn.
/// Local copy first; a small spinner while Photos downloads the full image from iCloud.
struct AssetImageView: View {
    let id: String
    var contentMode: ContentMode = .fit
    /// Load the image this many times sharper than its size on screen (the viewer uses 3 for zooming).
    var detail: CGFloat = 1

    @Environment(AppContainer.self) private var container
    @Environment(\.displayScale) private var displayScale
    @State private var state: ImageState = .loading

    var body: some View {
        GeometryReader { geometry in
            content
                .frame(width: geometry.size.width, height: geometry.size.height)
                .task(id: LoadKey(id: id, size: geometry.size)) {
                    await load(size: geometry.size)
                }
        }
    }

    @ViewBuilder
    private var content: some View {
        switch state {
        case .loading:
            ProgressView().tint(.white)
        case .image(let image, let downloading):
            Image(uiImage: image)
                .resizable()
                .aspectRatio(contentMode: contentMode)
                .overlay(alignment: .topTrailing) {
                    if downloading {
                        ProgressView()
                            .tint(.white)
                            .padding(8)
                            .background(.black.opacity(0.45), in: Circle())
                            .padding(10)
                            .accessibilityLabel("Downloading from iCloud")
                    }
                }
        case .failed:
            // Corrupt or missing image: a placeholder (the card can still be swiped).
            Image(systemName: "photo.badge.exclamationmark")
                .font(.system(size: 48))
                .foregroundStyle(Theme.cardSecondaryText)
                .accessibilityLabel("This photo can't be shown")
        }
    }

    private func load(size: CGSize) async {
        guard size.width > 0, size.height > 0 else { return }
        state = .loading
        let pixels = CGSize(width: size.width * displayScale * detail, height: size.height * displayScale * detail)
        let stream = container.images.images(
            for: id,
            targetSize: pixels,
            contentMode: contentMode == .fit ? .aspectFit : .aspectFill
        )
        for await update in stream {
            state = update
        }
    }

    private struct LoadKey: Equatable {
        let id: String
        let size: CGSize
    }
}
