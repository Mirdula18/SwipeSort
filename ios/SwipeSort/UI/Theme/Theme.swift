import SwiftUI
import UIKit

// Colours from docs/02_PRODUCT_SPEC.md §10 and android/.../ui/theme (see ios/SHARED_CONSTANTS.md).

extension UIColor {
    /// `UIColor(hex: 0x22C55E)`
    convenience init(hex: UInt32, alpha: CGFloat = 1) {
        self.init(
            red: CGFloat((hex >> 16) & 0xFF) / 255,
            green: CGFloat((hex >> 8) & 0xFF) / 255,
            blue: CGFloat(hex & 0xFF) / 255,
            alpha: alpha
        )
    }
}

extension Color {
    init(hex: UInt32, alpha: Double = 1) {
        self.init(uiColor: UIColor(hex: hex, alpha: alpha))
    }

    /// A colour that follows the phone's light/dark setting.
    init(light: UInt32, dark: UInt32) {
        self.init(uiColor: UIColor { traits in
            UIColor(hex: traits.userInterfaceStyle == .dark ? dark : light)
        })
    }
}

/// The app's colours. Dark values match the Android dark theme, light values the Android light theme.
enum Theme {
    // Action colours (same in light and dark).
    static let keep = Color(hex: 0x22C55E)
    static let delete = Color(hex: 0xEF4444)
    static let album = Color(hex: 0x3B82F6)
    static let violet = Color(hex: 0x7C3AED)

    /// Accent for text and icons: violet, a lighter violet in dark mode.
    static let accent = Color(light: 0x7C3AED, dark: 0xA78BFA)

    static let background = Color(light: 0xF7F6FB, dark: 0x0F0F14)
    static let surface = Color(light: 0xFFFFFF, dark: 0x1A1A22)
    static let surfaceHigh = Color(light: 0xE9E6F5, dark: 0x262631)
    static let text = Color(light: 0x17151F, dark: 0xECEAF2)
    static let secondaryText = Color(light: 0x55516A, dark: 0xB9B6C6)

    /// Photo cards always have a dark background (photos look best on it).
    static let cardBackground = Color(hex: 0x15151B)
    static let cardSecondaryText = Color(hex: 0xB9B6C6)
    static let cardCornerRadius: CGFloat = 24
}
