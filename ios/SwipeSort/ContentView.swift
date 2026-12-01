import SwiftUI

/// Temporary start screen for milestone I0 (empty project). Replaced in I1.
struct ContentView: View {
    var body: some View {
        VStack(spacing: 12) {
            Image(systemName: "photo.stack")
                .font(.system(size: 64))
                .foregroundStyle(.tint)
            Text("SwipeSort")
                .font(.largeTitle.bold())
            Text("Clean your gallery one swipe at a time.")
                .foregroundStyle(.secondary)
        }
        .padding()
    }
}

#Preview {
    ContentView()
}
