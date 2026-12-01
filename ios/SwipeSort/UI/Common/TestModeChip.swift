#if DEBUG
import SwiftUI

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
#endif
