import SwiftUI

/// Settings. Port of android/.../ui/settings/SettingsScreen.kt without the Android-only items
/// ("Delete permanently", "Skip confirmation dialogs", Trash/Restore: see docs/IOS_PARITY.md §8).
struct SettingsView: View {
    @Environment(AppContainer.self) private var container

    @State private var keptCount = 0
    @State private var confirmReset = false
    @State private var resetDone = false

    #if DEBUG
    @State private var seeding = false
    @State private var seedMessage: String?
    #endif

    var body: some View {
        @Bindable var settings = container.settings
        Form {
            Section {
                Toggle(isOn: $settings.haptics) {
                    SettingText(title: "Vibration (haptics)",
                                subtitle: "A small tick when a card crosses the line and when it flies off.")
                }
                .tint(Theme.violet)
                Toggle(isOn: $settings.includeVideos) {
                    SettingText(title: "Include videos", subtitle: "Off = the swipe stack shows photos only.")
                }
                .tint(Theme.violet)
            }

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

            Section {
                Button {
                    confirmReset = true
                } label: {
                    SettingText(
                        title: "Reset reviewed photos",
                        subtitle: resetDone
                            ? "Done. All kept photos will appear again."
                            : "All kept photos will appear again in the swipe stack."
                    )
                    .frame(maxWidth: .infinity, minHeight: 44, alignment: .leading)
                    .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
            }

            Section("Stats (all time)") {
                StatRow(label: "Reviewed", value: Format.count(keptCount + settings.statsDeleted + settings.statsMoved))
                StatRow(label: "Kept", value: Format.count(keptCount))
                StatRow(label: "Deleted", value: Format.count(settings.statsDeleted))
                StatRow(label: "Moved", value: Format.count(settings.statsMoved))
                StatRow(label: "Space freed", value: "≈ " + Format.size(settings.statsFreedBytes))
            }

            #if DEBUG
            Section {
                Button {
                    seed()
                } label: {
                    SettingText(title: "Seed 40 test photos", subtitle: seedSubtitle)
                        .opacity(seeding ? 0.5 : 1)
                        .frame(maxWidth: .infinity, minHeight: 44, alignment: .leading)
                        .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
                .disabled(seeding)

                Toggle(isOn: $settings.testMode) {
                    SettingText(title: "Test mode: only show SwipeSortTest album",
                                subtitle: "Keeps your real photos out of the app while testing.")
                }
                .tint(Theme.violet)
            } header: {
                Text("Testing (debug builds only)")
            }
            #endif

            Section("About") {
                Text("SwipeSort \(Self.version)\n\nPrivacy: SwipeSort works fully offline. It has no network code, no ads and no analytics. Your photos never leave your phone.")
                    .font(.callout)
                    .foregroundStyle(Theme.secondaryText)
                    .padding(.vertical, 4)
            }
        }
        .scrollContentBackground(.hidden)
        .background(Theme.background.ignoresSafeArea())
        .foregroundStyle(Theme.text)
        .navigationTitle("Settings")
        .navigationBarTitleDisplayMode(.inline)
        .onAppear { keptCount = container.queue.reviewedCount() }
        .alert("Reset reviewed photos?", isPresented: $confirmReset) {
            Button("Cancel", role: .cancel) {}
            Button("Reset", role: .destructive) {
                container.queue.clearReviewed()
                keptCount = 0
                resetDone = true
            }
        } message: {
            Text("Every photo you kept will be shown again in the swipe stack. No photo is changed or deleted, and photos marked to delete stay marked.")
        }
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

private struct SettingText: View {
    let title: String
    let subtitle: String

    var body: some View {
        VStack(alignment: .leading, spacing: 4) {
            Text(title)
            Text(subtitle)
                .font(.footnote)
                .foregroundStyle(Theme.secondaryText)
        }
    }
}

private struct StatRow: View {
    let label: String
    let value: String

    var body: some View {
        HStack {
            Text(label).foregroundStyle(Theme.secondaryText)
            Spacer()
            Text(value).bold().monospacedDigit()
        }
        .accessibilityElement(children: .combine)
    }
}
