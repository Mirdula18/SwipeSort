import SwiftUI

/// Settings. I1 only has the debug tools and About; the rest arrives in I4/I5
/// (see android/.../ui/settings/SettingsScreen.kt).
struct SettingsView: View {
    @Environment(AppContainer.self) private var container

    #if DEBUG
    @State private var seeding = false
    @State private var seedMessage: String?
    #endif

    var body: some View {
        @Bindable var settings = container.settings
        Form {
            #if DEBUG
            Section {
                Button {
                    seed()
                } label: {
                    VStack(alignment: .leading, spacing: 4) {
                        Text("Seed 40 test photos")
                            .foregroundStyle(seeding ? Theme.secondaryText : Theme.text)
                        Text(seedSubtitle)
                            .font(.footnote)
                            .foregroundStyle(Theme.secondaryText)
                    }
                    .frame(maxWidth: .infinity, minHeight: 44, alignment: .leading)
                    .contentShape(Rectangle())
                }
                .disabled(seeding)

                Toggle(isOn: $settings.testMode) {
                    VStack(alignment: .leading, spacing: 4) {
                        Text("Test mode: only show SwipeSortTest album")
                        Text("Keeps your real photos out of the app while testing.")
                            .font(.footnote)
                            .foregroundStyle(Theme.secondaryText)
                    }
                }
                .tint(Theme.violet)
            } header: {
                Text("Testing (debug builds only)")
            }
            #endif

            Section("Deleted photos") {
                Label {
                    Text("Photos you delete with SwipeSort go to Photos → Albums → Recently Deleted. They stay there for about 30 days, and you can recover them there. If iCloud Photos is on, this applies on all your Apple devices.")
                        .font(.callout)
                        .foregroundStyle(Theme.secondaryText)
                } icon: {
                    Image(systemName: "trash")
                        .foregroundStyle(Theme.accent)
                }
                .padding(.vertical, 4)
            }

            Section("About") {
                Text("SwipeSort \(Self.version)\n\nPrivacy: SwipeSort works fully offline. It has no network code, no ads and no analytics. Your photos never leave your phone.")
                    .font(.callout)
                    .foregroundStyle(Theme.secondaryText)
                    .padding(.vertical, 4)
            }
        }
        .scrollContentBackground(.hidden)
        .background(Theme.background.ignoresSafeArea())
        .navigationTitle("Settings")
        .navigationBarTitleDisplayMode(.inline)
    }

    private static var version: String {
        Bundle.main.object(forInfoDictionaryKey: "CFBundleShortVersionString") as? String ?? ""
    }

    #if DEBUG
    private var seedSubtitle: String {
        if seeding { return "Creating test photos…" }
        if let seedMessage { return seedMessage }
        return "Debug only. Adds 40 coloured, numbered pictures (dated over the last months) to the album \"SwipeSortTest\"."
    }

    private func seed() {
        seeding = true
        Task {
            let added = await SeedTestPhotos.seed(count: 40)
            seedMessage = added > 0
                ? "Added \(added) test photos to the album \"SwipeSortTest\"."
                : "Could not add test photos. Check that SwipeSort has access to your photos."
            seeding = false
            container.media.broadcast()
        }
    }
    #endif
}
