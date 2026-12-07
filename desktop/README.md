# SwipeSort for PC (Windows)

Go through any folder one file at a time — photos, videos, music, PDFs, Word/Excel/PowerPoint, text — and keep, delete or move each one with a single key.

## Start it

Double-click `desktop\bin\SwipeSort.exe`.
To pin it: right-click `SwipeSort.exe` → **Show more options** → **Pin to Start** (or **Send to → Desktop (create shortcut)**).

## Keys

| Key | What it does |
|---|---|
| **A** or **←** | Delete (queued; goes to the Recycle Bin when you Apply) |
| **D** or **→** | Keep (never shown again) |
| **W** or **↑** | Move to a folder (pick one, search, or create a new one) |
| **S** or **↓** | Skip for now (goes to the end) |
| **Z** or **Backspace** | Undo, as many steps as you like |
| **Space** / **M** | Play-pause / mute a video or song |
| **Enter** | Open the file in its own program |
| **R** | Review & apply |
| **Ctrl+O** · **F5** · **F1** | Open folder · re-read folder · show keys |

Nothing is deleted or moved while you go through the files. Open **Review** (R), take out anything you changed your mind about (Del), then press **Apply** — Windows asks once more before anything happens. Deleted files go to the **Recycle Bin**. Files on a USB stick, SD card or network drive have no Recycle Bin; Windows asks before deleting those for good.

## What it can show

- Photos (JPG, PNG, GIF, BMP, TIFF, WebP, HEIC if Windows can open it) — turned the right way up.
- Videos and music that Windows can play (MP4, MOV, WMV, AVI, MKV, MP3, WAV, M4A, …).
- Word, Excel and PowerPoint (.docx .xlsx .pptx) — read directly by SwipeSort: the text of documents and slides, the first sheet as a table. Instant.
- PDF and anything else with a Windows previewer — through the same previewers File Explorer's preview pane uses.
- Zip files — a list of what's inside.
- Text and code files.
- Anything else: its icon and an **Open** button.

While you look at one file, the next few are already loaded in the background (photos, documents, the next two PDFs, the next video), so pressing a key shows the next file straight away.

Top bar: **Include subfolders**, file type, order (newest, oldest, largest, name, random) and **one month** only.

If the keys stop working after you click inside a PDF or document, click the grey file-name bar under it.

## Where it keeps its lists

`%LOCALAPPDATA%\SwipeSortDesktop` (kept files, the queue, settings, a small log). Menu **⋯ → Show kept files again** brings kept files back. The app is fully offline.

## Rebuilding (after code changes)

```powershell
powershell -ExecutionPolicy Bypass -File .\desktop\build.ps1
```

Uses only the C# compiler that comes with Windows (.NET Framework 4.8). No extra tools or libraries. Code is in `desktop\src\`.
