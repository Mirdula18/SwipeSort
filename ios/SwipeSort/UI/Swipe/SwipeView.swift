import SwiftUI

/// Main screen: the card stack, the "N left" counter, the Review badge and the
/// delete / undo / album / keep buttons. Port of android/.../ui/swipe/SwipeScreen.kt.
struct SwipeView: View {
    let limited: Bool
    let accessVersion: Int

    private let container: AppContainer
    @State private var model: SwipeViewModel
    /// Button presses go to the card stack so they use the same fly-off animation as a finger.
    @State private var command: CardCommand?
    /// The album chosen in the picker; the card flies up once the sheet has closed.
    @State private var pickedAlbum: Album?
    @State private var showReview = false
    @State private var showSettings = false
    @State private var showFilters = false
    @State private var showTimeline = false
    @State private var timelineGroups: [MonthGroup]?
    /// The photo shown full screen (tap on a card).
    @State private var viewerItem: MediaItem?

    init(container: AppContainer, limited: Bool, accessVersion: Int) {
        self.container = container
        self.limited = limited
        self.accessVersion = accessVersion
        _model = State(initialValue: SwipeViewModel(
            source: container.media,
            store: container.queue,
            sizes: container.sizes,
            settings: container.settings
        ))
    }

    var body: some View {
        VStack(spacing: 8) {
            if limited {
                LimitedAccessBanner {
                    MediaPermissions.presentLimitedPicker { container.media.broadcast() }
                }
            }
            #if DEBUG
            if container.settings.testMode {
                TestModeChip()
            }
            #endif
            if let scope = scopeText {
                // What is being cleaned right now, e.g. "March 2024 · Screenshots".
                Text(scope)
                    .font(.footnote.weight(.semibold))
                    .foregroundStyle(Theme.accent)
                    .lineLimit(1)
            }

            ZStack {
                content
            }
            .frame(maxWidth: .infinity, maxHeight: .infinity)

            ActionButtons(
                hasCard: !model.cards.isEmpty && model.measuring == nil,
                canUndo: model.canUndo,
                albumEnabled: true,
                onDelete: { command = CardCommand(action: .delete) },
                onUndo: { model.undo() },
                onAlbum: { model.openAlbumPicker() },
                onKeep: { command = CardCommand(action: .keep) }
            )
            .padding(.bottom, 12)
        }
        .padding(.horizontal, 16)
        .background(Theme.background.ignoresSafeArea())
        .foregroundStyle(Theme.text)
        .overlay(alignment: .bottom) {
            if let toast = model.toast {
                UndoToastView(toast: toast) { model.undo() }
                    .padding(.horizontal, 16)
                    .padding(.bottom, 100)
                    .transition(.move(edge: .bottom).combined(with: .opacity))
                    .id(toast.id)
            }
        }
        .animation(.easeOut(duration: 0.2), value: model.toast)
        .task(id: model.toast?.id) {
            // Hide the message after 4 seconds (a newer action replaces it and restarts the clock).
            guard model.toast != nil else { return }
            try? await Task.sleep(for: .seconds(4))
            if !Task.isCancelled { model.toast = nil }
        }
        .sheet(
            item: Binding(
                get: { model.albumPicker },
                set: { if $0 == nil { model.dismissAlbumPicker() } }
            ),
            onDismiss: {
                // The sheet is gone: now the card flies up and the move is queued.
                if let album = pickedAlbum {
                    pickedAlbum = nil
                    command = CardCommand(action: .move(albumId: album.albumId, albumName: album.name))
                }
            }
        ) { picker in
            AlbumPickerSheet(
                state: picker,
                albumForNewName: { model.albumForNewName($0) },
                onPick: { album in
                    pickedAlbum = album
                    model.dismissAlbumPicker()
                }
            )
            .presentationDetents([.large])
            .presentationDragIndicator(.visible)
        }
        .sheet(isPresented: $showFilters) {
            FilterSheet(
                filter: model.filter,
                albums: model.filterAlbums,
                onChange: { newFilter in Task { await model.setFilter(newFilter) } },
                onOpenTimeline: {
                    showFilters = false
                    openTimeline()
                }
            )
            .presentationDetents([.medium, .large])
            .presentationDragIndicator(.visible)
            .task { await model.loadFilterAlbums() }
        }
        .fullScreenCover(item: $viewerItem) { item in
            ViewerView(item: item)
        }
        .navigationDestination(isPresented: $showReview) {
            ReviewView(container: container)
        }
        .navigationDestination(isPresented: $showSettings) {
            SettingsView()
        }
        .navigationDestination(isPresented: $showTimeline) {
            TimelineView(groups: timelineGroups, selected: model.filter.month) { month in
                var newFilter = model.filter
                newFilter.month = month
                Task { await model.setFilter(newFilter) }
                showTimeline = false
            }
        }
        .onChange(of: showReview) { _, open in
            // Back from Review: photos taken out of the queue return to the stack, counts change.
            if !open { Task { await model.refresh() } }
        }
        .onChange(of: showSettings) { _, open in
            // Back from Settings: "Reset reviewed photos" may have brought kept photos back.
            if !open { Task { await model.refresh() } }
        }
        .onChange(of: container.settings.includeVideos) { _, include in
            Task { await model.setIncludeVideos(include) }
        }
        .toolbar { toolbar }
        // "N left" in the middle of the top bar.
        .navigationTitle(model.loading ? "" : "\(Format.count(model.remaining)) left")
        .navigationBarTitleDisplayMode(.inline)
        // Read again when access or Test mode changes...
        .task(id: ReloadKey(accessVersion: accessVersion, testMode: container.settings.testMode)) {
            await model.refresh()
        }
        // ...and whenever the library changes outside the app.
        .task {
            for await _ in container.media.changes() {
                await model.refresh()
            }
        }
    }

    @ViewBuilder
    private var content: some View {
        if model.loading {
            ProgressView()
        } else if let measuring = model.measuring {
            VStack(spacing: 12) {
                ProgressView(value: Double(measuring.done), total: Double(max(measuring.total, 1)))
                    .frame(maxWidth: 240)
                Text("Finding the largest photos… \(Format.count(measuring.done)) of \(Format.count(measuring.total))")
                    .font(.callout)
                    .foregroundStyle(Theme.secondaryText)
                    .multilineTextAlignment(.center)
                Text("This happens once; sizes are remembered.")
                    .font(.footnote)
                    .foregroundStyle(Theme.secondaryText)
            }
            .padding(24)
        } else if !model.cards.isEmpty {
            CardStack(
                cards: model.cards,
                sizes: model.sizes,
                command: command,
                haptics: container.settings.haptics,
                locked: model.albumPicker != nil,
                onLongPress: { model.openAlbumPicker() },
                onTap: { viewerItem = model.cards.first },
                onSwiped: { model.act($0) }
            )
            .padding(.top, 4)
            .padding(.bottom, 32)
            .accessibilityElement(children: .combine)
            .accessibilityHint("Swipe right to keep, left to delete, touch and hold for albums. Or use the actions.")
            .accessibilityActions {
                Button("Keep") { command = CardCommand(action: .keep) }
                Button("Delete") { command = CardCommand(action: .delete) }
                Button("Move to album") { model.openAlbumPicker() }
                Button("View full screen") { viewerItem = model.cards.first }
            }
        } else if model.emptyGallery {
            Text(emptyText)
                .font(.body)
                .foregroundStyle(Theme.secondaryText)
                .multilineTextAlignment(.center)
                .padding(24)
        } else if model.filteredOut {
            FilteredOutView(
                month: model.filter.month,
                onPickMonth: openTimeline,
                onClear: { Task { await model.setFilter(Filter(type: container.settings.includeVideos ? .both : .photos)) } }
            )
        } else {
            AllDoneView(session: model.session, pendingCount: model.pendingCount) { showReview = true }
        }
    }

    @ToolbarContentBuilder
    private var toolbar: some ToolbarContent {
        ToolbarItemGroup(placement: .topBarLeading) {
            Button {
                showSettings = true
            } label: {
                Image(systemName: "gearshape")
            }
            .accessibilityLabel("Settings")
            Button {
                showFilters = true
            } label: {
                Image(systemName: model.filter.isActive ? "line.3.horizontal.decrease.circle.fill" : "line.3.horizontal.decrease.circle")
                    .foregroundStyle(model.filter.isActive ? Theme.accent : Theme.text)
            }
            .accessibilityLabel(model.filter.isActive ? "Filters (active)" : "Filters")
            Button(action: openTimeline) {
                Image(systemName: "calendar")
                    .foregroundStyle(model.filter.month != nil ? Theme.accent : Theme.text)
            }
            .accessibilityLabel("Timeline: jump to a month")
        }
        ToolbarItem(placement: .topBarTrailing) {
            Button {
                showReview = true
            } label: {
                HStack(spacing: 4) {
                    Image(systemName: "tray.full.fill")
                        .foregroundStyle(model.pendingCount > 0 ? Theme.accent : Theme.secondaryText)
                    Text(Format.count(model.pendingCount))
                        .font(.subheadline.weight(.semibold))
                        .monospacedDigit()
                        .foregroundStyle(Theme.text)
                }
            }
            .accessibilityLabel("Review, \(model.pendingCount) waiting")
        }
    }

    private func openTimeline() {
        timelineGroups = nil
        showTimeline = true
        Task { timelineGroups = await model.timeline() }
    }

    /// e.g. "March 2024 · Screenshots"
    private var scopeText: String? {
        let parts = [
            model.filter.month.map { Format.month($0.date(calendar: .current)) },
            model.filter.albumName,
        ].compactMap { $0 }
        return parts.isEmpty ? nil : parts.joined(separator: " · ")
    }

    private var emptyText: String {
        #if DEBUG
        if container.settings.testMode {
            return "No photos in the album \"SwipeSortTest\" yet.\n\nOpen Settings (top left) and tap \"Seed 40 test photos\", or turn Test mode off."
        }
        #endif
        return "No photos found.\n\nTake a few photos with the camera, then come back."
    }

    private struct ReloadKey: Equatable {
        let accessVersion: Int
        let testMode: Bool
    }
}

/// The stack is empty only because of the filter.
private struct FilteredOutView: View {
    let month: MonthKey?
    let onPickMonth: () -> Void
    let onClear: () -> Void

    var body: some View {
        VStack(spacing: 8) {
            Text(month.map { "\(Format.month($0.date(calendar: .current))) is done 🎉" } ?? "Nothing left for this filter")
                .font(.title2.bold())
                .multilineTextAlignment(.center)
            Text("There are more photos outside this filter.")
                .font(.callout)
                .foregroundStyle(Theme.secondaryText)
                .multilineTextAlignment(.center)
            Button(action: onPickMonth) {
                Text("Pick another month")
                    .font(.headline)
                    .foregroundStyle(.white)
                    .padding(.horizontal, 24)
                    .frame(minHeight: 52)
                    .background(Theme.violet, in: Capsule())
            }
            .buttonStyle(.plain)
            .padding(.top, 12)
            Button("Show everything", action: onClear)
                .frame(minHeight: 48)
        }
        .padding(24)
    }
}


// MARK: - Buttons

private struct ActionButtons: View {
    let hasCard: Bool
    let canUndo: Bool
    let albumEnabled: Bool
    let onDelete: () -> Void
    let onUndo: () -> Void
    let onAlbum: () -> Void
    let onKeep: () -> Void

    var body: some View {
        HStack {
            Spacer()
            RoundButton(symbol: "xmark", size: 68, iconSize: 30, fill: Theme.delete, enabled: hasCard,
                        label: "Delete", action: onDelete)
            Spacer()
            RoundButton(symbol: "arrow.uturn.backward", size: 52, iconSize: 20, fill: Theme.surfaceHigh,
                        iconColor: Theme.text, enabled: canUndo, label: "Undo", action: onUndo)
            Spacer()
            RoundButton(symbol: "folder.fill", size: 52, iconSize: 20, fill: Theme.album,
                        enabled: hasCard && albumEnabled, label: "Move to album", action: onAlbum)
            Spacer()
            RoundButton(symbol: "checkmark", size: 68, iconSize: 30, fill: Theme.keep, enabled: hasCard,
                        label: "Keep", action: onKeep)
            Spacer()
        }
    }
}

private struct RoundButton: View {
    let symbol: String
    let size: CGFloat
    let iconSize: CGFloat
    let fill: Color
    var iconColor: Color = .white
    let enabled: Bool
    let label: String
    let action: () -> Void

    var body: some View {
        Button(action: action) {
            Image(systemName: symbol)
                .font(.system(size: iconSize, weight: .bold))
                .foregroundStyle(iconColor)
                .frame(width: size, height: size)
                .background(fill, in: Circle())
        }
        .buttonStyle(.plain)
        .disabled(!enabled)
        .opacity(enabled ? 1 : 0.35)
        .accessibilityLabel(label)
    }
}

// MARK: - Undo message

private struct UndoToastView: View {
    let toast: UndoToast
    let onUndo: () -> Void

    var body: some View {
        HStack {
            Text(toast.text)
                .font(.subheadline)
                .foregroundStyle(.white)
                .lineLimit(2)
            Spacer(minLength: 12)
            Button("Undo", action: onUndo)
                .font(.subheadline.bold())
                .foregroundStyle(Color(hex: 0xA78BFA))
                .frame(minWidth: 44, minHeight: 44)
        }
        .padding(.leading, 16)
        .padding(.trailing, 8)
        .background(Color(hex: 0x262631), in: RoundedRectangle(cornerRadius: 12))
        .shadow(color: .black.opacity(0.3), radius: 6, y: 2)
    }
}

// MARK: - All caught up

private struct AllDoneView: View {
    let session: SessionStats
    let pendingCount: Int
    let onReview: () -> Void

    var body: some View {
        ScrollView {
            VStack(spacing: 0) {
                Text("All caught up 🎉")
                    .font(.title.bold())
                    .multilineTextAlignment(.center)
                    .padding(.bottom, 20)
                Text("This session")
                    .font(.headline)
                    .padding(.bottom, 8)
                StatLine(label: "Kept", value: Format.count(session.kept))
                StatLine(label: "Marked to delete", value: Format.count(session.toDelete))
                StatLine(label: "Marked to move", value: Format.count(session.moved))
                StatLine(label: "Space to free", value: "≈ " + Format.size(session.bytesToFree))
                if pendingCount > 0 {
                    Text("\(Format.photos(pendingCount)) waiting to be deleted or moved. Nothing changes on your phone until you apply.")
                        .font(.callout)
                        .foregroundStyle(Theme.secondaryText)
                        .multilineTextAlignment(.center)
                        .padding(.top, 20)
                    Button(action: onReview) {
                        Text("Review & apply")
                            .font(.headline)
                            .foregroundStyle(.white)
                            .padding(.horizontal, 24)
                            .frame(minHeight: 52)
                            .background(Theme.violet, in: Capsule())
                    }
                    .padding(.top, 16)
                }
            }
            .padding(24)
        }
        .scrollBounceBehavior(.basedOnSize)
    }
}

private struct StatLine: View {
    let label: String
    let value: String

    var body: some View {
        HStack {
            Text(label).foregroundStyle(Theme.secondaryText)
            Spacer()
            Text(value).bold().monospacedDigit()
        }
        .padding(.vertical, 4)
    }
}

