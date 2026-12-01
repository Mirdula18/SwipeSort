import SwiftUI

/// Timeline: every month that still has photos to review, newest first, each with a few previews.
/// Tap a month to clean only that month. Year chips at the top jump to a year.
/// Port of android/.../ui/timeline/TimelineScreen.kt.
struct TimelineView: View {
    /// nil while loading.
    let groups: [MonthGroup]?
    let selected: MonthKey?
    /// The chosen month, or nil for "All dates".
    let onPick: (MonthKey?) -> Void

    private let columns = Array(repeating: GridItem(.flexible(), spacing: 4), count: 4)

    var body: some View {
        Group {
            if let groups {
                if groups.isEmpty {
                    Text("Nothing left to review here.")
                        .foregroundStyle(Theme.secondaryText)
                        .frame(maxWidth: .infinity, maxHeight: .infinity)
                } else {
                    list(groups)
                }
            } else {
                ProgressView().frame(maxWidth: .infinity, maxHeight: .infinity)
            }
        }
        .background(Theme.background.ignoresSafeArea())
        .foregroundStyle(Theme.text)
        .navigationTitle("Timeline")
        .navigationBarTitleDisplayMode(.inline)
    }

    private func list(_ groups: [MonthGroup]) -> some View {
        ScrollViewReader { proxy in
            VStack(spacing: 0) {
                // Jump to a year.
                ScrollView(.horizontal, showsIndicators: false) {
                    HStack(spacing: 8) {
                        ForEach(years(groups), id: \.self) { year in
                            Button(String(year)) {
                                if let first = groups.first(where: { $0.month.year == year }) {
                                    withAnimation { proxy.scrollTo(first.id, anchor: .top) }
                                }
                            }
                            .font(.subheadline.weight(.semibold))
                            .padding(.horizontal, 14)
                            .frame(minHeight: 36)
                            .background(Theme.surfaceHigh, in: Capsule())
                            .buttonStyle(.plain)
                            .accessibilityLabel("Jump to \(year)")
                        }
                    }
                    .padding(.horizontal, 12)
                    .padding(.vertical, 6)
                }

                ScrollView {
                    LazyVStack(spacing: 10) {
                        Button {
                            onPick(nil)
                        } label: {
                            HStack {
                                VStack(alignment: .leading, spacing: 2) {
                                    Text("All dates").font(.headline)
                                    Text("\(Format.count(groups.reduce(0) { $0 + $1.count })) items in \(Format.count(groups.count)) months")
                                        .font(.footnote)
                                        .foregroundStyle(Theme.secondaryText)
                                }
                                Spacer()
                                Image(systemName: "chevron.right").foregroundStyle(Theme.secondaryText)
                            }
                            .padding(.horizontal, 14)
                            .padding(.vertical, 16)
                            .background(Theme.surface, in: RoundedRectangle(cornerRadius: 16))
                        }
                        .buttonStyle(.plain)

                        ForEach(groups) { group in
                            monthCard(group)
                                .id(group.id)
                        }
                    }
                    .padding(.horizontal, 12)
                    .padding(.vertical, 8)
                }
                .onAppear {
                    // Open at the month that is currently selected.
                    if let selected { proxy.scrollTo(selected, anchor: .top) }
                }
            }
        }
    }

    private func monthCard(_ group: MonthGroup) -> some View {
        let isSelected = group.month == selected
        let photos = group.count - group.videoCount
        var parts: [String] = []
        if photos > 0 { parts.append(Format.photos(photos)) }
        if group.videoCount > 0 { parts.append("\(Format.count(group.videoCount)) \(group.videoCount == 1 ? "video" : "videos")") }
        if group.bytes > 0 { parts.append("≈ " + Format.size(group.bytes)) }
        let title = Format.month(group.month.date(calendar: .current))

        return Button {
            onPick(group.month)
        } label: {
            VStack(alignment: .leading, spacing: 10) {
                HStack {
                    VStack(alignment: .leading, spacing: 2) {
                        Text(title).font(.headline)
                        Text(parts.joined(separator: " · "))
                            .font(.footnote)
                            .foregroundStyle(isSelected ? Color.white.opacity(0.85) : Theme.secondaryText)
                    }
                    Spacer()
                    Image(systemName: "chevron.right")
                }
                // Previews: newest items of the month, 4 per row.
                LazyVGrid(columns: columns, spacing: 4) {
                    ForEach(group.previews) { item in
                        Color.clear
                            .aspectRatio(1, contentMode: .fit)
                            .overlay { AssetImageView(id: item.id, contentMode: .fill) }
                            .background(Theme.cardBackground)
                            .clipShape(RoundedRectangle(cornerRadius: 8))
                    }
                }
                .accessibilityHidden(true)
            }
            .padding(12)
            .foregroundStyle(isSelected ? Color.white : Theme.text)
            .background(isSelected ? Theme.violet : Theme.surface, in: RoundedRectangle(cornerRadius: 16))
        }
        .buttonStyle(.plain)
        .accessibilityLabel("Clean \(title), \(parts.joined(separator: ", "))")
    }

    private func years(_ groups: [MonthGroup]) -> [Int] {
        var seen = Set<Int>()
        return groups.map(\.month.year).filter { seen.insert($0).inserted }
    }
}
