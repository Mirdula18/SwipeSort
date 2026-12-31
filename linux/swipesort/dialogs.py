"""The "Move to folder" picker and the Review & apply dialog."""

from __future__ import annotations

import os
import subprocess
from collections.abc import Callable

import gi

gi.require_version("Gtk", "4.0")
gi.require_version("Adw", "1")
from gi.repository import Adw, Gdk, Gio, GLib, Gtk, Pango

from .files import fmt_count, fmt_size, relative
from .store import QueueItem, Store

FORBIDDEN = "/\0"


def validate_folder_name(raw: str) -> str | None:
    """None when the name is fine, otherwise a short message."""
    name = raw.strip()
    if not name:
        return "Type a name"
    if len(name) > 100:
        return "Use 100 characters or fewer"
    if name in (".", "..") or name.startswith("."):
        return "The name can't start with a dot"
    if any(c in FORBIDDEN or ord(c) < 32 for c in name):
        return "A folder name can't contain /"
    return None


# ---- Move to folder -----------------------------------------------------------------------

class MovePicker(Adw.Dialog):
    """Pick a subfolder (search by typing), a recent one, a new one, or browse anywhere."""

    def __init__(self, root: str, folders: list[str], recent: list[str], current_folder: str,
                 on_pick: Callable[[str], None]):
        super().__init__(title="Move to folder", content_width=560, content_height=620)
        self.root, self.current_folder, self.on_pick = root, current_folder, on_pick
        choices: list[tuple[str, str]] = []
        seen = set()
        for r in recent:
            if os.path.isdir(r) and r not in seen:
                choices.append((r, "★  " + relative(r, root)))
                seen.add(r)
        if root not in seen:
            choices.append((root, "(the opened folder itself)"))
            seen.add(root)
        for f in folders:
            if f not in seen:
                choices.append((f, relative(f, root)))
        self.choices = choices

        view = Adw.ToolbarView()
        header = Adw.HeaderBar()
        browse = Gtk.Button(label="Browse…", tooltip_text="Choose any folder on this computer")
        browse.connect("clicked", self._browse)
        header.pack_start(browse)
        view.add_top_bar(header)

        body = Gtk.Box(orientation=Gtk.Orientation.VERTICAL, spacing=10, margin_start=14, margin_end=14,
                       margin_top=6, margin_bottom=14)
        self.search = Gtk.SearchEntry(placeholder_text="Search folders…")
        self.search.connect("search-changed", lambda *_: self.listbox.invalidate_filter())
        self.search.connect("activate", lambda *_: self._pick_selected())
        keys = Gtk.EventControllerKey()
        keys.connect("key-pressed", self._search_key)
        self.search.add_controller(keys)
        body.append(self.search)

        self.listbox = Gtk.ListBox(selection_mode=Gtk.SelectionMode.SINGLE)
        self.listbox.add_css_class("boxed-list")
        for path, label in choices:
            row = Gtk.ListBoxRow()
            row.path = path
            row.label = label.lower()
            text = Gtk.Label(label=label, xalign=0, ellipsize=Pango.EllipsizeMode.MIDDLE,
                             margin_top=9, margin_bottom=9, margin_start=12, margin_end=12)
            if path == current_folder:
                text.set_label(label + "   (it is already here)")
                text.add_css_class("dim-label")
            row.set_child(text)
            self.listbox.append(row)
        self.listbox.set_filter_func(self._filter)
        self.listbox.connect("row-activated", lambda _lb, row: self._pick(row.path))
        scroller = Gtk.ScrolledWindow(child=self.listbox, vexpand=True)
        body.append(scroller)

        new_box = Gtk.Box(spacing=8)
        self.new_name = Gtk.Entry(placeholder_text="New folder name (inside the opened folder)", hexpand=True)
        self.new_name.connect("activate", lambda *_: self._create())
        create = Gtk.Button(label="Create & move")
        create.add_css_class("suggested-action")
        create.connect("clicked", lambda *_: self._create())
        new_box.append(self.new_name)
        new_box.append(create)
        body.append(new_box)

        self.error = Gtk.Label(xalign=0, visible=False)
        self.error.add_css_class("error")
        body.append(self.error)

        view.set_content(body)
        self.set_child(view)
        self.set_focus(self.search)
        self._select_first()

    def _filter(self, row) -> bool:
        q = self.search.get_text().strip().lower()
        return not q or all(part in row.label for part in q.split())

    def _visible_rows(self):
        row = self.listbox.get_first_child()
        while row is not None:
            if isinstance(row, Gtk.ListBoxRow) and row.get_child_visible() and self._filter(row):
                yield row
            row = row.get_next_sibling()

    def _select_first(self):
        first = next(self._visible_rows(), None)
        if first is not None:
            self.listbox.select_row(first)

    def _search_key(self, _ctl, keyval, _code, _state):
        rows = list(self._visible_rows())
        if not rows:
            return False
        selected = self.listbox.get_selected_row()
        i = rows.index(selected) if selected in rows else -1
        if keyval == Gdk.KEY_Down:
            self.listbox.select_row(rows[min(i + 1, len(rows) - 1)])
        elif keyval == Gdk.KEY_Up:
            self.listbox.select_row(rows[max(i - 1, 0)])
        else:
            if keyval not in (Gdk.KEY_Return, Gdk.KEY_KP_Enter):
                GLib.idle_add(lambda: (self._select_first(), False)[1])
            return False
        return True

    def _pick_selected(self):
        row = self.listbox.get_selected_row()
        if row is not None and self._filter(row):
            self._pick(row.path)

    def _pick(self, path: str):
        if os.path.normpath(path) == os.path.normpath(self.current_folder):
            self._show_error("This file is already in that folder.")
            return
        self.close()
        self.on_pick(path)

    def _create(self):
        raw = self.new_name.get_text()
        problem = validate_folder_name(raw)
        if problem:
            self._show_error(problem)
            return
        self._pick(os.path.join(self.root, raw.strip()))

    def _browse(self, *_):
        dialog = Gtk.FileDialog(title="Choose a folder to move the file to",
                                initial_folder=Gio.File.new_for_path(self.root))

        def done(d, res):
            try:
                folder = d.select_folder_finish(res)
            except GLib.Error:
                return
            if folder and folder.get_path():
                self._pick(folder.get_path())

        dialog.select_folder(self.get_root(), None, done)

    def _show_error(self, text: str):
        self.error.set_label(text)
        self.error.set_visible(True)


# ---- Review & apply -----------------------------------------------------------------------

class ReviewDialog(Adw.Dialog):
    """Everything queued. Take things out (Delete key / button), then Apply."""

    def __init__(self, store: Store, root: str | None, on_unqueue: Callable[[list[str]], None],
                 on_apply: Callable[[], None]):
        super().__init__(title="Review & apply", content_width=760, content_height=640)
        self.store, self.root = store, root
        self.on_unqueue, self.on_apply = on_unqueue, on_apply

        view = Adw.ToolbarView()
        header = Adw.HeaderBar()
        self.stack = Adw.ViewStack()
        switcher = Adw.ViewSwitcher(stack=self.stack, policy=Adw.ViewSwitcherPolicy.WIDE)
        header.set_title_widget(switcher)
        view.add_top_bar(header)

        self.delete_list = self._make_list()
        self.move_list = self._make_list()
        self.delete_page = self.stack.add_titled_with_icon(
            Gtk.ScrolledWindow(child=self.delete_list, vexpand=True), "delete", "Delete", "user-trash-symbolic")
        self.move_page = self.stack.add_titled_with_icon(
            Gtk.ScrolledWindow(child=self.move_list, vexpand=True), "move", "Move", "folder-symbolic")
        view.set_content(self.stack)

        bottom = Gtk.Box(orientation=Gtk.Orientation.VERTICAL, spacing=8, margin_start=14, margin_end=14,
                         margin_top=10, margin_bottom=14)
        self.summary = Gtk.Label(xalign=0, wrap=True)
        bottom.append(self.summary)
        hint = Gtk.Label(xalign=0, wrap=True,
                         label="Select files and press Delete (or the button) to take them out of the queue — "
                               "they go back into the stack. Double-click a file to open it.")
        hint.add_css_class("dim-label")
        bottom.append(hint)
        buttons = Gtk.Box(spacing=8)
        self.remove_button = Gtk.Button(label="Take out of queue")
        self.remove_button.connect("clicked", lambda *_: self._remove_selected())
        buttons.append(self.remove_button)
        buttons.append(Gtk.Box(hexpand=True))
        self.apply_button = Gtk.Button(label="Apply…")
        self.apply_button.add_css_class("destructive-action")
        self.apply_button.connect("clicked", lambda *_: self.on_apply())
        buttons.append(self.apply_button)
        bottom.append(buttons)
        view.add_bottom_bar(bottom)
        self.set_child(view)
        self.fill()

    def _make_list(self) -> Gtk.ListBox:
        lb = Gtk.ListBox(selection_mode=Gtk.SelectionMode.MULTIPLE, activate_on_single_click=False)
        lb.add_css_class("rich-list")
        lb.connect("row-activated", lambda _lb, row: _open_file(row.item.path, self))
        keys = Gtk.EventControllerKey()
        keys.connect("key-pressed", self._list_key)
        lb.add_controller(keys)
        return lb

    def _list_key(self, _ctl, keyval, _code, _state):
        if keyval in (Gdk.KEY_Delete, Gdk.KEY_BackSpace, Gdk.KEY_KP_Delete):
            self._remove_selected()
            return True
        return False

    def fill(self) -> None:
        deletes = [q for q in self.store.queue if q.is_delete]
        moves = [q for q in self.store.queue if not q.is_delete]
        for lb, items in ((self.delete_list, deletes), (self.move_list, moves)):
            lb.remove_all()
            for q in sorted(items, key=lambda q: q.path.lower()):
                lb.append(self._row(q))
        self.delete_page.set_title(f"Delete ({fmt_count(len(deletes))})")
        self.move_page.set_title(f"Move ({fmt_count(len(moves))})")
        if not deletes and moves:
            self.stack.set_visible_child_name("move")
        freed = sum(q.size for q in deletes)
        if not self.store.queue:
            self.summary.set_label("Nothing is queued.")
        else:
            self.summary.set_markup(
                f"<b>{fmt_count(len(deletes))}</b> to move to the Trash (frees about {fmt_size(freed)}) · "
                f"<b>{fmt_count(len(moves))}</b> to move"
            )
        self.apply_button.set_sensitive(bool(self.store.queue))
        self.remove_button.set_sensitive(bool(self.store.queue))

    def _row(self, q: QueueItem) -> Gtk.ListBoxRow:
        row = Gtk.ListBoxRow()
        row.item = q
        box = Gtk.Box(spacing=12, margin_top=6, margin_bottom=6, margin_start=10, margin_end=10)
        content_type, _ = Gio.content_type_guess(q.path, None)
        icon = Gtk.Image.new_from_gicon(Gio.content_type_get_icon(content_type))
        icon.set_pixel_size(32)
        box.append(icon)
        texts = Gtk.Box(orientation=Gtk.Orientation.VERTICAL, hexpand=True)
        name = Gtk.Label(label=os.path.basename(q.path), xalign=0, ellipsize=Pango.EllipsizeMode.MIDDLE)
        texts.append(name)
        if q.is_delete:
            sub = f"{fmt_size(q.size)} · in {relative(os.path.dirname(q.path), self.root)}"
        else:
            sub = f"→  {relative(q.target or '', self.root)}"
        detail = Gtk.Label(label=sub, xalign=0, ellipsize=Pango.EllipsizeMode.MIDDLE)
        detail.add_css_class("dim-label")
        detail.add_css_class("caption")
        texts.append(detail)
        box.append(texts)
        row.set_child(box)
        return row

    def _remove_selected(self) -> None:
        lb = self.delete_list if self.stack.get_visible_child_name() == "delete" else self.move_list
        paths = [row.item.path for row in lb.get_selected_rows()]
        if paths:
            self.on_unqueue(paths)
            self.fill()

    def set_busy(self, text: str | None) -> None:
        busy = text is not None
        self.apply_button.set_sensitive(not busy and bool(self.store.queue))
        self.remove_button.set_sensitive(not busy)
        self.set_can_close(not busy)
        if busy:
            self.summary.set_label(text)


def _open_file(path: str, parent: Gtk.Widget) -> None:
    launcher = Gtk.FileLauncher.new(Gio.File.new_for_path(path))
    launcher.launch(parent.get_root(), None, None)


def open_externally(path: str, parent: Gtk.Widget) -> None:
    _open_file(path, parent)


def show_in_folder(path: str, parent: Gtk.Widget) -> None:
    launcher = Gtk.FileLauncher.new(Gio.File.new_for_path(path))
    try:
        launcher.open_containing_folder(parent.get_root(), None, None)
    except GLib.Error:
        subprocess.Popen(["xdg-open", os.path.dirname(path)])
