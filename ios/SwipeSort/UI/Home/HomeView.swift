import Observation
import SwiftUI

/// Temporary start screen for milestone I1: "N photos found" + the newest photo.
/// Replaced by the swipe stack in I2.
@Observable
final class HomeViewModel {
    private(set) var loading = true
    private(set) var items: [MediaItem] = []

    @ObservationIgnored private let container: AppContainer

    init(container: AppContainer) {
        self.container = container
    }

    func reload() async {
        let hidden = container.queue.hiddenIds()
        items = await container.media.loadUnreviewed(hidden: hidden)
        loading = false
    }
}

struct HomeView: View {
    let limited: Bool
    let accessVersion: Int

    @State private var model: HomeViewModel
    private let container: AppContainer

    init(container: AppContainer, limited: Bool, accessVersion: Int) {
        self.container = container
        self.limited = limited
        self.accessVersion = accessVersion
        _model = State(initialValue: HomeViewModel(container: container))
    }

    var body: some View {
        VStack(spacing: 12) {
            if limited {
                LimitedAccessBanner {
                    MediaPermissions.presentLimitedPicker { container.media.broadcast() }
                }
            }
            #if DEBUG
            if container.settings.testMode {
                TestModeChip()
            }
            #endif

            if model.loading {
                Spacer()
                ProgressView()
                Spacer()
            } else if let first = model.items.first {
                Text("\(Format.count(model.items.count)) \(model.items.count == 1 ? "photo" : "photos") found")
                    .font(.title2.bold())
                PhotoPreviewCard(item: first)
                    .padding(.bottom, 32)
            } else {
                Spacer()
                Text(emptyText)
                    .font(.body)
                    .foregroundStyle(Theme.secondaryText)
                    .multilineTextAlignment(.center)
                    .padding(24)
                Spacer()
            }
        }
        .padding(.horizontal, 16)
        .frame(maxWidth: .infinity, maxHeight: .infinity)
        .background(Theme.background.ignoresSafeArea())
        .foregroundStyle(Theme.text)
        .toolbar {
            ToolbarItem(placement: .topBarLeading) {
                NavigationLink {
                    SettingsView()
                } label: {
                    Image(systemName: "gearshape")
                }
                .accessibilityLabel("Settings")
            }
        }
        .navigationBarTitleDisplayMode(.inline)
        // Read again when access or Test mode changes...
        .task(id: ReloadKey(accessVersion: accessVersion, testMode: container.settings.testMode)) {
            await model.reload()
        }
        // ...and whenever the library changes outside the app.
        .task {
            for await _ in container.media.changes() {
                await model.reload()
            }
        }
    }

    private var emptyText: String {
        #if DEBUG
        if container.settings.testMode {
            return "No photos in the album \"SwipeSortTest\" yet.\n\nOpen Settings (top left) and tap \"Seed 40 test photos\", or turn Test mode off."
        }
        #endif
        return "No photos found.\n\nTake a few photos with the camera, then come back."
    }

    private struct ReloadKey: Equatable {
        let accessVersion: Int
        let testMode: Bool
    }
}

/// The newest photo on a card (preview of the I2 swipe card).
private struct PhotoPreviewCard: View {
    let item: MediaItem

    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            AssetImageView(id: item.id)
                .frame(maxWidth: .infinity, maxHeight: .infinity)
            VStack(alignment: .leading, spacing: 2) {
                Text(Format.date(item.date))
                    .font(.body)
                    .foregroundStyle(.white)
                Text(item.isVideo ? "Video · \(Format.duration(item.duration))" : "Photo")
                    .font(.subheadline)
                    .foregroundStyle(Theme.cardSecondaryText)
            }
            .padding(.horizontal, 16)
            .padding(.vertical, 12)
        }
        .background(Theme.cardBackground)
        .clipShape(RoundedRectangle(cornerRadius: Theme.cardCornerRadius))
        .shadow(color: .black.opacity(0.3), radius: 8, y: 4)
        .accessibilityElement(children: .combine)
        .accessibilityLabel("Newest \(item.isVideo ? "video" : "photo"), \(Format.date(item.date))")
    }
}

/// Shown at the top while Test mode is on (debug builds only).
struct TestModeChip: View {
    var body: some View {
        Label("Test mode: only the SwipeSortTest album", systemImage: "testtube.2")
            .font(.caption.bold())
            .padding(.horizontal, 12)
            .padding(.vertical, 6)
            .background(Color.orange.opacity(0.25), in: Capsule())
            .foregroundStyle(Color.orange)
    }
}
