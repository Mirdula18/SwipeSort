"""SwipeSort for Linux: the main window."""

from __future__ import annotations

import os
import random
import sys
import threading
from dataclasses import dataclass
from datetime import datetime

import gi

gi.require_version("Gtk", "4.0")
gi.require_version("Adw", "1")
from gi.repository import Adw, Gdk, Gio, GLib, Gtk, Pango

from . import applier
from .card import Card
from .dialogs import MovePicker, ReviewDialog, open_externally, show_in_folder
from .files import (
    ORDERS,
    TYPE_FILTERS,
    FileEntry,
    fmt_count,
    fmt_size,
    matches_type,
    ordered,
    relative,
    scan,
)
from .store import QueueItem, Store
from .viewer import Viewer

APP_ID = "com.mirdula.SwipeSort"
PRELOAD = 5

SHORTCUTS = [
    ("A  or  ←", "Delete (goes to the Trash when you Apply)"),
    ("D  or  →", "Keep (never shown again)"),
    ("W  or  ↑", "Move to a folder"),
    ("S  or  ↓", "Skip for now (goes to the end)"),
    ("Z  or  Backspace", "Undo, as many steps as you like"),
    ("Space  /  M", "Play-pause  /  mute a video or song"),
    ("Enter", "Open the file in its own program"),
    ("R", "Review & apply"),
    ("Ctrl+O  ·  F5  ·  F1", "Open folder  ·  re-read folder  ·  show keys"),
    ("Mouse", "Drag the card right, left or up"),
]


@dataclass
class UndoEntry:
    file: FileEntry
    action: str  # "K", "D" or "M"


class MainWindow(Adw.ApplicationWindow):
    def __init__(self, app: Adw.Application):
        super().__init__(application=app, title="SwipeSort")
        self.store = Store()
        self.set_default_size(self.store.get("width", 1100), self.store.get("height", 820))
        if self.store.get("maximized", False):
            self.maximize()

        self.root: str | None = None
        self.all: list[FileEntry] = []
        self.folders: list[str] = []
        self.deck: list[FileEntry] = []
        self.current: FileEntry | None = None
        self.undo: list[UndoEntry] = []
        self.session = {"K": 0, "D": 0, "M": 0}
        self.seed = random.getrandbits(48)
        self.month_keys: list[str | None] = [None]
        self.scanning = False
        self.animating = False
        self.applying = False
        self.suppress = False
        self.review: ReviewDialog | None = None

        self._build()
        self._load_css()

        keys = Gtk.EventControllerKey()
        keys.set_propagation_phase(Gtk.PropagationPhase.CAPTURE)
        keys.connect("key-pressed", self._on_key)
        self.add_controller(keys)
        self.connect("close-request", self._on_close)

        last = self.store.get("lastFolder")
        if last and os.path.isdir(last):
            self.open_folder(last)
        else:
            self._message("Choose a folder to clean up",
                          "SwipeSort shows its files one at a time. Keep, delete or move each one with a key.",
                          "Open folder…", self.choose_folder)

    # =====================================================================================
    # Layout
    # =====================================================================================

    def _build(self):
        view = Adw.ToolbarView()
        header = Adw.HeaderBar()
        open_btn = Gtk.Button(icon_name="folder-open-symbolic", tooltip_text="Open folder (Ctrl+O)")
        open_btn.connect("clicked", lambda *_: self.choose_folder())
        header.pack_start(open_btn)
        self.title = Adw.WindowTitle(title="SwipeSort", subtitle="")
        header.set_title_widget(self.title)

        menu = Gio.Menu()
        menu.append("Re-read folder (F5)", "win.rescan")
        menu.append("Show file in its folder", "win.show-in-folder")
        menu.append("Reset kept files in this folder…", "win.reset-kept")
        menu.append("Keyboard shortcuts (F1)", "win.shortcuts")
        menu.append("About SwipeSort", "win.about")
        header.pack_end(Gtk.MenuButton(icon_name="open-menu-symbolic", menu_model=menu, tooltip_text="Menu"))
        self.review_btn = Gtk.Button(label="Review", tooltip_text="Review & apply (R)")
        self.review_btn.add_css_class("suggested-action")
        self.review_btn.connect("clicked", lambda *_: self.open_review())
        header.pack_end(self.review_btn)
        for name, fn in (("rescan", self.rescan), ("show-in-folder", self._show_in_folder),
                         ("reset-kept", self._reset_kept), ("shortcuts", self.show_shortcuts),
                         ("about", self._about)):
            action = Gio.SimpleAction.new(name, None)
            action.connect("activate", lambda *_a, f=fn: f())
            self.add_action(action)
        view.add_top_bar(header)

        # Filters
        bar = Gtk.Box(spacing=8, margin_start=12, margin_end=12, margin_bottom=6)
        self.subfolders = Gtk.CheckButton(label="Include subfolders", active=self.store.get("subfolders", False),
                                          focusable=False)
        self.subfolders.connect("toggled", self._on_subfolders)
        bar.append(self.subfolders)
        bar.append(Gtk.Box(hexpand=True))
        self.type_dd = self._dropdown(TYPE_FILTERS, self.store.get("type", 0), self._on_type)
        self.order_dd = self._dropdown(ORDERS, self.store.get("order", 0), self._on_order)
        self.month_dd = self._dropdown(["All dates"], 0, self._on_month)
        for dd in (self.type_dd, self.order_dd, self.month_dd):
            bar.append(dd)
        view.add_top_bar(bar)

        # Stage: the card, or a message
        self.viewer = Viewer()
        self.card = Card(self.viewer, self._on_card_swipe)
        self.card.set_margin_start(24)
        self.card.set_margin_end(24)
        self.card.set_margin_top(6)

        self.msg_title = Gtk.Label(wrap=True, justify=Gtk.Justification.CENTER)
        self.msg_title.add_css_class("title-1")
        self.msg_body = Gtk.Label(wrap=True, justify=Gtk.Justification.CENTER, max_width_chars=60)
        self.msg_body.add_css_class("dim-label")
        self.msg_button = Gtk.Button(halign=Gtk.Align.CENTER)
        self.msg_button.add_css_class("pill")
        self.msg_button.add_css_class("suggested-action")
        self.msg_button.connect("clicked", lambda *_: self._msg_action and self._msg_action())
        self._msg_action = None
        msg = Gtk.Box(orientation=Gtk.Orientation.VERTICAL, spacing=14, valign=Gtk.Align.CENTER)
        for w in (self.msg_title, self.msg_body, self.msg_button):
            msg.append(w)

        self.stage = Gtk.Stack(transition_type=Gtk.StackTransitionType.CROSSFADE, vexpand=True)
        self.stage.add_named(self.card, "card")
        self.stage.add_named(msg, "message")

        # File info under the card
        self.info = Gtk.Label(xalign=0.5, ellipsize=Pango.EllipsizeMode.MIDDLE, margin_top=8, selectable=False)
        self.info.add_css_class("file-info")

        # Buttons
        buttons = Gtk.Box(spacing=14, halign=Gtk.Align.CENTER, margin_top=10, margin_bottom=8)
        self.undo_btn = self._round("edit-undo-symbolic", "Undo (Z)", "undo", self.undo_last)
        self.delete_btn = self._round("user-trash-symbolic", "Delete (A / ←)", "delete", lambda: self.act("D"))
        self.move_btn = self._round("folder-symbolic", "Move to folder (W / ↑)", "move", self.open_move_picker)
        self.keep_btn = self._round("object-select-symbolic", "Keep (D / →)", "keep", lambda: self.act("K"))
        self.skip_btn = self._round("media-skip-forward-symbolic", "Skip for now (S / ↓)", "skip", self.skip)
        for b in (self.undo_btn, self.delete_btn, self.move_btn, self.keep_btn, self.skip_btn):
            buttons.append(b)
        self.delete_btn.set_size_request(72, 72)
        self.keep_btn.set_size_request(72, 72)

        self.status = Gtk.Label(margin_bottom=12)
        self.status.add_css_class("dim-label")

        content = Gtk.Box(orientation=Gtk.Orientation.VERTICAL)
        content.append(self.stage)
        content.append(self.info)
        content.append(buttons)
        content.append(self.status)
        view.set_content(content)

        self.toasts = Adw.ToastOverlay(child=view)
        self.set_content(self.toasts)

    def _dropdown(self, items, selected, handler) -> Gtk.DropDown:
        dd = Gtk.DropDown.new_from_strings(items)
        dd.set_selected(min(max(int(selected), 0), len(items) - 1))
        dd.set_focusable(False)
        dd.connect("notify::selected", handler)
        return dd

    def _round(self, icon, tip, css, fn) -> Gtk.Button:
        b = Gtk.Button(icon_name=icon, tooltip_text=tip, focusable=False, valign=Gtk.Align.CENTER)
        b.add_css_class("circular")
        b.add_css_class("action-" + css)
        b.set_size_request(56, 56)
        b.connect("clicked", lambda *_: fn())
        return b

    def _load_css(self):
        css = Gtk.CssProvider()
        css.load_from_path(os.path.join(os.path.dirname(__file__), "style.css"))
        Gtk.StyleContext.add_provider_for_display(Gdk.Display.get_default(), css,
                                                  Gtk.STYLE_PROVIDER_PRIORITY_APPLICATION)

    # =====================================================================================
    # Keyboard
    # =====================================================================================

    def _on_key(self, _ctl, keyval, _code, state):
        if self.get_visible_dialog() is not None:
            return False  # the dialog handles its own keys
        focus = self.get_focus()
        if isinstance(focus, (Gtk.Editable, Gtk.Text)):
            return False
        ctrl = bool(state & Gdk.ModifierType.CONTROL_MASK)
        k = Gdk.keyval_to_lower(keyval)
        if ctrl:
            if k == Gdk.KEY_o:
                self.choose_folder()
                return True
            return False
        if state & (Gdk.ModifierType.ALT_MASK | Gdk.ModifierType.SUPER_MASK):
            return False
        handlers = {
            Gdk.KEY_Left: lambda: self.act("D"), Gdk.KEY_a: lambda: self.act("D"),
            Gdk.KEY_Right: lambda: self.act("K"), Gdk.KEY_d: lambda: self.act("K"),
            Gdk.KEY_Up: self.open_move_picker, Gdk.KEY_w: self.open_move_picker,
            Gdk.KEY_Down: self.skip, Gdk.KEY_s: self.skip,
            Gdk.KEY_z: self.undo_last, Gdk.KEY_BackSpace: self.undo_last,
            Gdk.KEY_space: self.viewer.toggle_play, Gdk.KEY_m: self.viewer.toggle_mute,
            Gdk.KEY_Return: self._open_current, Gdk.KEY_KP_Enter: self._open_current,
            Gdk.KEY_r: self.open_review, Gdk.KEY_F5: self.rescan, Gdk.KEY_F1: self.show_shortcuts,
        }
        fn = handlers.get(k)
        if fn is None:
            return False
        fn()
        return True

    # =====================================================================================
    # Folder
    # =====================================================================================

    def choose_folder(self):
        if self.applying:
            return
        dialog = Gtk.FileDialog(title="Choose a folder to clean up")
        if self.root:
            dialog.set_initial_folder(Gio.File.new_for_path(self.root))

        def done(d, res):
            try:
                folder = d.select_folder_finish(res)
            except GLib.Error:
                return
            if folder and folder.get_path():
                self.open_folder(folder.get_path())

        dialog.select_folder(self, None, done)

    def open_folder(self, folder: str):
        folder = os.path.abspath(folder)
        self.root = folder
        self.store.set("lastFolder", folder)
        self.title.set_title("SwipeSort — " + (os.path.basename(folder.rstrip("/")) or folder))
        self.title.set_subtitle(relative(folder, None))
        self.undo.clear()
        self._scan()

    def rescan(self):
        if self.root and not self.applying:
            self._scan()

    def _scan(self):
        folder = self.root
        recursive = self.subfolders.get_active()
        self.scanning = True
        self.current = None
        self.viewer.show(None)
        self._message("Reading the folder…", "", None, None)
        self._update_buttons()

        def work():
            try:
                result = scan(folder, recursive)
                error = None
            except OSError as e:
                result, error = None, e
            GLib.idle_add(finish, result, error)

        def finish(result, error):
            if folder != self.root:
                return False  # another folder was opened meanwhile
            self.scanning = False
            if error is not None:
                self._message("Can't read this folder", str(error), "Choose another folder", self.choose_folder)
                return False
            self.all, self.folders = result.files, result.folders
            # Files that vanished can't be undone any more.
            present = {f.path for f in self.all}
            self.undo = [u for u in self.undo if u.file.path in present or u.action == "K"]
            self._rebuild_months()
            self._rebuild_deck()
            return False

        threading.Thread(target=work, daemon=True).start()

    # =====================================================================================
    # The stack of files
    # =====================================================================================

    def _waiting(self, f: FileEntry) -> bool:
        return not self.store.is_kept(f.path) and not self.store.is_queued(f.path)

    def _rebuild_months(self):
        selected = self.month_keys[self.month_dd.get_selected()] if self.month_dd.get_selected() < len(
            self.month_keys) else None
        t = self.type_dd.get_selected()
        waiting = [f for f in self.all if self._waiting(f) and matches_type(f, t)]
        counts: dict[str, int] = {}
        for f in waiting:
            counts[f.month] = counts.get(f.month, 0) + 1
        keys: list[str | None] = [None]
        labels = [f"All dates ({fmt_count(len(waiting))})"]
        for key in sorted(counts, reverse=True):
            keys.append(key)
            labels.append(datetime.strptime(key, "%Y-%m").strftime("%B %Y") + f"  ({fmt_count(counts[key])})")
        self.suppress = True
        self.month_keys = keys
        self.month_dd.set_model(Gtk.StringList.new(labels))
        self.month_dd.set_selected(keys.index(selected) if selected in keys else 0)
        self.suppress = False

    def _rebuild_deck(self, keep_on_top: FileEntry | None = None):
        if self.root is None or self.scanning:
            return
        t = self.type_dd.get_selected()
        i = self.month_dd.get_selected()
        month = self.month_keys[i] if i < len(self.month_keys) else None
        files = [f for f in self.all if self._waiting(f) and matches_type(f, t) and (month is None or f.month == month)]
        self.deck = ordered(files, self.order_dd.get_selected(), self.seed)
        if keep_on_top is not None and keep_on_top in self.deck:
            self.deck.remove(keep_on_top)
            self.deck.insert(0, keep_on_top)
        self._show_current()

    def _show_current(self):
        self.card.set_offset(0, 0)
        self.current = self.deck[0] if self.deck else None
        self.viewer.show(self.current)
        if self.current is None:
            if self.root is None:
                pass
            elif any(self._waiting(f) for f in self.all):
                self._message("Nothing matches these filters",
                              "Other files are still waiting — change the type or month at the top.", None, None)
            else:
                s = self.session
                body = (f"This session: kept {fmt_count(s['K'])} · to delete {fmt_count(s['D'])} · "
                        f"to move {fmt_count(s['M'])}")
                if self.store.queue:
                    self._message("All caught up!", body + "\n\nOpen Review to apply your changes.",
                                  "Review & apply", self.open_review)
                else:
                    self._message("All caught up!", body, "Open another folder", self.choose_folder)
            self.info.set_label("")
        else:
            self.stage.set_visible_child_name("card")
            f = self.current
            where = relative(f.folder, self.root)
            when = datetime.fromtimestamp(f.modified).strftime("%-d %b %Y")
            self.info.set_label(f"{f.name}   ·   {f.kind.value} · {fmt_size(f.size)} · {when}   ·   {where}")
            self.info.set_tooltip_text(f.path)
            self.viewer.preload(self.deck[1:1 + PRELOAD])
        self._update_buttons()

    def _busy(self) -> bool:
        return self.animating or self.applying or self.scanning

    def act(self, action: str, target: str | None = None, file: FileEntry | None = None):
        """Keep (K), delete (D) or move (M, to [target]) [file]. Only queued: nothing changes yet."""
        if self._busy():
            return
        file = file or self.current
        if file is None or file is not self.current:
            return  # only ever act on the card that is on screen
        if action == "K":
            self.store.add_kept(file.path)
        else:
            self.store.add_queue(QueueItem(path=file.path, is_delete=action == "D", size=file.size, target=target))
        self.session[action] += 1
        self.undo.append(UndoEntry(file, action))
        self.deck.remove(file)
        self.animating = True
        self.viewer.stop_media()

        def done():
            self.animating = False
            self._show_current()

        self.card.fly_off(action, done)
        label = {"K": "Kept", "D": "Queued to delete", "M": "Queued to move"}[action]
        self._toast(f"{label}: {file.name}")

    def _on_card_swipe(self, action: str):
        if action == "M":
            self.open_move_picker()
        else:
            self.act(action)

    def undo_last(self):
        if self._busy() or not self.undo:
            return
        u = self.undo.pop()
        if u.action == "K":
            self.store.remove_kept(u.file.path)
        else:
            self.store.remove_queue(u.file.path)
        self.session[u.action] = max(0, self.session[u.action] - 1)
        if u.file in self.deck:
            self.deck.remove(u.file)
        self.deck.insert(0, u.file)
        self._show_current()
        self._toast("Undone")

    def skip(self):
        if self._busy() or len(self.deck) < 2:
            return
        self.deck.append(self.deck.pop(0))
        self._show_current()

    def _open_current(self):
        if self.current:
            open_externally(self.current.path, self)

    def _show_in_folder(self):
        if self.current:
            show_in_folder(self.current.path, self)

    # =====================================================================================
    # Move, review, apply
    # =====================================================================================

    def open_move_picker(self):
        if self._busy() or self.current is None:
            return
        file = self.current

        def picked(target: str):
            self.store.add_recent_folder(target)
            self.act("M", target, file)

        self.card.enabled = False
        picker = MovePicker(self.root, self.folders, self.store.recent_folders, file.folder, picked)
        picker.connect("closed", lambda *_: setattr(self.card, "enabled", True))
        picker.present(self)

    def open_review(self):
        if self.applying or self.get_visible_dialog() is not None:
            return
        self.viewer.stop_media()
        review = ReviewDialog(self.store, self.root, self._unqueue, self._confirm_apply)
        review.connect("closed", lambda *_: self._review_closed())
        self.review = review
        review.present(self)

    def _review_closed(self):
        self.review = None
        if not self.applying:
            self._rebuild_months()
            self._rebuild_deck(self.current)

    def _unqueue(self, paths: list[str]):
        for p in paths:
            self.store.remove_queue(p, save=False)
        self.store.save_queue()
        # Those files come back into the stack; their undo steps no longer apply.
        gone = set(paths)
        self.undo = [u for u in self.undo if u.file.path not in gone]

    def _confirm_apply(self):
        q = self.store.queue
        if not q:
            return
        deletes = [i for i in q if i.is_delete]
        moves = [i for i in q if not i.is_delete]
        lines = []
        if moves:
            lines.append(f"Move {fmt_count(len(moves))} file(s) into their new folders.")
        if deletes:
            lines.append(f"Move {fmt_count(len(deletes))} file(s) to the Trash "
                         f"(frees about {fmt_size(sum(i.size for i in deletes))} once the Trash is emptied).")
        lines.append("You can get deleted files back from the Trash.")
        dialog = Adw.AlertDialog(heading="Apply changes?", body="\n\n".join(lines))
        dialog.add_response("cancel", "Cancel")
        dialog.add_response("apply", "Apply")
        dialog.set_response_appearance("apply", Adw.ResponseAppearance.DESTRUCTIVE)
        dialog.set_default_response("cancel")
        dialog.set_close_response("cancel")
        dialog.connect("response", lambda _d, r: r == "apply" and self._apply())
        dialog.present(self.review or self)

    def _apply(self):
        self.applying = True
        self.viewer.stop_media()
        self.viewer.show(None)
        self._update_buttons()
        if self.review:
            self.review.set_busy("Starting…")
        ops = applier.GioFileOps()

        def progress(text):
            GLib.idle_add(lambda: (self.review and self.review.set_busy(text), False)[1])

        def work():
            try:
                result = applier.apply_queue(self.store, ops, progress)
            except Exception as e:  # noqa: BLE001
                result = applier.ApplyResult(failed=[f"Apply stopped: {e}"])
            GLib.idle_add(lambda: (self._after_apply(result, ops), False)[1])

        threading.Thread(target=work, daemon=True).start()

    def _after_apply(self, result: applier.ApplyResult, ops):
        if not result.no_trash:
            self._finish_apply(result)
            return
        n = len(result.no_trash)
        dialog = Adw.AlertDialog(
            heading=f"{fmt_count(n)} file(s) can't go to the Trash",
            body="They are on a drive without a Trash (a USB stick, SD card or network folder). "
                 "Deleting them is permanent — they can't be brought back.\n\nDelete them for good?",
        )
        dialog.add_response("keep", "Keep them queued")
        dialog.add_response("delete", "Delete for good")
        dialog.set_response_appearance("delete", Adw.ResponseAppearance.DESTRUCTIVE)
        dialog.set_default_response("keep")
        dialog.set_close_response("keep")

        def response(_d, r):
            if r != "delete":
                self._finish_apply(result)
                return
            items = list(result.no_trash)

            def work():
                applier.delete_for_good(self.store, ops, items, result)
                GLib.idle_add(lambda: (self._finish_apply(result), False)[1])

            threading.Thread(target=work, daemon=True).start()

        dialog.connect("response", response)
        dialog.present(self.review or self)

    def _finish_apply(self, result: applier.ApplyResult):
        self.applying = False
        self.undo.clear()  # applied changes can't be undone from here
        parts = [f"Moved to the Trash: {fmt_count(result.deleted - result.permanent)}",
                 f"Moved: {fmt_count(result.moved)}"]
        if result.permanent:
            parts.append(f"Deleted for good: {fmt_count(result.permanent)}")
        parts.append(f"Frees about {fmt_size(result.freed)}")
        body = " · ".join(parts)
        if result.no_trash:
            body += f"\n\n{fmt_count(len(result.no_trash))} file(s) without a Trash are still queued."
        if result.failed:
            body += "\n\nThese could not be changed and were taken out of the queue:\n" + "\n".join(result.failed[:12])
            if len(result.failed) > 12:
                body += f"\n…and {len(result.failed) - 12} more"
        dialog = Adw.AlertDialog(heading="Done", body=body)
        dialog.add_response("ok", "OK")
        parent = self.review or self
        if self.review:
            self.review.set_busy(None)
            self.review.fill()
        dialog.present(parent)
        self.rescan()

    # =====================================================================================
    # Menu items
    # =====================================================================================

    def _reset_kept(self):
        if not self.root:
            return
        dialog = Adw.AlertDialog(heading="Reset kept files?",
                                 body=f"Every file you kept inside “{relative(self.root, None)}” "
                                      f"will be shown again.")
        dialog.add_response("cancel", "Cancel")
        dialog.add_response("reset", "Reset")
        dialog.set_close_response("cancel")

        def response(_d, r):
            if r == "reset":
                n = self.store.remove_kept_under(self.root)
                self.undo = [u for u in self.undo if u.action != "K"]
                self._toast(f"{fmt_count(n)} file(s) will be shown again")
                self._rebuild_months()
                self._rebuild_deck()

        dialog.connect("response", response)
        dialog.present(self)

    def show_shortcuts(self):
        if self.get_visible_dialog() is not None:
            return
        grid = Gtk.Grid(column_spacing=24, row_spacing=10, margin_top=12, margin_bottom=18,
                        margin_start=18, margin_end=18)
        for row, (k, text) in enumerate(SHORTCUTS):
            key = Gtk.Label(label=k, xalign=1)
            key.add_css_class("keycap-label")
            grid.attach(key, 0, row, 1, 1)
            grid.attach(Gtk.Label(label=text, xalign=0), 1, row, 1, 1)
        note = Gtk.Label(wrap=True, xalign=0, margin_start=18, margin_end=18, margin_bottom=18,
                         label="Nothing is deleted or moved while you go through the files. Open Review (R), "
                               "take out anything you changed your mind about, then press Apply. "
                               "Deleted files go to the Trash.")
        note.add_css_class("dim-label")
        box = Gtk.Box(orientation=Gtk.Orientation.VERTICAL)
        box.append(grid)
        box.append(note)
        view = Adw.ToolbarView(content=box)
        view.add_top_bar(Adw.HeaderBar())
        Adw.Dialog(title="Keys", child=view, content_width=560).present(self)

    def _about(self):
        about = Adw.AboutDialog(application_name="SwipeSort", application_icon=APP_ID, version="1.0",
                                comments="Go through a folder one file at a time: keep, delete or move.\n"
                                         "Works offline. Deleted files go to the Trash.",
                                developers=["joedanields", "Mirdula18"])
        about.present(self)

    # =====================================================================================
    # Helpers
    # =====================================================================================

    def _on_subfolders(self, button):
        self.store.set("subfolders", button.get_active())
        self.rescan()

    def _on_type(self, dd, _pspec):
        self.store.set("type", dd.get_selected())
        if not self.suppress and not self.scanning:
            self._rebuild_months()
            self._rebuild_deck()

    def _on_order(self, dd, _pspec):
        self.store.set("order", dd.get_selected())
        if not self.suppress:
            self._rebuild_deck()

    def _on_month(self, _dd, _pspec):
        if not self.suppress:
            self._rebuild_deck()

    def _message(self, title, body, button, action):
        self.msg_title.set_label(title)
        self.msg_body.set_label(body)
        self.msg_body.set_visible(bool(body))
        self.msg_button.set_visible(button is not None)
        if button:
            self.msg_button.set_label(button)
        self._msg_action = action
        self.stage.set_visible_child_name("message")

    def _update_buttons(self):
        has = self.current is not None and not self.applying and not self.scanning
        for b in (self.delete_btn, self.keep_btn, self.move_btn):
            b.set_sensitive(has)
        self.skip_btn.set_sensitive(has and len(self.deck) > 1)
        self.undo_btn.set_sensitive(bool(self.undo) and not self.applying)
        n = len(self.store.queue)
        self.review_btn.set_label(f"Review ({fmt_count(n)})" if n else "Review")
        self.review_btn.set_sensitive(not self.applying)
        if self.root is None:
            self.status.set_label("")
        elif self.scanning:
            self.status.set_label("Reading…")
        else:
            self.status.set_label(f"{fmt_count(len(self.deck))} left   ·   {fmt_count(n)} queued for Review")

    def _toast(self, text: str):
        # One toast at a time: quick key presses replace it instead of queueing up.
        if getattr(self, "_last_toast", None) is not None:
            self._last_toast.dismiss()
        self._last_toast = Adw.Toast(title=text, timeout=2)
        self.toasts.add_toast(self._last_toast)

    def _on_close(self, *_):
        if self.applying:
            return True  # don't quit halfway through Apply
        if not self.is_maximized():
            self.store.set("width", self.get_width())
            self.store.set("height", self.get_height())
        self.store.set("maximized", self.is_maximized())
        self.viewer.stop_media()
        return False


class App(Adw.Application):
    def __init__(self):
        super().__init__(application_id=APP_ID, flags=Gio.ApplicationFlags.DEFAULT_FLAGS)
        GLib.set_application_name("SwipeSort")

    def do_startup(self):
        Adw.Application.do_startup(self)
        # Dark, like the phone apps: photos look best on a dark background.
        Adw.StyleManager.get_default().set_color_scheme(Adw.ColorScheme.FORCE_DARK)
        self.set_accels_for_action("window.close", ["<Control>w"])
        self.set_accels_for_action("app.quit", ["<Control>q"])
        quit_action = Gio.SimpleAction.new("quit", None)
        quit_action.connect("activate", lambda *_: [w.close() for w in self.get_windows()])
        self.add_action(quit_action)

    def do_activate(self):
        win = self.get_active_window() or MainWindow(self)
        win.present()


def main() -> int:
    return App().run(sys.argv)
