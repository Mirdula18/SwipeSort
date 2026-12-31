"""Shows one file: photo, video/audio, PDF pages, Office text/table, text, or its icon.

Photos and PDF pages are decoded on background threads; the next few files are pre-loaded
so the next card appears at once.
"""

from __future__ import annotations

import os
import threading
from collections import OrderedDict
from concurrent.futures import ThreadPoolExecutor

import gi

gi.require_version("Gtk", "4.0")
gi.require_version("Gdk", "4.0")
gi.require_version("GdkPixbuf", "2.0")
gi.require_version("Adw", "1")
from gi.repository import Adw, Gdk, GdkPixbuf, Gio, GLib, Gtk, Pango

from . import docs
from .files import FileEntry, Kind, fmt_size

try:
    gi.require_version("Poppler", "0.18")
    import cairo
    from gi.repository import Poppler
except (ValueError, ImportError):
    Poppler = None

MAX_IMAGE_SIDE = 2560
PDF_PAGES = 4
TEXT_BYTES = 256 * 1024
CACHE_SIZE = 16


# ---- Decoding (background threads, no widgets) -------------------------------------------

class Decoded:
    """Pixel data ready to become a Gdk.Texture on the main thread."""

    def __init__(self, width, height, fmt, data: bytes, stride):
        self.width, self.height, self.fmt, self.data, self.stride = width, height, fmt, data, stride

    def texture(self) -> Gdk.Texture:
        return Gdk.MemoryTexture.new(self.width, self.height, self.fmt, GLib.Bytes.new(self.data), self.stride)


def _decode_image(path: str) -> Decoded:
    pix = GdkPixbuf.Pixbuf.new_from_file(path)
    pix = pix.apply_embedded_orientation() or pix  # photos taken sideways show the right way up
    w, h = pix.get_width(), pix.get_height()
    scale = min(1.0, MAX_IMAGE_SIDE / max(w, h))
    if scale < 1.0:
        pix = pix.scale_simple(max(1, int(w * scale)), max(1, int(h * scale)), GdkPixbuf.InterpType.BILINEAR)
    fmt = Gdk.MemoryFormat.R8G8B8A8 if pix.get_has_alpha() else Gdk.MemoryFormat.R8G8B8
    return Decoded(pix.get_width(), pix.get_height(), fmt, pix.read_pixel_bytes().get_data(), pix.get_rowstride())


def _decode_pdf(path: str) -> tuple[list[Decoded], int]:
    doc = Poppler.Document.new_from_file(Gio.File.new_for_path(path).get_uri(), None)
    pages = []
    for i in range(min(PDF_PAGES, doc.get_n_pages())):
        page = doc.get_page(i)
        pw, ph = page.get_size()
        scale = 1400 / max(pw, ph)
        w, h = int(pw * scale), int(ph * scale)
        surface = cairo.ImageSurface(cairo.FORMAT_ARGB32, w, h)
        ctx = cairo.Context(surface)
        ctx.set_source_rgb(1, 1, 1)
        ctx.paint()
        ctx.scale(scale, scale)
        page.render(ctx)
        surface.flush()
        fmt = Gdk.MemoryFormat.B8G8R8A8_PREMULTIPLIED  # cairo ARGB32 on a little-endian PC
        pages.append(Decoded(w, h, fmt, bytes(surface.get_data()), surface.get_stride()))
    return pages, doc.get_n_pages()


def _read_text(path: str) -> str:
    with open(path, "rb") as f:
        raw = f.read(TEXT_BYTES)
    text = raw.decode("utf-8", errors="replace")
    if len(raw) == TEXT_BYTES:
        text += "\n\n… (only the beginning is shown)"
    return text


class Loader:
    """Decodes files in the background and keeps the last few results."""

    def __init__(self):
        self.pool = ThreadPoolExecutor(max_workers=3, thread_name_prefix="swipesort-load")
        self.lock = threading.Lock()
        self.cache: OrderedDict[str, object] = OrderedDict()
        self.pending: dict[str, list] = {}

    @staticmethod
    def _work(entry: FileEntry):
        kind = entry.kind
        if kind is Kind.IMAGE:
            return _decode_image(entry.path)
        if entry.ext == ".pdf" and Poppler is not None:
            return _decode_pdf(entry.path)
        if kind is Kind.TEXT:
            return _read_text(entry.path)
        if kind is Kind.DOCUMENT or entry.ext in (".zip", ".jar", ".apk"):
            return docs.read(entry.path, entry.ext)
        return None

    @staticmethod
    def wants(entry: FileEntry) -> bool:
        return entry.kind in (Kind.IMAGE, Kind.TEXT, Kind.DOCUMENT) or entry.ext in (".zip", ".jar", ".apk")

    def get(self, entry: FileEntry, callback=None):
        """Cached result, or None; [callback(result)] runs on the main thread once decoded."""
        key = f"{entry.path}\0{entry.modified}"
        with self.lock:
            if key in self.cache:
                self.cache.move_to_end(key)
                return self.cache[key]
            waiting = self.pending.get(key)
            if waiting is not None:
                if callback:
                    waiting.append(callback)
                return None
            self.pending[key] = [callback] if callback else []

        def run():
            try:
                result = self._work(entry)
            except Exception as e:  # noqa: BLE001 - shown as "can't preview"
                result = e
            GLib.idle_add(done, result)

        def done(result):
            with self.lock:
                self.cache[key] = result
                while len(self.cache) > CACHE_SIZE:
                    self.cache.popitem(last=False)
                callbacks = self.pending.pop(key, [])
            for cb in callbacks:
                cb(result)
            return False

        self.pool.submit(run)
        return None

    def forget(self, path: str) -> None:
        with self.lock:
            for key in [k for k in self.cache if k.split("\0", 1)[0] == path]:
                del self.cache[key]


# ---- The preview widget -------------------------------------------------------------------

class Viewer(Gtk.Box):
    def __init__(self):
        super().__init__(orientation=Gtk.Orientation.VERTICAL)
        self.add_css_class("viewer")
        self.set_hexpand(True)
        self.set_vexpand(True)
        self.loader = Loader()
        self.entry: FileEntry | None = None
        self.media: Gtk.MediaFile | None = None
        self.muted = False
        self._content: Gtk.Widget | None = None

    # ---- Public ------------------------------------------------------------------------

    def show(self, entry: FileEntry | None) -> None:
        self.stop_media()
        self.entry = entry
        if entry is None:
            self._set(None)
            return
        kind = entry.kind
        if kind in (Kind.VIDEO, Kind.AUDIO):
            self._show_media(entry)
        elif self.loader.wants(entry):
            cached = self.loader.get(entry, lambda result, e=entry: self._loaded(e, result))
            if cached is not None:
                self._loaded(entry, cached)
            else:
                spinner = Adw.Spinner(width_request=48, height_request=48,
                                      halign=Gtk.Align.CENTER, valign=Gtk.Align.CENTER, vexpand=True)
                self._set(spinner)
        else:
            self._show_icon(entry, None)

    def preload(self, entries: list[FileEntry]) -> None:
        for e in entries:
            if self.loader.wants(e):
                self.loader.get(e)

    def toggle_play(self) -> None:
        if self.media:
            self.media.set_playing(not self.media.get_playing())

    def toggle_mute(self) -> None:
        self.muted = not self.muted
        if self.media:
            self.media.set_muted(self.muted)

    def stop_media(self) -> None:
        """Lets go of the open video/song (before the file is moved or deleted)."""
        if self.media:
            self.media.set_playing(False)
            self.media.clear()
            self.media = None

    # ---- Internals ---------------------------------------------------------------------

    def _set(self, widget: Gtk.Widget | None) -> None:
        if self._content is not None:
            self.remove(self._content)
        self._content = widget
        if widget is not None:
            widget.set_vexpand(True)
            self.append(widget)

    def _loaded(self, entry: FileEntry, result) -> None:
        if self.entry is not entry:
            return  # the user moved on meanwhile
        if isinstance(result, Exception) or result is None:
            self._show_icon(entry, None if result is None else f"Can't preview this file ({result})")
        elif isinstance(result, Decoded):
            pic = Gtk.Picture.new_for_paintable(result.texture())
            pic.set_content_fit(Gtk.ContentFit.CONTAIN)
            pic.set_can_shrink(True)
            pic.add_css_class("photo")
            self._set(pic)
        elif isinstance(result, tuple):
            self._show_pdf(entry, *result)
        elif isinstance(result, str):
            self._show_text(result, monospace=True)
        elif isinstance(result, docs.Preview):
            if result.rows is not None:
                self._show_table(result)
            elif result.text:
                self._show_text(result.text, monospace=False, note=result.note)
            else:
                self._show_icon(entry, result.note or "This file is empty")

    def _show_media(self, entry: FileEntry) -> None:
        media = Gtk.MediaFile.new_for_filename(entry.path)
        media.set_muted(self.muted)
        media.set_loop(True)
        self.media = media
        video = Gtk.Video(media_stream=media, autoplay=True, focusable=False)
        if entry.kind is Kind.AUDIO:
            box = Gtk.Box(orientation=Gtk.Orientation.VERTICAL, spacing=18, valign=Gtk.Align.CENTER)
            icon = Gtk.Image.new_from_icon_name("audio-x-generic-symbolic")
            icon.set_pixel_size(128)
            icon.add_css_class("dim-label")
            box.append(icon)
            controls = Gtk.MediaControls(media_stream=media, width_request=420, halign=Gtk.Align.CENTER)
            box.append(controls)
            media.play()
            self._set(box)
        else:
            self._set(video)

    def _show_pdf(self, entry: FileEntry, pages: list[Decoded], total: int) -> None:
        box = Gtk.Box(orientation=Gtk.Orientation.VERTICAL, spacing=16, margin_top=16, margin_bottom=16)
        for p in pages:
            pic = Gtk.Picture.new_for_paintable(p.texture())
            pic.set_content_fit(Gtk.ContentFit.SCALE_DOWN)
            pic.set_can_shrink(True)
            pic.set_size_request(-1, 600)
            pic.add_css_class("page")
            box.append(pic)
        if total > len(pages):
            more = Gtk.Label(label=f"{total - len(pages)} more pages — press Enter to open the whole PDF")
            more.add_css_class("dim-label")
            box.append(more)
        if not pages:
            self._show_icon(entry, "This PDF has no pages")
            return
        self._set(Gtk.ScrolledWindow(child=box, hscrollbar_policy=Gtk.PolicyType.NEVER))

    def _show_text(self, text: str, monospace: bool, note: str = "") -> None:
        view = Gtk.TextView(editable=False, cursor_visible=False, wrap_mode=Gtk.WrapMode.WORD_CHAR,
                            monospace=monospace, top_margin=18, bottom_margin=18, left_margin=22,
                            right_margin=22, focusable=False)
        view.get_buffer().set_text(text)
        view.add_css_class("doc")
        scroller = Gtk.ScrolledWindow(child=view)
        if note:
            box = Gtk.Box(orientation=Gtk.Orientation.VERTICAL)
            label = Gtk.Label(label=note, xalign=0, margin_start=12, margin_top=6, margin_bottom=6)
            label.add_css_class("dim-label")
            box.append(label)
            scroller.set_vexpand(True)
            box.append(scroller)
            self._set(box)
        else:
            self._set(scroller)

    def _show_table(self, preview: docs.Preview) -> None:
        grid = Gtk.Grid(column_spacing=1, row_spacing=1, margin_top=8, margin_start=8, margin_end=8)
        grid.add_css_class("sheet")
        for r, row in enumerate(preview.rows[:120]):
            for c, value in enumerate(row[:16]):
                label = Gtk.Label(label=value, xalign=0, max_width_chars=28, ellipsize=Pango.EllipsizeMode.END)
                label.add_css_class("cell")
                if r == 0:
                    label.add_css_class("heading")
                grid.attach(label, c, r, 1, 1)
        box = Gtk.Box(orientation=Gtk.Orientation.VERTICAL)
        if preview.note:
            note = Gtk.Label(label=preview.note, xalign=0, margin_start=12, margin_top=6)
            note.add_css_class("dim-label")
            box.append(note)
        if not preview.rows:
            empty = Gtk.Label(label="The first sheet is empty", vexpand=True)
            empty.add_css_class("dim-label")
            box.append(empty)
        else:
            scroller = Gtk.ScrolledWindow(child=grid, vexpand=True)
            box.append(scroller)
        self._set(box)

    def _show_icon(self, entry: FileEntry, message: str | None) -> None:
        box = Gtk.Box(orientation=Gtk.Orientation.VERTICAL, spacing=14, valign=Gtk.Align.CENTER)
        content_type, _ = Gio.content_type_guess(entry.path, None)
        icon = Gtk.Image.new_from_gicon(Gio.content_type_get_icon(content_type))
        icon.set_pixel_size(128)
        box.append(icon)
        desc = Gio.content_type_get_description(content_type)
        label = Gtk.Label(label=f"{desc} · {fmt_size(entry.size)}", wrap=True)
        label.add_css_class("title-4")
        box.append(label)
        if message:
            m = Gtk.Label(label=message, wrap=True, max_width_chars=60)
            m.add_css_class("dim-label")
            box.append(m)
        hint = Gtk.Label(label="Press Enter to open it in its own program")
        hint.add_css_class("dim-label")
        box.append(hint)
        self._set(box)


def file_exists(path: str) -> bool:
    return os.path.lexists(path)
