import Foundation

/// One of the user's own albums (android/.../domain/Album.kt).
/// On iPhone an album is a list that points to photos; a photo can be in many albums.
nonisolated struct Album: Identifiable, Hashable, Sendable {
    /// PHAssetCollection.localIdentifier, or nil for a new album that is only created at Apply time.
    let albumId: String?
    let name: String
    /// Newest photo in the album (for the thumbnail). nil for a new, still empty album.
    let coverId: String?
    let count: Int

    /// Stable key for lists and for the "Recent" chips: the album id, or the name of a new album.
    var id: String { albumId ?? Self.newKey(name) }

    static func newKey(_ name: String) -> String { "new:" + name.lowercased() }
}

/// Rules for names of new albums (docs/02_PRODUCT_SPEC.md §4, same as Android AlbumNames).
nonisolated enum AlbumNames {
    static let maxLength = 40
    private static let forbidden = Set("/\\:*?\"<>|")

    /// The name as it will be stored: without spaces at the start or end.
    static func clean(_ raw: String) -> String {
        raw.trimmingCharacters(in: .whitespacesAndNewlines)
    }

    /// nil when the name is fine, otherwise a short message for the user.
    static func validate(_ raw: String) -> String? {
        let name = clean(raw)
        if name.isEmpty { return "Type a name" }
        if name.count > maxLength { return "Use \(maxLength) characters or fewer" }
        if name.hasPrefix(".") { return "The name can't start with a dot" }
        if name.contains(where: { forbidden.contains($0) || $0.unicodeScalars.contains { CharacterSet.controlCharacters.contains($0) } }) {
            return "These characters can't be used: / \\ : * ? \" < > |"
        }
        return nil
    }
}

/// The last few albums the user moved photos to ("Recent" chips in the album picker).
nonisolated enum RecentAlbums {
    static let max = 3

    /// Puts [key] first, removes its older duplicate, keeps at most [max].
    static func updated(_ current: [String], adding key: String) -> [String] {
        Array(([key] + current.filter { $0 != key }).prefix(max))
    }
}
