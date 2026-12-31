"""Everything SwipeSort remembers, in ~/.local/share/swipesort (or $SWIPESORT_DATA for tests).

  kept.jsonl     files you kept (never shown again), one JSON string per line
  queue.json     queued deletes and moves
  settings.json  last folder, filters, recent move folders

Every rewrite goes to a temporary file first and then replaces the old one, so a crash
or power cut never leaves a half-written queue behind.
"""

from __future__ import annotations

import json
import os
from dataclasses import asdict, dataclass

MAX_RECENT = 5


def data_dir() -> str:
    d = os.environ.get("SWIPESORT_DATA") or os.path.join(
        os.environ.get("XDG_DATA_HOME") or os.path.expanduser("~/.local/share"), "swipesort"
    )
    os.makedirs(d, exist_ok=True)
    return d


def _write_atomic(path: str, text: str) -> None:
    tmp = path + ".tmp"
    with open(tmp, "w", encoding="utf-8") as f:
        f.write(text)
        f.flush()
        os.fsync(f.fileno())
    os.replace(tmp, path)


@dataclass
class QueueItem:
    """A queued delete or move. Nothing happens to the file until Apply in Review."""

    path: str
    is_delete: bool
    size: int = 0
    target: str | None = None  # destination folder of a move


class Store:
    def __init__(self, directory: str | None = None):
        self.dir = directory or data_dir()
        os.makedirs(self.dir, exist_ok=True)
        self.kept_file = os.path.join(self.dir, "kept.jsonl")
        self.queue_file = os.path.join(self.dir, "queue.json")
        self.settings_file = os.path.join(self.dir, "settings.json")
        self.kept: set[str] = set()
        self.queue: list[QueueItem] = []
        self._queued: dict[str, QueueItem] = {}
        self.settings: dict = {}
        self._load()

    # ---- Loading ---------------------------------------------------------------------

    def _load(self) -> None:
        try:
            with open(self.kept_file, encoding="utf-8") as f:
                for line in f:
                    line = line.strip()
                    if line:
                        try:
                            self.kept.add(json.loads(line))
                        except ValueError:
                            pass  # a line cut off by a crash: ignore it
        except FileNotFoundError:
            pass
        try:
            with open(self.queue_file, encoding="utf-8") as f:
                for raw in json.load(f):
                    item = QueueItem(
                        path=raw["path"],
                        is_delete=bool(raw["is_delete"]),
                        size=int(raw.get("size", 0)),
                        target=raw.get("target"),
                    )
                    if item.path not in self._queued:
                        self.queue.append(item)
                        self._queued[item.path] = item
        except (FileNotFoundError, ValueError, KeyError, TypeError):
            pass
        try:
            with open(self.settings_file, encoding="utf-8") as f:
                loaded = json.load(f)
                if isinstance(loaded, dict):
                    self.settings = loaded
        except (FileNotFoundError, ValueError):
            pass

    # ---- Kept ------------------------------------------------------------------------

    def is_kept(self, path: str) -> bool:
        return path in self.kept

    def add_kept(self, path: str) -> None:
        if path in self.kept:
            return
        self.kept.add(path)
        with open(self.kept_file, "a", encoding="utf-8") as f:
            f.write(json.dumps(path) + "\n")

    def remove_kept(self, path: str) -> None:
        if path in self.kept:
            self.kept.discard(path)
            self._save_kept()

    def remove_kept_under(self, folder: str) -> int:
        """"Reset kept files": everything kept inside [folder] is shown again."""
        prefix = folder.rstrip("/") + "/"
        gone = {p for p in self.kept if p.startswith(prefix)}
        if gone:
            self.kept -= gone
            self._save_kept()
        return len(gone)

    def _save_kept(self) -> None:
        _write_atomic(self.kept_file, "".join(json.dumps(p) + "\n" for p in sorted(self.kept)))

    # ---- Queue -----------------------------------------------------------------------

    def is_queued(self, path: str) -> bool:
        return path in self._queued

    def add_queue(self, item: QueueItem) -> None:
        self.remove_queue(item.path, save=False)
        self.queue.append(item)
        self._queued[item.path] = item
        self.save_queue()

    def remove_queue(self, path: str, save: bool = True) -> None:
        item = self._queued.pop(path, None)
        if item is None:
            return
        self.queue.remove(item)
        if save:
            self.save_queue()

    def save_queue(self) -> None:
        _write_atomic(self.queue_file, json.dumps([asdict(q) for q in self.queue], indent=0))

    # ---- Settings --------------------------------------------------------------------

    def get(self, key: str, fallback=None):
        return self.settings.get(key, fallback)

    def set(self, key: str, value) -> None:
        if self.settings.get(key) == value:
            return
        self.settings[key] = value
        try:
            _write_atomic(self.settings_file, json.dumps(self.settings, indent=1))
        except OSError:
            pass

    @property
    def recent_folders(self) -> list[str]:
        return [p for p in self.get("recent", []) if isinstance(p, str)]

    def add_recent_folder(self, path: str) -> None:
        recent = [path] + [p for p in self.recent_folders if p != path]
        self.set("recent", recent[:MAX_RECENT])
