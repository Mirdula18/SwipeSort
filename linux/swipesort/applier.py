"""Carries out the queue (Review -> Apply). The ONLY code that moves or deletes the user's files.

Moves first, then deletes. Deletes go to the desktop Trash (recoverable). A file whose drive has
no Trash (some USB sticks, network folders) is NOT deleted here: it stays queued and is reported
in ApplyResult.no_trash, so the window can ask the user before deleting those for good.
"""

from __future__ import annotations

import os
from collections.abc import Callable
from dataclasses import dataclass, field
from typing import Protocol

from .store import QueueItem, Store


class TrashUnsupported(Exception):
    """This file's drive has no Trash."""


class FileOps(Protocol):
    def move(self, src: str, dest: str) -> None: ...

    def trash(self, path: str) -> None: ...

    def delete_for_good(self, path: str) -> None: ...


class GioFileOps:
    """The real operations, through GLib/GIO (the same code the Files app uses)."""

    def __init__(self):
        from gi.repository import Gio, GLib  # imported here so the tests need no GTK

        self.Gio, self.GLib = Gio, GLib

    def move(self, src: str, dest: str) -> None:
        Gio = self.Gio
        # No OVERWRITE flag: if [dest] appeared meanwhile, this fails instead of replacing it.
        Gio.File.new_for_path(src).move(
            Gio.File.new_for_path(dest), Gio.FileCopyFlags.NOFOLLOW_SYMLINKS | Gio.FileCopyFlags.ALL_METADATA,
            None, None, None,
        )

    def trash(self, path: str) -> None:
        try:
            self.Gio.File.new_for_path(path).trash(None)
        except self.GLib.Error as e:
            if e.matches(self.Gio.io_error_quark(), self.Gio.IOErrorEnum.NOT_SUPPORTED):
                raise TrashUnsupported(e.message) from e
            raise OSError(e.message) from e

    def delete_for_good(self, path: str) -> None:
        os.remove(path)


@dataclass
class ApplyResult:
    moved: int = 0
    deleted: int = 0
    freed: int = 0
    permanent: int = 0
    failed: list[str] = field(default_factory=list)
    """Queued deletes whose drive has no Trash. Still queued: ask before deleting them for good."""
    no_trash: list[QueueItem] = field(default_factory=list)


def free_name(folder: str, file_name: str) -> str:
    """[folder]/[file_name], or "name (2).ext", "name (3).ext"… if that is taken."""
    dest = os.path.join(folder, file_name)
    if not os.path.lexists(dest):
        return dest
    stem, ext = os.path.splitext(file_name)
    i = 2
    while True:
        dest = os.path.join(folder, f"{stem} ({i}){ext}")
        if not os.path.lexists(dest):
            return dest
        i += 1


Progress = Callable[[str], None]


def apply_queue(store: Store, ops: FileOps, progress: Progress = lambda _: None) -> ApplyResult:
    result = ApplyResult()
    items = list(store.queue)
    moves = [q for q in items if not q.is_delete]
    deletes = [q for q in items if q.is_delete]

    for i, m in enumerate(moves, 1):
        progress(f"Moving {i:,} of {len(moves):,}…")
        name = os.path.basename(m.path)
        try:
            if not os.path.isfile(m.path):
                raise FileNotFoundError("the file is no longer there")
            if not m.target:
                raise ValueError("no destination folder")
            if os.path.dirname(m.path) == os.path.normpath(m.target):
                raise ValueError("it is already in that folder")
            os.makedirs(m.target, exist_ok=True)
            dest = free_name(m.target, name)
            ops.move(m.path, dest)
            store.add_kept(dest)  # it has been sorted: don't show it again
            result.moved += 1
        except Exception as e:  # noqa: BLE001 - every failure is reported to the user
            result.failed.append(f"{name} — {e}")
        # Done or failed: either way it leaves the queue.
        store.remove_queue(m.path, save=False)
    store.save_queue()

    for i, d in enumerate(deletes, 1):
        progress(f"Moving to the Trash: {i:,} of {len(deletes):,}…")
        name = os.path.basename(d.path)
        try:
            if not os.path.lexists(d.path):
                raise FileNotFoundError("the file is no longer there")
            ops.trash(d.path)
            result.deleted += 1
            result.freed += d.size
        except TrashUnsupported:
            result.no_trash.append(d)
            continue  # stays queued
        except Exception as e:  # noqa: BLE001
            result.failed.append(f"{name} — {e}")
        store.remove_queue(d.path, save=False)
    store.save_queue()
    return result


def delete_for_good(store: Store, ops: FileOps, items: list[QueueItem], result: ApplyResult,
                    progress: Progress = lambda _: None) -> None:
    """Only after the user said yes to "these can't go to the Trash, delete them for good?"."""
    for i, d in enumerate(items, 1):
        progress(f"Deleting {i:,} of {len(items):,}…")
        try:
            ops.delete_for_good(d.path)
            result.deleted += 1
            result.permanent += 1
            result.freed += d.size
        except Exception as e:  # noqa: BLE001
            result.failed.append(f"{os.path.basename(d.path)} — {e}")
        store.remove_queue(d.path, save=False)
    store.save_queue()
    result.no_trash = []
