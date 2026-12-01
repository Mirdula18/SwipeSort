import SwiftUI

/// Review & apply: pending deletes and album moves, un-mark by tapping, then Apply.
/// Port of android/.../ui/review/ReviewScreen.kt.
struct ReviewView: View {
    @State private var model: ReviewViewModel
    @State private var tab = Tab.delete
    @State private var confirming = false

    private enum Tab: Hashable { case delete, move }

    init(container: AppContainer) {
        _model = State(initialValue: ReviewViewModel(
            source: container.media,
            store: container.queue,
            changer: container.actions,
            settings: container.settings
        ))
    }

    var body: some View {
        VStack(spacing: 0) {
            Picker("Show", selection: $tab) {
                Text("Delete (\(Format.count(model.deletes.count)))").tag(Tab.delete)
                Text("Move (\(Format.count(model.moveCount)))").tag(Tab.move)
            }
            .pickerStyle(.segmented)
            .padding(.horizontal, 16)
            .padding(.vertical, 8)

            #if DEBUG
            if model.hiddenByTestMode > 0 {
                Text("Test mode: \(model.hiddenByTestMode) queued photos outside SwipeSortTest are hidden and won't be touched.")
                    .font(.footnote)
                    .foregroundStyle(Color.orange)
                    .padding(.horizontal, 16)
                    .padding(.bottom, 4)
            }
            #endif

            if model.loading {
                ProgressView().frame(maxWidth: .infinity, maxHeight: .infinity)
            } else if tab == .delete {
                deleteTab
            } else {
                moveTab
            }
        }
        .background(Theme.background.ignoresSafeArea())
        .foregroundStyle(Theme.text)
        .safeAreaInset(edge: .bottom) { bottomBar }
        .navigationTitle("Review")
        .navigationBarTitleDisplayMode(.inline)
        // While Apply is running, the user must not leave the screen.
        .navigationBarBackButtonHidden(model.applying)
        .interactiveDismissDisabled(model.applying)
        .task { await model.reload() }
        .alert("Apply changes?", isPresented: $confirming) {
            Button("Cancel", role: .cancel) {}
            Button("Apply") { Task { await model.apply() } }
        } message: {
            Text(confirmationText)
        }
        .alert(resultTitle, isPresented: Binding(
            get: { model.result != nil },
            set: { if !$0 { model.result = nil } }
        )) {
            Button("OK") { model.result = nil }
        } message: {
            Text(resultText)
        }
    }

    // MARK: - Tabs

    @ViewBuilder
    private var deleteTab: some View {
        if model.deletes.isEmpty {
            EmptyTab(text: "Nothing marked to delete.\nSwipe a photo left to mark it.")
        } else {
            ScrollView {
                VStack(alignment: .leading, spacing: 8) {
                    Text("Frees ≈ \(Format.size(model.deleteBytes))\(model.sizeIncomplete ? " or more" : "") · Tap a photo to keep it instead")
                        .font(.callout)
                        .foregroundStyle(Theme.secondaryText)
                    PhotoGrid(items: model.deletes, enabled: !model.applying) { id in
                        Task { await model.unmark(id) }
                    }
                }
                .padding(.horizontal, 12)
                .padding(.vertical, 8)
            }
        }
    }

    @ViewBuilder
    private var moveTab: some View {
        if model.moveGroups.isEmpty {
            EmptyTab(text: "Nothing marked to move.\nTouch and hold a photo to pick an album.")
        } else {
            ScrollView {
                VStack(alignment: .leading, spacing: 16) {
                    ForEach(model.moveGroups) { group in
                        VStack(alignment: .leading, spacing: 6) {
                            Text("To \(group.albumName) (\(Format.count(group.items.count)))")
                                .font(.headline)
                            Text("\(group.albumId == nil ? "New album · " : "")Tap a photo to cancel its move")
                                .font(.footnote)
                                .foregroundStyle(Theme.secondaryText)
                            PhotoGrid(items: group.items, enabled: !model.applying) { id in
                                Task { await model.unmark(id) }
                            }
                        }
                    }
                }
                .padding(.horizontal, 12)
                .padding(.vertical, 8)
            }
        }
    }

    // MARK: - Apply

    private var bottomBar: some View {
        VStack(spacing: 8) {
            if model.applying {
                VStack(alignment: .leading, spacing: 6) {
                    Text(model.progress ?? "Working…")
                        .font(.callout)
                        .foregroundStyle(Theme.secondaryText)
                    ProgressView().progressViewStyle(.linear)
                }
            }
            Button {
                confirming = true
            } label: {
                Text(model.total > 0 ? "Apply (\(Format.count(model.total)))" : "Apply")
                    .font(.headline)
                    .foregroundStyle(.white)
                    .frame(maxWidth: .infinity, minHeight: 52)
                    .background(Theme.violet, in: RoundedRectangle(cornerRadius: 14))
            }
            .buttonStyle(.plain)
            .disabled(model.applying || model.loading || model.total == 0)
            .opacity(model.applying || model.loading || model.total == 0 ? 0.4 : 1)
            Text("iPhone will ask you to confirm before anything is deleted.")
                .font(.footnote)
                .foregroundStyle(Theme.secondaryText)
                .multilineTextAlignment(.center)
        }
        .padding(.horizontal, 16)
        .padding(.vertical, 12)
        .background(Theme.background)
    }

    private var confirmationText: String {
        var lines: [String] = []
        if model.moveCount > 0 {
            lines.append("• Add \(Format.photos(model.moveCount)) to albums. \(model.moveCount == 1 ? "It stays" : "They stay") everywhere else \(model.moveCount == 1 ? "it is" : "they are").")
        }
        if !model.deletes.isEmpty {
            lines.append("• Delete \(Format.photos(model.deletes.count)). iPhone will ask you to confirm. Deleted photos go to Recently Deleted for about 30 days.")
            lines.append("If iCloud Photos is on, deleted photos are also removed from your other Apple devices.")
        }
        return lines.joined(separator: "\n\n")
    }

    private var resultTitle: String {
        guard let result = model.result else { return "" }
        let nothingDone = result.deleted == 0 && result.moved == 0 && result.failed.isEmpty
        if (result.cancelled || result.deleteFailed) && nothingDone { return result.cancelled ? "Cancelled" : "Not deleted" }
        if result.cancelled || result.deleteFailed { return "Partly done" }
        return "Done"
    }

    private var resultText: String {
        guard let result = model.result else { return "" }
        var parts: [String] = []
        let nothingDone = result.deleted == 0 && result.moved == 0 && result.failed.isEmpty
        if result.cancelled && nothingDone {
            parts.append("Nothing was changed. Your queue is still here.")
        } else {
            var summary = "Deleted \(Format.count(result.deleted)) · Moved \(Format.count(result.moved))"
            if result.freedBytes > 0 { summary += " · Freed ≈ \(Format.size(result.freedBytes))" }
            parts.append(summary)
            if result.deleted > 0 {
                parts.append("Deleted photos are in Photos → Albums → Recently Deleted for about 30 days. You can recover them there.")
            }
            if result.cancelled {
                parts.append("You cancelled iPhone's delete dialog, so the photos marked to delete are still in the queue.")
            }
        }
        if result.deleteFailed {
            parts.append("iPhone could not delete the photos. They are still in the queue; try again later.")
        }
        if !result.failed.isEmpty {
            var list = result.failed.prefix(8).joined(separator: "\n")
            if result.failed.count > 8 { list += "\n…and \(result.failed.count - 8) more" }
            parts.append("Could not be added to an album (\(result.failed.count)) and removed from the queue:\n\(list)")
        }
        return parts.joined(separator: "\n\n")
    }
}

// MARK: - Pieces

private struct EmptyTab: View {
    let text: String

    var body: some View {
        Text(text)
            .font(.body)
            .foregroundStyle(Theme.secondaryText)
            .multilineTextAlignment(.center)
            .padding(24)
            .frame(maxWidth: .infinity, maxHeight: .infinity)
    }
}

/// 3-column grid of thumbnails; tapping one takes it out of the queue.
private struct PhotoGrid: View {
    let items: [MediaItem]
    let enabled: Bool
    let onTap: (String) -> Void

    private let columns = Array(repeating: GridItem(.flexible(), spacing: 6), count: 3)

    var body: some View {
        LazyVGrid(columns: columns, spacing: 6) {
            ForEach(items) { item in
                Button {
                    withAnimation { onTap(item.id) }
                } label: {
                    Color.clear
                        .aspectRatio(1, contentMode: .fit)
                        .overlay { AssetImageView(id: item.id, contentMode: .fill) }
                        .background(Theme.surfaceHigh)
                        .clipShape(RoundedRectangle(cornerRadius: 10))
                        .overlay(alignment: .topTrailing) {
                            Image(systemName: "xmark")
                                .font(.system(size: 10, weight: .bold))
                                .foregroundStyle(.white)
                                .frame(width: 22, height: 22)
                                .background(Color(hex: 0x000000, alpha: 0.6), in: Circle())
                                .padding(4)
                        }
                        .overlay(alignment: .bottomLeading) {
                            if item.isVideo {
                                Image(systemName: "play.fill")
                                    .font(.system(size: 14, weight: .bold))
                                    .foregroundStyle(.white)
                                    .shadow(radius: 2)
                                    .padding(6)
                            }
                        }
                }
                .buttonStyle(.plain)
                .disabled(!enabled)
                .accessibilityLabel("\(ReviewViewModel.label(item)). Take out of the queue")
            }
        }
    }
}
