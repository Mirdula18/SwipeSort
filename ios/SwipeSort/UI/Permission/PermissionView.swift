import SwiftUI

/// Welcome screen (first launch) and "no access" screen. Texts from android/.../ui/permission/PermissionScreen.kt.
struct PermissionView: View {
    /// True when the user already said no (iOS won't show its popup again).
    let denied: Bool
    let onAllow: () -> Void
    let onOpenSettings: () -> Void

    var body: some View {
        ScrollView {
            VStack(spacing: 0) {
                Image(systemName: denied ? "lock.fill" : "photo.on.rectangle.angled")
                    .font(.system(size: 64))
                    .foregroundStyle(Theme.accent)
                    .accessibilityHidden(true)
                    .padding(.bottom, 20)

                Text(denied ? "SwipeSort can't see your photos" : "SwipeSort")
                    .font(.largeTitle.bold())
                    .multilineTextAlignment(.center)
                    .padding(.bottom, 12)

                Text(denied
                     ? "SwipeSort shows your photos one at a time so you can keep, delete or file them. Without access to your photos it has nothing to show.\n\nOpen Settings, tap Photos, then choose \"Full Access\"."
                     : "Clean your gallery one swipe at a time.")
                    .font(.body)
                    .foregroundStyle(Theme.secondaryText)
                    .multilineTextAlignment(.center)

                if !denied {
                    VStack(alignment: .leading, spacing: 16) {
                        LegendRow(symbol: "arrow.right", color: Theme.keep, text: "Swipe right to keep")
                        LegendRow(symbol: "arrow.left", color: Theme.delete, text: "Swipe left to delete")
                        LegendRow(symbol: "folder.fill", color: Theme.album, text: "Touch and hold to move to an album")
                    }
                    .padding(.top, 28)
                }

                Text("Nothing is deleted until you confirm.\nYour photos never leave your phone.")
                    .font(.callout)
                    .foregroundStyle(Theme.secondaryText)
                    .multilineTextAlignment(.center)
                    .padding(.top, 28)

                Text("If iCloud Photos is on, deleting a photo removes it from all your Apple devices. It stays in Recently Deleted for about 30 days.")
                    .font(.footnote)
                    .foregroundStyle(Theme.secondaryText)
                    .multilineTextAlignment(.center)
                    .padding(.top, 12)

                Button(action: denied ? onOpenSettings : onAllow) {
                    Text(denied ? "Open Settings" : "Allow access to photos")
                        .font(.headline)
                        .foregroundStyle(.white)
                        .frame(maxWidth: .infinity, minHeight: 52)
                }
                .buttonStyle(.borderedProminent)
                .tint(Theme.violet)
                .padding(.top, 28)
            }
            .padding(.horizontal, 28)
            .padding(.vertical, 24)
            .frame(maxWidth: 520)
            .frame(maxWidth: .infinity)
        }
        .scrollBounceBehavior(.basedOnSize)
        .defaultScrollAnchor(.center)
        .background(Theme.background.ignoresSafeArea())
        .foregroundStyle(Theme.text)
    }
}

private struct LegendRow: View {
    let symbol: String
    let color: Color
    let text: String

    var body: some View {
        HStack(spacing: 16) {
            Image(systemName: symbol)
                .font(.title2.weight(.semibold))
                .foregroundStyle(color)
                .frame(width: 32)
                .accessibilityHidden(true)
            Text(text)
                .font(.body)
        }
    }
}

#Preview("Welcome") {
    PermissionView(denied: false, onAllow: {}, onOpenSettings: {})
}

#Preview("Denied") {
    PermissionView(denied: true, onAllow: {}, onOpenSettings: {})
}
