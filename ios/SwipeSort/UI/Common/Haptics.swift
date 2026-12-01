import UIKit

/// Small vibrations (android: LocalHapticFeedback). Callers check the "haptics" setting first.
enum Haptics {
    private static let lightGenerator = UIImpactFeedbackGenerator(style: .light)
    private static let mediumGenerator = UIImpactFeedbackGenerator(style: .medium)

    /// A card crosses the keep/delete line.
    static func light() { lightGenerator.impactOccurred() }

    /// A card is committed, or touch-and-hold fired.
    static func medium() { mediumGenerator.impactOccurred() }
}
