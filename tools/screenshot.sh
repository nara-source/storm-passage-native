#!/bin/bash
# Render screenshot verifikasi dengan engine Godot (Xvfb + OpenGL).
# Pakai: tools/screenshot.sh <nama> [nama...]   contoh: lobby fleet storm cabin_big
set -u
cd "$(dirname "$0")/.."
GODOT="${GODOT:-$HOME/workspace/tools/godot/Godot_v4.5.2-stable_linux.x86_64}"
export SP_SHOT_DIR="${SP_SHOT_DIR:-$HOME/workspace/your_files/storm-passage-v2}"
mkdir -p "$SP_SHOT_DIR"
for name in "$@"; do
  echo "=== shot $name"
  timeout 240 xvfb-run -a -s "-screen 0 1600x900x24" \
    nice -n 10 taskset -c 0,1 "$GODOT" --path . --resolution 1600x900 \
    -- --shot="$name" 2>&1 | grep -E "SHOT_SAVED|ERROR|SCRIPT ERROR" | head -5
done
ls -lh "$SP_SHOT_DIR"
