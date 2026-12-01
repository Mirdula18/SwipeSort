import SwiftUI

/// Filters for the swipe stack. Every change is applied immediately.
/// Port of android/.../ui/filter/FilterSheet.kt.
struct FilterSheet: View {
    let filter: Filter
    let albums: [Album]
    let onChange: (Filter) -> Void
    let onOpenTimeline: () -> Void

    @State private var albumsOpen = false

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 0) {
                HStack {
                    Text("Filters").font(.title2.bold())
                    Spacer()
                    if filter.isActive {
                        Button("Clear all") { onChange(Filter()) }
                            .frame(minHeight: 44)
                    }
                }
                .padding(.top, 20)

                SectionTitle("Show")
                ChipRow {
                    Choice("Both", selected: filter.type == .both) { change { $0.type = .both } }
                    Choice("Photos", selected: filter.type == .photos) { change { $0.type = .photos } }
                    Choice("Videos", selected: filter.type == .videos) { change { $0.type = .videos } }
                }

                SectionTitle("Order")
                ChipRow {
                    Choice("Newest first", selected: filter.order == .newest) { change { $0.order = .newest } }
                    Choice("Oldest first", selected: filter.order == .oldest) { change { $0.order = .oldest } }
                    Choice("Random", selected: filter.order == .random) { change { $0.order = .random } }
                    Choice("Largest first", selected: filter.order == .largest) { change { $0.order = .largest } }
                }

                SectionTitle("Date")
                HStack(spacing: 8) {
                    Button(action: onOpenTimeline) {
                        Label(filter.month.map { Format.month($0.date(calendar: .current)) } ?? "Any date · open timeline",
                              systemImage: "calendar")
                            .padding(.horizontal, 14)
                            .frame(minHeight: 44)
                            .overlay(Capsule().stroke(Theme.secondaryText.opacity(0.5)))
                    }
                    .buttonStyle(.plain)
                    if filter.month != nil {
                        Button("Any date") { change { $0.month = nil } }
                            .frame(minHeight: 44)
                    }
                }

                SectionTitle("From album")
                Button {
                    albumsOpen.toggle()
                } label: {
                    HStack {
                        Text(filter.albumName ?? "All albums").lineLimit(1)
                        Spacer()
                        Image(systemName: albumsOpen ? "chevron.up" : "chevron.down")
                            .foregroundStyle(Theme.secondaryText)
                    }
                    .frame(minHeight: 52)
                    .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
                .accessibilityHint(albumsOpen ? "Hide albums" : "Show albums")

                if albumsOpen {
                    VStack(spacing: 0) {
                        AlbumChoice(name: "All albums", count: nil, selected: filter.albumId == nil) {
                            change { $0.albumId = nil; $0.albumName = nil }
                            albumsOpen = false
                        }
                        ForEach(albums) { album in
                            AlbumChoice(name: album.name, count: album.count, selected: filter.albumId == album.albumId) {
                                change { $0.albumId = album.albumId; $0.albumName = album.name }
                                albumsOpen = false
                            }
                        }
                    }
                }
            }
            .padding(.horizontal, 20)
            .padding(.bottom, 20)
        }
        .background(Theme.background.ignoresSafeArea())
        .foregroundStyle(Theme.text)
    }

    private func change(_ edit: (inout Filter) -> Void) {
        var newFilter = filter
        edit(&newFilter)
        onChange(newFilter)
    }
}

private struct SectionTitle: View {
    let text: String
    init(_ text: String) { self.text = text }

    var body: some View {
        Text(text)
            .font(.subheadline.weight(.semibold))
            .foregroundStyle(Theme.secondaryText)
            .padding(.top, 18)
            .padding(.bottom, 6)
            .accessibilityAddTraits(.isHeader)
    }
}

private struct ChipRow<Content: View>: View {
    @ViewBuilder let content: Content

    var body: some View {
        ScrollView(.horizontal, showsIndicators: false) {
            HStack(spacing: 8) { content }
        }
    }
}

private struct Choice: View {
    let label: String
    let selected: Bool
    let action: () -> Void

    init(_ label: String, selected: Bool, action: @escaping () -> Void) {
        self.label = label
        self.selected = selected
        self.action = action
    }

    var body: some View {
        Button(action: action) {
            HStack(spacing: 4) {
                if selected { Image(systemName: "checkmark").font(.footnote.bold()) }
                Text(label)
            }
            .font(.subheadline)
            .padding(.horizontal, 14)
            .frame(minHeight: 40)
            .foregroundStyle(selected ? Color.white : Theme.text)
            .background(selected ? Theme.violet : Theme.surfaceHigh, in: Capsule())
        }
        .buttonStyle(.plain)
        .accessibilityAddTraits(selected ? .isSelected : [])
    }
}

private struct AlbumChoice: View {
    let name: String
    let count: Int?
    let selected: Bool
    let action: () -> Void

    var body: some View {
        Button(action: action) {
            HStack {
                Text(name).lineLimit(1)
                Spacer()
                if let count {
                    Text(Format.count(count))
                        .foregroundStyle(Theme.secondaryText)
                        .monospacedDigit()
                }
                if selected {
                    Image(systemName: "checkmark").foregroundStyle(Theme.accent)
                }
            }
            .frame(minHeight: 48)
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .accessibilityAddTraits(selected ? .isSelected : [])
    }
}
