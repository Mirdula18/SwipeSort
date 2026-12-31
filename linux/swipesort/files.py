"""Files of the opened folder: what kind each one is, and reading a folder (no GTK here)."""

from __future__ import annotations

import os
import stat
from dataclasses import dataclass
from datetime import datetime
from enum import Enum


class Kind(Enum):
    IMAGE = "Photo"
    VIDEO = "Video"
    AUDIO = "Audio"
    TEXT = "Text"
    DOCUMENT = "Document"
    OTHER = "File"


def _set(words: str) -> frozenset[str]:
    return frozenset(words.split())


IMAGES = _set(".jpg .jpeg .jfif .jpe .png .gif .bmp .tif .tiff .ico .webp .heic .heif .avif .jxl .qoi .svg .tga .dng")
VIDEOS = _set(".mp4 .m4v .mov .wmv .avi .mkv .webm .3gp .3g2 .mpg .mpeg .mts .m2ts .ts .flv .ogv")
AUDIO = _set(".mp3 .wav .wma .m4a .aac .flac .ogg .oga .opus .amr .mid .midi")
TEXTS = _set(
    ".txt .md .log .csv .tsv .json .xml .yml .yaml .ini .cfg .conf .html .htm .css .js .ts .py .java .kt .kts "
    ".cs .c .cpp .h .hpp .sh .bash .zsh .fish .bat .cmd .ps1 .sql .srt .vtt .properties .gradle .toml .ipynb "
    ".r .rb .go .rs .swift .php .vue .tsx .jsx .scss .env .gitignore .desktop .service"
)
DOCS = _set(
    ".pdf .doc .docx .docm .dot .dotx .xls .xlsx .xlsm .ppt .pptx .pptm .pps .ppsx .rtf .odt .ods .odp "
    ".epub .xps .oxps .vsdx .msg .eml"
)
# ".ts" is both TypeScript and MPEG transport stream: video wins (camera files are far more common here).
TEXTS = TEXTS - VIDEOS


def classify(ext: str) -> Kind:
    ext = ext.lower()
    if ext in IMAGES:
        return Kind.IMAGE
    if ext in VIDEOS:
        return Kind.VIDEO
    if ext in AUDIO:
        return Kind.AUDIO
    if ext in TEXTS:
        return Kind.TEXT
    if ext in DOCS:
        return Kind.DOCUMENT
    return Kind.OTHER


@dataclass(frozen=True)
class FileEntry:
    path: str
    size: int
    modified: float  # seconds since 1970

    @property
    def name(self) -> str:
        return os.path.basename(self.path)

    @property
    def folder(self) -> str:
        return os.path.dirname(self.path)

    @property
    def ext(self) -> str:
        return os.path.splitext(self.path)[1].lower()

    @property
    def kind(self) -> Kind:
        return classify(self.ext)

    @property
    def month(self) -> str:
        """e.g. "2026-12"."""
        return datetime.fromtimestamp(self.modified).strftime("%Y-%m")


@dataclass
class ScanResult:
    files: list[FileEntry]
    folders: list[str]


MAX_FOLDERS = 5000


def scan(root: str, recursive: bool) -> ScanResult:
    """Files of [root] (and of all subfolders when [recursive]).

    The list of subfolders is always collected, for the "Move to folder" picker.
    Hidden files/folders (starting with "."), symlinks and folders that can't be read are skipped.
    """
    root = os.path.abspath(root)
    files: list[FileEntry] = []
    folders: list[str] = []
    stack = [root]
    while stack:
        folder = stack.pop()
        is_root = folder == root
        if not is_root:
            folders.append(folder)
        try:
            with os.scandir(folder) as it:
                entries = list(it)
        except OSError:
            continue
        for e in entries:
            if e.name.startswith("."):
                continue
            try:
                if e.is_symlink():
                    continue
                if e.is_dir(follow_symlinks=False):
                    if len(folders) < MAX_FOLDERS:
                        stack.append(e.path)
                    continue
                if not (is_root or recursive):
                    continue
                st = e.stat(follow_symlinks=False)
                if not stat.S_ISREG(st.st_mode):
                    continue
                files.append(FileEntry(e.path, st.st_size, st.st_mtime))
            except OSError:
                continue
    folders.sort(key=str.lower)
    return ScanResult(files, folders)


# ---- Filters -----------------------------------------------------------------------------

TYPE_FILTERS = ["All files", "Photos", "Videos", "Audio", "Documents", "Other"]
ORDERS = ["Newest first", "Oldest first", "Largest first", "Name", "Random"]


def matches_type(f: FileEntry, type_index: int) -> bool:
    k = f.kind
    return {
        0: True,
        1: k is Kind.IMAGE,
        2: k is Kind.VIDEO,
        3: k is Kind.AUDIO,
        4: k in (Kind.DOCUMENT, Kind.TEXT),
        5: k is Kind.OTHER,
    }.get(type_index, True)


def _scramble(text: str, seed: int) -> int:
    """Repeatable pseudo-random order (FNV-1a over the path, mixed with the session seed)."""
    h = 0xCBF29CE484222325 ^ seed
    for b in text.encode("utf-8", "surrogateescape"):
        h = ((h ^ b) * 0x100000001B3) & 0xFFFFFFFFFFFFFFFF
    return h


def ordered(files: list[FileEntry], order_index: int, seed: int) -> list[FileEntry]:
    if order_index == 1:
        return sorted(files, key=lambda f: f.modified)
    if order_index == 2:
        return sorted(files, key=lambda f: f.size, reverse=True)
    if order_index == 3:
        return sorted(files, key=lambda f: f.path.lower())
    if order_index == 4:
        return sorted(files, key=lambda f: _scramble(f.path, seed))
    return sorted(files, key=lambda f: f.modified, reverse=True)


# ---- Formatting --------------------------------------------------------------------------

def fmt_size(n: int) -> str:
    size = float(n)
    for unit in ("B", "KB", "MB", "GB"):
        if size < 1024 or unit == "GB":
            return f"{size:.0f} {unit}" if unit in ("B", "KB") else f"{size:.1f} {unit}"
        size /= 1024
    return f"{size:.1f} TB"


def fmt_count(n: int) -> str:
    return f"{n:,}"


def relative(path: str, root: str | None) -> str:
    if root:
        if path == root:
            return "(the opened folder)"
        if path.startswith(root.rstrip("/") + "/"):
            return path[len(root.rstrip("/")) + 1:]
    home = os.path.expanduser("~")
    if path.startswith(home + "/"):
        return "~/" + path[len(home) + 1:]
    return path
