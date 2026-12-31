#!/usr/bin/env bash
# Adds SwipeSort to the app menu for this user (nothing outside ~/.local is touched).
#
#   ./linux/install.sh            install / update
#   ./linux/install.sh --remove   take it out of the menu again (your kept/queue data stays)
set -euo pipefail

here="$(dirname "$(readlink -f "$0")")"
app_id="com.mirdula.SwipeSort"
bin="$HOME/.local/bin/swipesort"
desktop="$HOME/.local/share/applications/$app_id.desktop"
icon="$HOME/.local/share/icons/hicolor/256x256/apps/$app_id.png"

if [[ "${1:-}" == "--remove" ]]; then
    rm -f "$bin" "$desktop" "$icon"
    command -v update-desktop-database >/dev/null && update-desktop-database -q "$HOME/.local/share/applications" || true
    echo "SwipeSort was removed from the app menu. Your data is still in ~/.local/share/swipesort."
    exit 0
fi

# Everything it needs comes with Fedora Workstation; say so clearly if something is missing.
python3 - <<'PY'
import gi, sys
missing = []
for ns, v in (("Gtk", "4.0"), ("Adw", "1"), ("GdkPixbuf", "2.0")):
    try:
        gi.require_version(ns, v)
        __import__("gi.repository", fromlist=[ns])
    except (ValueError, ImportError):
        missing.append(f"{ns} {v}")
if missing:
    sys.exit("Missing: " + ", ".join(missing) + "  ->  sudo dnf install gtk4 libadwaita python3-gobject")
PY

mkdir -p "$(dirname "$bin")" "$(dirname "$desktop")" "$(dirname "$icon")"
ln -sf "$here/swipesort.sh" "$bin"

# App icon: the project logo scaled to 256 px.
python3 - "$here/../logo/Swipe, Sort, Save Photos.png" "$icon" <<'PY'
import sys, gi
gi.require_version("GdkPixbuf", "2.0")
from gi.repository import GdkPixbuf
src, dest = sys.argv[1], sys.argv[2]
try:
    GdkPixbuf.Pixbuf.new_from_file_at_scale(src, 256, 256, True).savev(dest, "png", [], [])
except Exception as e:
    print("No icon (", e, ") - SwipeSort will use a standard one.")
PY

cat > "$desktop" <<DESKTOP
[Desktop Entry]
Type=Application
Name=SwipeSort
GenericName=File sorter
Comment=Go through a folder one file at a time: keep, delete or move
Exec=$bin
Icon=$app_id
Terminal=false
Categories=Utility;FileTools;GTK;
Keywords=photos;clean;sort;duplicates;trash;
StartupNotify=true
StartupWMClass=$app_id
DESKTOP

command -v update-desktop-database >/dev/null && update-desktop-database -q "$HOME/.local/share/applications" || true
gtk-update-icon-cache -q -t "$HOME/.local/share/icons/hicolor" 2>/dev/null || true
echo "Installed. Open SwipeSort from the app menu, or type: swipesort"
