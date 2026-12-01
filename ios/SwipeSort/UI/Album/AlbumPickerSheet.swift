import SwiftUI

/// "Move to album" sheet, opened by touch and hold. Port of android/.../ui/album/AlbumPickerSheet.kt.
///
/// On iPhone, "moving" adds the photo to the chosen album (decision D1 = add-only): it stays in
/// any other album it is in, and always in the Library.
struct AlbumPickerSheet: View {
    let state: AlbumPickerState
    /// Turns a typed name into an album (existing one with that name, or a new one); nil if not allowed.
    let albumForNewName: (String) -> Album?
    let onPick: (Album) -> Void

    @State private var query = ""
    @State private var creating = false
    @State private var newName = ""
    @State private var newNameError: String?
    @FocusState private var nameFocused: Bool

    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            Text("Move to album")
                .font(.title2.bold())
                .padding(.top, 20)

            SearchField(text: $query)

            if creating {
                newAlbumForm
            } else {
                Button {
                    creating = true
                } label: {
                    Label("New album", systemImage: "plus")
                        .font(.headline)
                        .foregroundStyle(Theme.album)
                        .frame(maxWidth: .infinity, minHeight: 52, alignment: .leading)
                        .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
            }

            if !state.recent.isEmpty && query.trimmingCharacters(in: .whitespaces).isEmpty {
                recentChips
            }

            Text("All albums")
                .font(.subheadline.weight(.semibold))
                .foregroundStyle(Theme.secondaryText)
                .padding(.top, 4)

            albumList
        }
        .padding(.horizontal, 20)
        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .top)
        .background(Theme.background.ignoresSafeArea())
        .foregroundStyle(Theme.text)
    }

    // MARK: - New album

    private var newAlbumForm: some View {
        VStack(alignment: .leading, spacing: 6) {
            TextField("New album name", text: $newName)
                .textInputAutocapitalization(.words)
                .submitLabel(.done)
                .focused($nameFocused)
                .onSubmit(create)
                .onChange(of: newName) { newNameError = nil }
                .task {
                    // Show the keyboard as soon as the field appears.
                    try? await Task.sleep(for: .milliseconds(150))
                    nameFocused = true
                }
                .padding(12)
                .background(Theme.surfaceHigh, in: RoundedRectangle(cornerRadius: 10))
                .overlay(
                    RoundedRectangle(cornerRadius: 10)
                        .stroke(newNameError == nil ? Color.clear : Theme.delete, lineWidth: 1.5)
                )
            Text(newNameError ?? "\(AlbumNames.clean(newName).count) / \(AlbumNames.maxLength)")
                .font(.footnote)
                .foregroundStyle(newNameError == nil ? Theme.secondaryText : Theme.delete)
            HStack {
                Spacer()
                Button("Cancel") {
                    creating = false
                    newName = ""
                    newNameError = nil
                }
                .frame(minHeight: 44)
                Button(action: create) {
                    Text("Create").foregroundStyle(.white)
                }
                    .buttonStyle(.borderedProminent)
                    .tint(Theme.violet)
                    .frame(minHeight: 44)
            }
        }
    }

    private func create() {
        if let error = AlbumNames.validate(newName) {
            newNameError = error
            return
        }
        guard let album = albumForNewName(newName) else {
            newNameError = "That name can't be used"
            return
        }
        if state.isCurrent(album) {
            newNameError = "This photo is already in that album"
            return
        }
        onPick(album)
    }

    // MARK: - Recent

    private var recentChips: some View {
        ScrollView(.horizontal, showsIndicators: false) {
            HStack(spacing: 8) {
                Text("Recent:")
                    .font(.subheadline.weight(.semibold))
                    .foregroundStyle(Theme.secondaryText)
                ForEach(state.recent) { album in
                    let current = state.isCurrent(album)
                    Button {
                        onPick(album)
                    } label: {
                        Text(album.name)
                            .font(.subheadline)
                            .lineLimit(1)
                            .padding(.horizontal, 14)
                            .frame(minHeight: 36)
                            .background(Theme.surfaceHigh, in: Capsule())
                    }
                    .buttonStyle(.plain)
                    .disabled(current)
                    .opacity(current ? 0.45 : 1)
                    .accessibilityLabel("Recent album \(album.name)")
                }
            }
            .frame(minHeight: 44)
        }
    }

    // MARK: - All albums

    @ViewBuilder
    private var albumList: some View {
        let q = query.trimmingCharacters(in: .whitespaces)
        let shown = q.isEmpty ? state.albums : state.albums.filter { $0.name.localizedCaseInsensitiveContains(q) }
        if state.loading {
            ProgressView()
                .frame(maxWidth: .infinity, minHeight: 120)
        } else if shown.isEmpty {
            Text(q.isEmpty ? "No albums yet. Tap \"New album\" to create one." : "No album matches \"\(q)\".")
                .font(.callout)
                .foregroundStyle(Theme.secondaryText)
                .padding(.vertical, 24)
        } else {
            ScrollView {
                LazyVStack(spacing: 0) {
                    ForEach(shown) { album in
                        AlbumRow(album: album, isCurrent: state.isCurrent(album)) {
                            onPick(album)
                        }
                    }
                }
                .padding(.bottom, 16)
            }
            .scrollDismissesKeyboard(.immediately)
        }
    }
}

private struct SearchField: View {
    @Binding var text: String

    var body: some View {
        HStack(spacing: 8) {
            Image(systemName: "magnifyingglass")
                .foregroundStyle(Theme.secondaryText)
                .accessibilityHidden(true)
            TextField("Search albums", text: $text)
                .autocorrectionDisabled()
                .submitLabel(.search)
            if !text.isEmpty {
                Button {
                    text = ""
                } label: {
                    Image(systemName: "xmark.circle.fill")
                        .foregroundStyle(Theme.secondaryText)
                }
                .accessibilityLabel("Clear search")
            }
        }
        .padding(12)
        .background(Theme.surfaceHigh, in: RoundedRectangle(cornerRadius: 10))
    }
}

private struct AlbumRow: View {
    let album: Album
    let isCurrent: Bool
    let onTap: () -> Void

    var body: some View {
        Button(action: onTap) {
            HStack(spacing: 14) {
                ZStack {
                    Theme.surfaceHigh
                    if let coverId = album.coverId {
                        AssetImageView(id: coverId, contentMode: .fill)
                    } else {
                        Image(systemName: "folder.fill")
                            .foregroundStyle(Theme.album)
                    }
                }
                .frame(width: 52, height: 52)
                .clipShape(RoundedRectangle(cornerRadius: 10))

                VStack(alignment: .leading, spacing: 2) {
                    Text(album.name)
                        .font(.body)
                        .lineLimit(1)
                    if isCurrent || album.albumId == nil {
                        Text(isCurrent ? "This photo is here now" : "New album")
                            .font(.footnote)
                            .foregroundStyle(Theme.secondaryText)
                    }
                }
                Spacer(minLength: 8)
                if album.count > 0 {
                    Text(Format.count(album.count))
                        .font(.callout)
                        .foregroundStyle(Theme.secondaryText)
                        .monospacedDigit()
                }
            }
            .padding(.vertical, 6)
            .frame(minHeight: 64)
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .disabled(isCurrent)
        .opacity(isCurrent ? 0.45 : 1)
        .accessibilityLabel(accessibilityText)
    }

    private var accessibilityText: String {
        if isCurrent { return "\(album.name), this photo is here now" }
        if album.albumId == nil { return "\(album.name), new album" }
        return "\(album.name), \(album.count) items"
    }
}
