#!/bin/bash
# Opens the status screen in a live desktop window, fed by a pretend CAN bus.
# Run from anywhere:  firmware/sim/live.sh
# Keys: B bus on/off, U USB host on/off, D drop frames, O overrun, R reset.
set -euo pipefail

sim_dir="$(cd "$(dirname "$0")" && pwd)"
build_dir="$sim_dir/../build-sim"

cmake -S "$sim_dir" -B "$build_dir" -G Ninja > /dev/null
cmake --build "$build_dir" > /dev/null

if [ ! -x "$build_dir/ui_live" ]; then
    echo "The live window needs SDL2 (on macOS: brew install sdl2)." >&2
    exit 1
fi
exec "$build_dir/ui_live" "$@"
