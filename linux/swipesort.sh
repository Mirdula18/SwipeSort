#!/usr/bin/env bash
# Starts SwipeSort for Linux from this folder (works through a symlink too).
here="$(dirname "$(readlink -f "$0")")"
export PYTHONPATH="$here${PYTHONPATH:+:$PYTHONPATH}"
exec python3 -m swipesort "$@"
