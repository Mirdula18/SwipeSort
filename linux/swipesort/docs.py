"""Quick text previews of Office / LibreOffice files and zip archives (standard library only)."""

from __future__ import annotations

import re
import zipfile
from xml.etree import ElementTree as ET

from .files import fmt_size

MAX_CHARS = 60_000
MAX_ROWS = 200
MAX_COLS = 30

W = "{http://schemas.openxmlformats.org/wordprocessingml/2006/main}"
A = "{http://schemas.openxmlformats.org/drawingml/2006/main}"
S = "{http://schemas.openxmlformats.org/spreadsheetml/2006/main}"
TEXT_NS = "{urn:oasis:names:tc:opendocument:xmlns:text:1.0}"
TABLE_NS = "{urn:oasis:names:tc:opendocument:xmlns:table:1.0}"


class Preview:
    """[text] for prose, or [rows] for a table."""

    def __init__(self, text: str = "", rows: list[list[str]] | None = None, note: str = ""):
        self.text = text[:MAX_CHARS]
        self.rows = rows
        self.note = note


def read(path: str, ext: str) -> Preview | None:
    """None = this kind of file can't be previewed here."""
    try:
        if ext in (".docx", ".docm", ".dotx"):
            return _docx(path)
        if ext in (".pptx", ".pptm", ".ppsx"):
            return _pptx(path)
        if ext in (".xlsx", ".xlsm"):
            return _xlsx(path)
        if ext in (".odt", ".odp"):
            return _odf_text(path)
        if ext == ".ods":
            return _ods(path)
        if ext in (".zip", ".jar", ".apk", ".epub"):
            return _zip_listing(path)
    except (zipfile.BadZipFile, ET.ParseError, KeyError, OSError) as e:
        return Preview(note=f"Can't read this file: {e}")
    return None


def _xml(z: zipfile.ZipFile, name: str) -> ET.Element:
    return ET.fromstring(z.read(name))


def _docx(path: str) -> Preview:
    with zipfile.ZipFile(path) as z:
        root = _xml(z, "word/document.xml")
    paragraphs = []
    size = 0
    for p in root.iter(W + "p"):
        line = "".join(t.text or "" for t in p.iter(W + "t"))
        paragraphs.append(line)
        size += len(line)
        if size > MAX_CHARS:
            break
    return Preview(_tidy("\n".join(paragraphs)))


def _slide_number(name: str) -> int:
    m = re.search(r"(\d+)\.xml$", name)
    return int(m.group(1)) if m else 0


def _pptx(path: str) -> Preview:
    parts = []
    with zipfile.ZipFile(path) as z:
        slides = sorted(
            (n for n in z.namelist() if re.fullmatch(r"ppt/slides/slide\d+\.xml", n)), key=_slide_number
        )
        for n in slides:
            root = _xml(z, n)
            lines = []
            for p in root.iter(A + "p"):
                line = "".join(t.text or "" for t in p.iter(A + "t")).strip()
                if line:
                    lines.append(line)
            parts.append(f"— Slide {_slide_number(n)} —\n" + "\n".join(lines))
    return Preview("\n\n".join(parts), note=f"{len(slides)} slides")


def _col_index(ref: str) -> int:
    n = 0
    for ch in ref:
        if not ch.isalpha():
            break
        n = n * 26 + (ord(ch.upper()) - 64)
    return max(n - 1, 0)


def _xlsx(path: str) -> Preview:
    with zipfile.ZipFile(path) as z:
        shared: list[str] = []
        if "xl/sharedStrings.xml" in z.namelist():
            for si in _xml(z, "xl/sharedStrings.xml").iter(S + "si"):
                shared.append("".join(t.text or "" for t in si.iter(S + "t")))
        sheets = sorted(n for n in z.namelist() if re.fullmatch(r"xl/worksheets/sheet\d+\.xml", n))
        if not sheets:
            return Preview(note="No sheets")
        sheets.sort(key=_slide_number)
        root = _xml(z, sheets[0])
    rows: list[list[str]] = []
    for r in root.iter(S + "row"):
        cells: dict[int, str] = {}
        for c in r.iter(S + "c"):
            col = _col_index(c.get("r", ""))
            if col >= MAX_COLS:
                continue
            kind = c.get("t")
            v = c.find(S + "v")
            if kind == "s" and v is not None and v.text and v.text.isdigit():
                idx = int(v.text)
                value = shared[idx] if idx < len(shared) else ""
            elif kind == "inlineStr":
                value = "".join(t.text or "" for t in c.iter(S + "t"))
            else:
                value = v.text if v is not None and v.text else ""
            cells[col] = value
        if cells:
            width = max(cells) + 1
            rows.append([cells.get(i, "") for i in range(width)])
        if len(rows) >= MAX_ROWS:
            break
    note = f"First sheet of {len(sheets)}" if len(sheets) > 1 else ""
    return Preview(rows=rows, note=note)


def _odf_text(path: str) -> Preview:
    with zipfile.ZipFile(path) as z:
        root = _xml(z, "content.xml")
    lines = []
    for el in root.iter():
        if el.tag in (TEXT_NS + "p", TEXT_NS + "h"):
            lines.append("".join(el.itertext()))
    return Preview(_tidy("\n".join(lines)))


def _ods(path: str) -> Preview:
    with zipfile.ZipFile(path) as z:
        root = _xml(z, "content.xml")
    table = next(root.iter(TABLE_NS + "table"), None)
    rows: list[list[str]] = []
    if table is not None:
        for r in table.iter(TABLE_NS + "table-row"):
            row = []
            for c in r.findall(TABLE_NS + "table-cell"):
                repeat = min(int(c.get(TABLE_NS + "number-columns-repeated", "1")), MAX_COLS)
                row.extend(["\n".join("".join(p.itertext()) for p in c.findall(TEXT_NS + "p"))] * repeat)
            while row and not row[-1]:
                row.pop()
            if row:
                rows.append(row[:MAX_COLS])
            if len(rows) >= MAX_ROWS:
                break
    return Preview(rows=rows)


def _zip_listing(path: str) -> Preview:
    with zipfile.ZipFile(path) as z:
        infos = z.infolist()
    lines = [f"{fmt_size(i.file_size):>10}   {i.filename}" for i in infos[:2000]]
    more = f"\n… and {len(infos) - 2000:,} more" if len(infos) > 2000 else ""
    total = sum(i.file_size for i in infos)
    return Preview("\n".join(lines) + more, note=f"{len(infos):,} items, {fmt_size(total)} unpacked")


def _tidy(text: str) -> str:
    return re.sub(r"\n{3,}", "\n\n", text).strip()
