#!/usr/bin/env python3
"""Check the parked pedal test from a drive shared out of the app (D47).

Read-only: it only reads the zip. It looks at message 329, byte 3 bit 7 (clutch_down)
and byte 4 bit 1 (brake_on, with bit 0 as its opposite), in three windows set by the
drive's marks:

  mark 1 to mark 2   clutch pressed three times
  mark 2 to mark 3   brake pressed three times
  mark 3 to mark 4   both pressed once (to the end if there is no mark 4)

  python3 pedals.py drive.zip

Needs only the Python standard library.
"""
import argparse
import json
import sys
import zipfile

MESSAGE_ID = 0x329
CLUTCH = (3, 7)
BRAKE = (4, 1)
BRAKE_OPPOSITE = (4, 0)
SHOWN = (CLUTCH, BRAKE, BRAKE_OPPOSITE)
ALL_BITS = [(byte, bit) for byte in (3, 4) for bit in range(8)]
PRESSES = 3


def name(bit):
    return f"{bit[0]}.{bit[1]}"


def read_frames(text):
    """(ms, data bytes) for each 329 row of a raw.log."""
    frames = []
    for line in text.splitlines():
        if not line or line.startswith("#"):
            continue
        ms, _, row = line.partition(" ")
        if not ms.isdigit() or not row.startswith("t") or len(row) < 5:
            continue
        try:
            can_id, length = int(row[1:4], 16), int(row[4], 16)
            data = bytes.fromhex(row[5:5 + length * 2])
        except ValueError:
            continue
        if can_id == MESSAGE_ID and len(data) == length and length >= 5:
            frames.append((int(ms), data))
    return frames


def read_marks(text):
    marks = []
    for line in text.splitlines():
        if line.strip():
            try:
                marks.append(int(json.loads(line)["tMs"]))
            except (ValueError, KeyError, TypeError):
                continue
    return sorted(marks)


def bit_of(data, bit):
    return (data[bit[0]] >> bit[1]) & 1


def window_values(frames, start, end):
    """(ms, data) rows from start up to end, led by the last row before start as the baseline."""
    before = [f for f in frames if f[0] < start]
    inside = [f for f in frames if start <= f[0] < end]
    return ([before[-1]] if before else []) + inside


def changes(rows, bit):
    """(ms, new value) for each change of a bit across the rows."""
    found = []
    for (_, a), (ms, b) in zip(rows, rows[1:]):
        if bit_of(a, bit) != bit_of(b, bit):
            found.append((ms, bit_of(b, bit)))
    return found


def rises_and_falls(rows, bit):
    seen = changes(rows, bit)
    return sum(1 for _, v in seen if v == 1), sum(1 for _, v in seen if v == 0)


def toggles_cleanly(rows, bit):
    """Starts at 0 and goes 0 to 1 to 0 exactly three times."""
    if not rows or bit_of(rows[0][1], bit) != 0:
        return False
    return rises_and_falls(rows, bit) == (PRESSES, PRESSES) and bit_of(rows[-1][1], bit) == 0


def goes_up_once(rows, bit):
    return bool(rows) and bit_of(rows[0][1], bit) == 0 and rises_and_falls(rows, bit)[0] == 1


def never_changes(rows, bit):
    return not changes(rows, bit)


def other_bits(rows, pedal):
    """Bits of bytes 3 and 4, besides the shown ones, that changed as often as the pedal bit."""
    wanted = len(changes(rows, pedal))
    if not wanted:
        return []
    return [b for b in ALL_BITS if b not in SHOWN and len(changes(rows, b)) == wanted]


def cross_window(why, clutch_rows, brake_rows, also=""):
    """Neither pedal may move in the other's window."""
    if not never_changes(clutch_rows, BRAKE):
        why.append(f"{name(BRAKE)} changed in the clutch window")
    if not never_changes(brake_rows, CLUTCH):
        why.append(f"{name(CLUTCH)} {also}changed in the brake window")


def verdicts(clutch_rows, brake_rows, both_rows):
    clutch_why, brake_why = [], []
    if not toggles_cleanly(clutch_rows, CLUTCH):
        clutch_why.append(f"{name(CLUTCH)} did not go 0 to 1 to 0 exactly {PRESSES} times in the clutch window")
    cross_window(clutch_why, clutch_rows, brake_rows, also="also ")
    if not goes_up_once(both_rows, CLUTCH):
        clutch_why.append(f"{name(CLUTCH)} did not go up once in the both window")

    if not toggles_cleanly(brake_rows, BRAKE):
        brake_why.append(f"{name(BRAKE)} did not go 0 to 1 to 0 exactly {PRESSES} times in the brake window")
    if any(bit_of(d, BRAKE_OPPOSITE) == bit_of(d, BRAKE) for _, d in brake_rows):
        brake_why.append(f"{name(BRAKE_OPPOSITE)} was not always the opposite of {name(BRAKE)} in the brake window")
    cross_window(brake_why, clutch_rows, brake_rows)
    if not goes_up_once(both_rows, BRAKE):
        brake_why.append(f"{name(BRAKE)} did not go up once in the both window")
    return clutch_why, brake_why


def verdict_line(label, why):
    return f"{label}: confirmed" if not why else f"{label}: NOT confirmed ({'; '.join(why)})"


def report(frames, marks):
    end = frames[-1][0] + 1 if frames else marks[-1] + 1
    edges = marks + [max(end, marks[-1] + 1)]
    print(f"{len(frames)} messages of 329, {len(marks)} marks")
    for i, mark in enumerate(marks):
        rows = window_values(frames, mark, edges[i + 1])
        print(f"mark {i + 1} at {mark} ms:")
        for bit in SHOWN:
            seen = changes(rows, bit)
            text = ", ".join(f"+{ms - mark} ms -> {v}" for ms, v in seen) if seen else "no change"
            print(f"  {name(bit)}: {text}")

    clutch_rows = window_values(frames, marks[0], marks[1])
    brake_rows = window_values(frames, marks[1], marks[2])
    both_rows = window_values(frames, marks[2], edges[3])
    clutch_why, brake_why = verdicts(clutch_rows, brake_rows, both_rows)
    print(verdict_line("clutch_down", clutch_why))
    print(verdict_line("brake_on", brake_why))

    print("other bits that changed in step:")
    clutch_like = other_bits(clutch_rows, CLUTCH)
    brake_like = other_bits(brake_rows, BRAKE)
    for label, found, other in (("clutch window", clutch_like, brake_like), ("brake window", brake_like, clutch_like)):
        for bit in found:
            also = " (also follows the other pedal)" if bit in other else ""
            print(f"  {name(bit)} in the {label}{also}")
    if not clutch_like and not brake_like:
        print("  none")


def main(argv=None):
    p = argparse.ArgumentParser(description="Check the parked pedal test from a shared drive zip.")
    p.add_argument("zip", help="the drive shared from the app")
    args = p.parse_args(argv)
    try:
        with zipfile.ZipFile(args.zip) as z:
            raw = z.read("raw.log").decode("ascii", "replace")
            names = z.namelist()
            marks = read_marks(z.read("marks.jsonl").decode("utf-8")) if "marks.jsonl" in names else []
    except (OSError, KeyError, zipfile.BadZipFile, UnicodeDecodeError) as e:
        print(f"cannot read {args.zip}: {e}", file=sys.stderr)
        return 2
    if len(marks) < 3:
        print(f"needs three marks, found {len(marks)}", file=sys.stderr)
        return 2
    report(read_frames(raw), marks)
    return 0


if __name__ == "__main__":
    sys.exit(main())
