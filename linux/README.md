# SwipeSort for Linux

Go through any folder one file at a time (photos, videos, music, PDFs, Word/Excel/PowerPoint, LibreOffice files, text) and keep, delete or move each one with a single key or a drag of the mouse.

Made for Fedora (GNOME/libadwaita look, works on Hyprland and other desktops). Python 3 + GTK 4 + libadwaita, which Fedora Workstation already has. Nothing to install or compile.

## Start it

```bash
./linux/install.sh      # once: adds SwipeSort to the app menu and the `swipesort` command
swipesort               # or open it from the app menu
```

Without installing: `./linux/swipesort.sh`. To take it out of the menu again: `./linux/install.sh --remove`.

## Keys

| Key | What it does |
|---|---|
| **A** or **←** | Delete (queued; goes to the Trash when you Apply) |
| **D** or **→** | Keep (never shown again) |
| **W** or **↑** | Move to a folder (pick one, search, or create a new one) |
| **S** or **↓** | Skip for now (goes to the end) |
| **Z** or **Backspace** | Undo, as many steps as you like |
| **Space** / **M** | Play-pause / mute a video or song |
| **Enter** | Open the file in its own program |
| **R** | Review & apply |
| **Ctrl+O** · **F5** · **F1** | Open folder · re-read folder · show keys |

With the mouse: drag the card right (keep), left (delete) or up (move).

Nothing is deleted or moved while you go through the files. Open **Review** (R), take out anything you changed your mind about (select it and press Delete), then press **Apply**, which asks once more. Deleted files go to the **Trash**, so you can restore them from the Files app.

Files on a drive without a Trash (some USB sticks, SD cards, network folders) are **never** deleted silently. SwipeSort lists them and asks "Delete for good?" separately. If you say no, they stay queued.

## What it can show

- Photos: JPG, PNG, GIF, WebP, HEIC, AVIF, JXL, TIFF, BMP, SVG… turned the right way up.
- Videos and music that GStreamer can play (MP4, MOV, MKV, WebM, MP3, FLAC, OGG, …).
- PDF: the first pages.
- Word, Excel, PowerPoint (.docx .xlsx .pptx) and LibreOffice (.odt .ods .odp): text, slides, or the first sheet as a table.
- Zip files: a list of what's inside. Text and code files.
- Anything else: its icon, and Enter opens it.

The next files load in the background while you look at the current one.

Top bar: **Include subfolders**, file type, order (newest, oldest, largest, name, random) and **one month** only. Menu (☰): re-read the folder, show the file in its folder, reset the files you kept in this folder.

## Where things are kept

`~/.local/share/swipesort/`: `kept.jsonl` (files you kept), `queue.json` (queued deletes and moves), `settings.json`. Each file is saved in a crash-safe way, so a crash never leaves a half-written queue.

## For developers

```
linux/
├── swipesort.sh        launcher
├── install.sh          app-menu entry + icon (~/.local only)
├── swipesort/
│   ├── app.py          main window: deck, keys, undo, apply flow
│   ├── card.py         the draggable card and its fly-off animation
│   ├── viewer.py       previews, background decoding and pre-loading
│   ├── dialogs.py      Move-to-folder picker, Review & apply
│   ├── applier.py      THE ONLY code that moves or deletes files (GIO: move + trash)
│   ├── store.py        kept / queue / settings, atomic writes
│   ├── files.py        scanning, file kinds, filters, formatting
│   ├── docs.py         Office/LibreOffice/zip previews (standard library only)
│   └── style.css       colours shared with the phone and Windows apps
└── tests/test_core.py  python3 -m unittest discover -s linux/tests
```

Rules: deletes only through `Gio.File.trash`, and permanent deletion only after the user's explicit "Delete for good". Moves never overwrite (`name (2).ext`). Every action applies to the card that is on screen, and keys are ignored while it flies away. Undo is cleared after Apply. No network code.
