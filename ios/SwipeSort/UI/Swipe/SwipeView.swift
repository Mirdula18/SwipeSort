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

            ZStack {
                content
            }
            .frame(maxWidth: .infinity, maxHeight: .infinity)

            ActionButtons(
                hasCard: !model.cards.isEmpty,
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
        } else if !model.cards.isEmpty {
            CardStack(
                cards: model.cards,
                sizes: model.sizes,
                command: command,
                haptics: container.settings.haptics,
                locked: model.albumPicker != nil,
                onLongPress: { model.openAlbumPicker() },
                onTap: {},
                onSwiped: { model.act($0) }
            )
            .padding(.top, 4)
            .padding(.bottom, 32)
        } else if model.emptyGallery {
            Text(emptyText)
                .font(.body)
                .foregroundStyle(Theme.secondaryText)
                .multilineTextAlignment(.center)
                .padding(24)
        } else {
            AllDoneView(session: model.session, pendingCount: model.pendingCount)
        }
    }

    @ToolbarContentBuilder
    private var toolbar: some ToolbarContent {
        ToolbarItem(placement: .topBarLeading) {
            NavigationLink {
                SettingsView()
            } label: {
                Image(systemName: "gearshape")
            }
            .accessibilityLabel("Settings")
        }
        ToolbarItem(placement: .topBarTrailing) {
            NavigationLink {
                ReviewPlaceholderView(pendingCount: model.pendingCount)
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
                    Text("\(Format.count(pendingCount)) photos are waiting to be deleted or moved. They are still on your phone until you apply.")
                        .font(.callout)
                        .foregroundStyle(Theme.secondaryText)
                        .multilineTextAlignment(.center)
                        .padding(.top, 20)
                    NavigationLink {
                        ReviewPlaceholderView(pendingCount: pendingCount)
                    } label: {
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

/// Stand-in for the Review screen until milestone I4.
struct ReviewPlaceholderView: View {
    let pendingCount: Int

    var body: some View {
        Text("\(Format.count(pendingCount)) photos are waiting to be deleted or moved.\n\nThe Review & apply screen comes in milestone I4. Nothing has been deleted.")
            .multilineTextAlignment(.center)
            .foregroundStyle(Theme.secondaryText)
            .padding(24)
            .frame(maxWidth: .infinity, maxHeight: .infinity)
            .background(Theme.background.ignoresSafeArea())
            .navigationTitle("Review")
            .navigationBarTitleDisplayMode(.inline)
    }
}
