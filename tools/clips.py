#!/usr/bin/env python3
"""Cut a clip from a sample drive: python3 clips.py <drive folder> <from s> <to s> <out>.

Keeps the lines of the drive's raw-0.log.gz between the two times, moves their times so the
clip starts at 0, and writes a gzipped canlog like the app's lesson examples. Never writes samples/.
"""
import gzip
import os
import sys

SAMPLES = os.path.realpath(os.path.join(os.path.dirname(__file__), "..", "samples"))


def cut(drive, start_s, end_s, out):
    if os.path.realpath(out).startswith(SAMPLES + os.sep):
        sys.exit(f"refusing to write inside {SAMPLES}")
    start, end = round(start_s * 1000), round(end_s * 1000)
    with gzip.open(os.path.join(drive, "raw-0.log.gz"), "rt") as src, open(out, "wb") as raw:
        with gzip.GzipFile(fileobj=raw, mode="wb", mtime=0) as dst:
            head = f"# real traffic from samples/drives/{os.path.basename(os.path.normpath(drive))}, {start_s:g} s to {end_s:g} s\n"
            dst.write(head.encode())
            for row in src:
                if row.startswith("#") or not row.strip():
                    continue
                ms = int(row.split(" ", 1)[0])
                if start <= ms < end:
                    dst.write(f"{ms - start} {row.split(' ', 1)[1]}".encode())


if __name__ == "__main__":
    if len(sys.argv) != 5:
        sys.exit(__doc__)
    cut(sys.argv[1], float(sys.argv[2]), float(sys.argv[3]), sys.argv[4])
