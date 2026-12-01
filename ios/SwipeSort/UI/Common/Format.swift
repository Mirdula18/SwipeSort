import Foundation

/// Text formatting shared by all screens (same formats as android/.../ui/common/Format.kt).
enum Format {
    private static let dateFormatter: DateFormatter = {
        let formatter = DateFormatter()
        formatter.dateFormat = "d MMM yyyy"
        return formatter
    }()

    private static let monthFormatter: DateFormatter = {
        let formatter = DateFormatter()
        formatter.dateFormat = "MMMM yyyy"
        return formatter
    }()

    private static let countFormatter: NumberFormatter = {
        let formatter = NumberFormatter()
        formatter.numberStyle = .decimal
        return formatter
    }()

    /// "12 Mar 2024"
    static func date(_ date: Date) -> String { dateFormatter.string(from: date) }

    /// "March 2024"
    static func month(_ date: Date) -> String { monthFormatter.string(from: date) }

    /// "1,284"
    static func count(_ count: Int) -> String {
        countFormatter.string(from: NSNumber(value: count)) ?? String(count)
    }

    /// "1 photo" / "1,284 photos"
    static func photos(_ n: Int) -> String {
        "\(count(n)) \(n == 1 ? "photo" : "photos")"
    }

    /// "3.2 MB"
    static func size(_ bytes: Int64) -> String {
        ByteCountFormatter.string(fromByteCount: bytes, countStyle: .file)
    }

    /// "1:05" or "1:02:05"
    static func duration(_ seconds: TimeInterval) -> String {
        let total = Int(seconds.rounded(.down))
        let h = total / 3600
        let m = (total % 3600) / 60
        let s = total % 60
        return h > 0
            ? String(format: "%d:%02d:%02d", h, m, s)
            : String(format: "%d:%02d", m, s)
    }
}
