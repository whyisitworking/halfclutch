#!/bin/bash
# Renders the status screen on this computer and writes PNG images to
# docs/ui-preview/. Run from anywhere:  firmware/sim/preview.sh
set -euo pipefail

sim_dir="$(cd "$(dirname "$0")" && pwd)"
build_dir="$sim_dir/../build-sim"
out_dir="$sim_dir/../../docs/ui-preview"

cmake -S "$sim_dir" -B "$build_dir" -G Ninja > /dev/null
cmake --build "$build_dir" > /dev/null
mkdir -p "$out_dir"

"$build_dir/ui_preview" "$out_dir" | while read -r bmp; do
    png="${bmp%.bmp}.png"
    sips -s format png "$bmp" --out "$png" > /dev/null   # macOS image converter
    rm "$bmp"
    echo "$png"
done
