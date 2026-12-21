import io
import json
import os
import tempfile
import unittest
import zipfile
from contextlib import redirect_stderr, redirect_stdout

import pedals

# Marks at 1000, 5000, 9000 ms. The log ends at 12000.
MARKS = [1000, 5000, 9000]


def frame(ms, b3=0x00, b4=0x01):
    """A 329 row. Byte 3 bit 7 is the clutch, byte 4 bit 1 the brake, bit 0 its opposite."""
    data = bytes([0, 0, 0, b3, b4, 0, 0, 0])
    return f"{ms} t3298{data.hex().upper()}"


def press(start, clutch=False, brake=False, step=100):
    """Three presses of one pedal: down for step ms, up for step ms."""
    rows = []
    for i in range(3):
        t = start + i * 4 * step
        b3 = 0x80 if clutch else 0x00
        b4 = 0x02 if brake else 0x01
        rows.append(frame(t, b3, b4))
        rows.append(frame(t + step * 2, 0x00, 0x01))
    return rows


def make_zip(rows, marks, folder):
    path = os.path.join(folder, "drive.zip")
    with zipfile.ZipFile(path, "w") as z:
        z.writestr("raw.log", "# a header line\n# only messages the car broadcasts by itself\n"
                   + "\n".join(rows) + "\n")
        if marks is not None:
            z.writestr("marks.jsonl", "".join(
                json.dumps({"tMs": m, "by": "you", "kind": "button", "text": None}) + "\n" for m in marks))
    return path


def run(rows, marks=MARKS):
    with tempfile.TemporaryDirectory() as folder:
        path = make_zip(rows, marks, folder)
        out, err = io.StringIO(), io.StringIO()
        with redirect_stdout(out), redirect_stderr(err):
            code = pedals.main([path])
        return code, out.getvalue(), err.getvalue()


def clean_rows():
    rows = [frame(0)]
    rows += press(1200, clutch=True)
    rows += press(5200, brake=True)
    rows += [frame(9200, 0x80, 0x02), frame(9400, 0x80, 0x00), frame(9600, 0x00, 0x01), frame(12000)]
    return rows


class PedalsTest(unittest.TestCase):
    def test_confirms_clean_presses(self):
        code, out, _ = run(clean_rows())
        self.assertEqual(0, code)
        self.assertIn("clutch_down: confirmed", out)
        self.assertIn("brake_on: confirmed", out)

    def test_rejects_bit_that_follows_both_pedals(self):
        rows = [frame(0)]
        rows += press(1200, clutch=True)
        # In the brake window 3.7 toggles together with the brake bit.
        for i in range(3):
            t = 5200 + i * 400
            rows += [frame(t, 0x80, 0x02), frame(t + 200, 0x00, 0x01)]
        rows += [frame(9200, 0x80, 0x02), frame(9600, 0x00, 0x01), frame(12000)]
        code, out, _ = run(rows)
        self.assertEqual(0, code)
        self.assertIn("clutch_down: NOT confirmed", out)

    def test_reports_other_changing_bit(self):
        rows = [frame(0)]
        for i in range(3):  # byte 3 bit 2 follows the clutch
            t = 1200 + i * 400
            rows += [frame(t, 0x84), frame(t + 200, 0x00)]
        rows += press(5200, brake=True)
        rows += [frame(9200, 0x80, 0x02), frame(9600, 0x00, 0x01), frame(12000)]
        code, out, _ = run(rows)
        self.assertEqual(0, code)
        self.assertIn("3.2", out.split("other bits")[-1])

    def test_missing_marks_says_so(self):
        code, out, err = run(clean_rows(), marks=[1000, 5000])
        self.assertEqual(2, code)
        self.assertIn("needs three marks", out + err)


if __name__ == "__main__":
    unittest.main()
