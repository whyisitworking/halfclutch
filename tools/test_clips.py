import gzip
import os
import tempfile
import unittest

import clips


class CutTest(unittest.TestCase):
    def setUp(self):
        self.dir = tempfile.TemporaryDirectory()
        self.addCleanup(self.dir.cleanup)
        self.drive = os.path.join(self.dir.name, "123")
        os.mkdir(self.drive)
        rows = "# start_epoch_ms=123 port=usb\n0 t1000\n999 t1001\n1000 t1002\n2500 t1003\n3000 t1004\n3001 t1005\n"
        with gzip.open(os.path.join(self.drive, "raw-0.log.gz"), "wt") as f:
            f.write(rows)

    def cut(self, start, end):
        out = os.path.join(self.dir.name, "out.canlog")
        clips.cut(self.drive, start, end, out)
        with gzip.open(out, "rt") as f:
            return f.read().splitlines()

    def test_keeps_only_the_lines_in_range_from_zero(self):
        lines = self.cut(1, 3)
        self.assertEqual(lines[1:], ["0 t1002", "1500 t1003"])
        self.assertTrue(lines[0].startswith("# "))

    def test_refuses_to_write_inside_samples(self):
        with self.assertRaises(SystemExit):
            clips.cut(self.drive, 0, 1, os.path.join(clips.SAMPLES, "drives", "x.canlog"))


if __name__ == "__main__":
    unittest.main()
