import SwiftUI

/// "You gave access to some photos only · Change" (same as the Android banner).
struct LimitedAccessBanner: View {
    let onChange: () -> Void

    var body: some View {
        Button(action: onChange) {
            HStack {
                Text("You gave access to some photos only")
                    .font(.subheadline)
                    .foregroundStyle(Theme.text)
                    .multilineTextAlignment(.leading)
                Spacer(minLength: 8)
                Text("Change")
                    .font(.subheadline.bold())
                    .foregroundStyle(Theme.accent)
            }
            .padding(.horizontal, 16)
            .padding(.vertical, 12)
            .frame(maxWidth: .infinity, minHeight: 48)
            .background(Theme.surfaceHigh, in: RoundedRectangle(cornerRadius: 12))
        }
        .buttonStyle(.plain)
        .accessibilityHint("Choose which photos SwipeSort can see")
    }
}
