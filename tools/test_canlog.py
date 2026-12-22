import glob
import io
import os
import pty
import tempfile
import threading
import unittest

import canlog
from canlog import Reassembler, parse_slcan


def slcan(can_id, hexbytes):
    b = bytes.fromhex(hexbytes)
    return f"t{can_id:03X}{len(b)}{b.hex().upper()}"


def run(frames):
    r, out = Reassembler(), []
    for i, (can_id, hexbytes) in enumerate(frames):
        out += r.feed(i * 10, can_id, bytes.fromhex(hexbytes))
    return out + r.finish()


# Frames recorded from the car on 2026-12-12 (clone run 1).
VIN_FRAMES = [(0x7E0, "02 09 02 00 00 00 00 00"),
              (0x7E8, "10 14 49 02 01 4D 41 4C"),
              (0x7E0, "30 00 00 00 00 00 00 00"),
              (0x7E8, "21 54 45 53 54 56 49 4E"),
              (0x7E8, "22 30 30 30 30 30 30 31")]
BLOCK_2101_FIRST_FIVE = [(0x7E0, "02 21 01 00 00 00 00 00"),
                         (0x7E8, "10 28 61 01 FF FF FF FF"),
                         (0x7E8, "21 0E 28 00 1E 20 49 5A"),
                         (0x7E8, "22 8C A4 02 35 1B 00 00"),
                         (0x7E8, "23 13 92 07 0C FF 00 00"),
                         (0x7E8, "24 4F A8 5B FF 1E 00 00")]


class ParseTest(unittest.TestCase):
    def test_standard_frame(self):
        self.assertEqual(parse_slcan("t3168051AF80C1A00007F"), (0x316, bytes.fromhex("051AF80C1A00007F")))

    def test_extended_frame(self):
        self.assertEqual(parse_slcan("T18DAF110201AA"), (0x18DAF110, bytes.fromhex("01AA")))

    def test_rejects_noise(self):
        for bad in ("", "F00", "V1010", "t7E8", "t7E89AA", "t7E82AA", "tXYZ1AA", "hello"):
            self.assertIsNone(parse_slcan(bad), bad)


class ReassemblerTest(unittest.TestCase):
    def test_vin_from_the_car(self):
        (b,) = run(VIN_FRAMES)
        self.assertEqual((b.request, b.status, b.declared), ("0902", "ok", 20))
        self.assertEqual(b.data[3:].decode(), "MALTESTVIN0000001")

    def test_single_frame_reply(self):
        (b,) = run([(0x7E0, "02 01 0C 00 00 00 00 00"), (0x7E8, "04 41 0C 0C 30 00 00 00")])
        self.assertEqual((b.request, b.status, b.data.hex()), ("010C", "ok", "410c0c30"))

    def test_whole_40_byte_block(self):
        frames = BLOCK_2101_FIRST_FIVE + [(0x7E8, "25 01 02 03 04 05 06 00")]
        (b,) = run(frames)
        self.assertEqual((b.request, b.status, b.declared, len(b.data)), ("2101", "ok", 40, 40))
        self.assertEqual(b.data[-6:].hex(), "010203040506")

    def test_cut_short_block_is_reported_short(self):
        (b,) = run(BLOCK_2101_FIRST_FIVE)
        self.assertEqual((b.status, b.declared, len(b.data)), ("short", 40, 34))

    def test_next_request_closes_a_short_block(self):
        blocks = run(BLOCK_2101_FIRST_FIVE + VIN_FRAMES)
        self.assertEqual([(b.request, b.status) for b in blocks], [("2101", "short"), ("0902", "ok")])

    def test_missing_consecutive_frame_is_a_gap(self):
        frames = BLOCK_2101_FIRST_FIVE[:3] + BLOCK_2101_FIRST_FIVE[4:] + [(0x7E8, "25 01 02 03 04 05 06 00"),
                                                                           (0x7E8, "26 00 00 00 00 00 00 00")]
        b = run(frames)[0]
        self.assertEqual(b.status, "gap")

    def test_refusal(self):
        (b,) = run([(0x7E0, "03 22 F1 90 00 00 00 00"), (0x7E8, "03 7F 22 11 00 00 00 00")])
        self.assertEqual((b.request, b.status, b.data.hex()), ("22F190", "refused", "7f2211"))

    def test_please_wait_is_skipped(self):
        blocks = run([(0x7E0, "02 1A 80 00 00 00 00 00"),
                      (0x7E8, "03 7F 1A 78 00 00 00 00"),
                      (0x7E8, "03 5A 80 41 00 00 00 00")])
        self.assertEqual([(b.request, b.status, b.data.hex()) for b in blocks], [("1A80", "ok", "5a8041")])

    def test_other_ids_are_ignored(self):
        self.assertEqual(run([(0x316, "05 1A F8 0C 1A 00 00 7F"), (0x329, "10 28 61 01 00 00 00 00")]), [])

    def test_sequence_wraps_after_fifteen(self):
        payload = bytes(range(120))
        frames = [(0x7E0, "02 21 08 00 00 00 00 00"), (0x7E8, "10 78 " + payload[:6].hex())]
        seq, rest = 1, payload[6:]
        while rest:
            frames.append((0x7E8, f"2{seq:X}" + rest[:7].hex().ljust(14, "0")))
            rest, seq = rest[7:], (seq + 1) & 0xF
        (b,) = run(frames)
        self.assertEqual((b.status, b.data), ("ok", payload))


class ListenOnlyTest(unittest.TestCase):
    def test_transmit_commands_are_refused(self):
        for cmd in ("t7E0802210100000000", "T18DAF11080221010000000000", "r7E00", "O", "S5", "", "L\rt7E08"):
            with self.assertRaises(ValueError, msg=cmd):
                canlog.check_command(cmd)

    def test_allowed_commands(self):
        for cmd in ("C", "S6", "L", "V", "F"):
            self.assertEqual(canlog.check_command(cmd), cmd)


class RequestGuardTest(unittest.TestCase):
    def test_builds_a_padded_single_frame(self):
        self.assertEqual(canlog.request_frame("2101"), "t7E080221010000000000")
        self.assertEqual(canlog.request_frame("1a 90"), "t7E08021A900000000000")
        self.assertEqual(canlog.request_frame("010C"), "t7E0802010C0000000000")
        self.assertEqual(len(canlog.request_frame("22F190")), 21)

    def test_refuses_everything_that_is_not_a_read(self):
        for bad in ("1081", "1003", "2701", "3101FF00", "04", "14FF00", "2E0101AA", "3B01AA", "3001",
                    "1101", "3E00", "", "21G1", "2101020304050607", "300000"):
            with self.assertRaises(ValueError, msg=bad):
                canlog.request_frame(bad)

    def test_the_read_services_match_the_firmwares_list(self):
        path = os.path.join(os.path.dirname(os.path.abspath(__file__)),
                            "..", "firmware", "tests", "shared", "read-only-services.txt")
        with open(path) as f:
            listed = [int(line.split("#")[0].strip(), 16) for line in f if line.split("#")[0].strip()]
        self.assertTrue(listed)
        self.assertEqual(len(listed), len(set(listed)))
        self.assertEqual(sorted(canlog.READ_SERVICES), sorted(listed))
        self.assertEqual(len(canlog.READ_SERVICES), len(set(canlog.READ_SERVICES)))

    def test_d52_requests_are_built(self):
        self.assertEqual(canlog.request_frame("0600"), "t7E080206000000000000")
        self.assertEqual(canlog.request_frame("0A"), "t7E08010A000000000000")
        self.assertEqual(canlog.request_frame("1802FF00", to=0x7D1), "t7D18041802FF00000000")
        self.assertEqual(canlog.request_frame("1904123456FF", to=0x7DF), "t7DF8061904123456FF00")

    def test_every_service_outside_the_twelve_is_refused(self):
        for s in range(256):
            req = f"{s:02X}00"
            if s in canlog.READ_SERVICES:
                canlog.request_frame(req)
            else:
                with self.assertRaises(ValueError, msg=req):
                    canlog.request_frame(req)
        for bad in ("14FFFFFF", "8502", "1003", "2701", "3101FF00", "2E0101AA", "1101", "3E00"):
            with self.assertRaises(ValueError, msg=bad):
                canlog.request_frame(bad)

    def test_defaults_are_reads_of_the_engine_ecu(self):
        for r in canlog.DEFAULT_REQUESTS:
            f = canlog.request_frame(r)
            self.assertTrue(f.startswith("t7E0802"))
            self.assertIn(f[7:9], ("01", "21", "1A"))


class MultiModuleTest(unittest.TestCase):
    def test_request_frame_other_module(self):
        self.assertEqual(canlog.request_frame("2101", to=0x7D1), "t7D180221010000000000")
        self.assertEqual(canlog.request_frame("2101", to=0x7DF), "t7DF80221010000000000")

    def test_request_frame_refuses_ids(self):
        for to in (0x6FF, 0x7F8, 0x7FF, 0x000, 0x18DAF110):
            with self.assertRaises(ValueError, msg=hex(to)):
                canlog.request_frame("2101", to=to)

    def test_replay_two_modules(self):
        from canlog import MultiReassembler
        frames = [(0x7E0, "02 21 01 00 00 00 00 00"), (0x7D1, "02 21 01 00 00 00 00 00"),
                  (0x7E8, "10 0A 61 01 01 02 03 04"), (0x7D9, "03 61 01 AA 00 00 00 00"),
                  (0x7E0, "30 00 00 00 00 00 00 00"), (0x7E8, "21 05 06 07 08 09 00 00")]
        r, out = MultiReassembler(), []
        for i, (cid, hx) in enumerate(frames):
            out += r.feed(i * 10, cid, bytes.fromhex(hx))
        out += r.finish()
        self.assertEqual(sorted((b.module, b.request, b.status) for b in out),
                         [("7D1", "2101", "ok"), ("7E0", "2101", "ok")])

    def test_replay_rebuilds_d52_replies(self):
        from canlog import MultiReassembler
        frames = [(0x7D1, "03 19 02 FF 00 00 00 00"),
                  (0x7D9, "10 0B 59 02 FF 12 34 56"), (0x7D1, "30 00 00 00 00 00 00 00"),
                  (0x7D9, "21 2F AB CD EF 08 00 00"),
                  (0x7D1, "02 06 00 00 00 00 00 00"), (0x7D9, "06 46 00 C0 00 00 01 00"),
                  (0x7D1, "01 0A 00 00 00 00 00 00"), (0x7D9, "02 4A 00 00 00 00 00 00"),
                  (0x7D1, "04 18 02 FF 00 00 00 00"), (0x7D9, "03 7F 18 11 00 00 00 00")]
        r, out = MultiReassembler(), []
        for i, (cid, hx) in enumerate(frames):
            out += r.feed(i * 10, cid, bytes.fromhex(hx))
        out += r.finish()
        got = [(b.module, b.request, b.status, b.data.hex().upper()) for b in out]
        self.assertEqual(got[0], ("7D1", "1902FF", "ok", "5902FF123456 2FABCDEF08".replace(" ", "")))
        self.assertEqual([g[1] for g in got], ["1902FF", "0600", "0A", "1802FF00"])
        self.assertEqual(got[3][2], "refused")

    def test_reply_on_other_id_ignored(self):
        from canlog import MultiReassembler
        r = MultiReassembler()
        out = r.feed(0, 0x7D1, bytes.fromhex("0221010000000000"))
        out += r.feed(10, 0x7DA, bytes.fromhex("0361010000000000"))
        self.assertEqual(out + r.finish(), [])


class FunctionalAndOrphanTest(unittest.TestCase):
    def _run(self, frames):
        from canlog import MultiReassembler
        r, out = MultiReassembler(), []
        for i, (cid, hx) in enumerate(frames):
            out += r.feed(i * 10, cid, bytes.fromhex(hx))
        return out + r.finish()

    def test_functional_request_single_frame_reply(self):
        (b,) = self._run([(0x7DF, "02 01 0C 00 00 00 00 00"), (0x7E8, "04 41 0C 0C 30 00 00 00")])
        self.assertEqual((b.module, b.request, b.status, b.data.hex()), ("7DF", "010C", "ok", "410c0c30"))

    def test_functional_request_multi_frame_reply(self):
        blocks = self._run([(0x7DF, "02 21 01 00 00 00 00 00"), (0x7E8, "10 0A 61 01 01 02 03 04"),
                            (0x7E0, "30 00 00 00 00 00 00 00"), (0x7E8, "21 05 06 07 08 09 00 00")])
        self.assertEqual([(b.module, b.request, b.status, b.declared) for b in blocks],
                         [("7DF", "2101", "ok", 10)])

    def test_functional_two_ecus_answer(self):
        blocks = self._run([(0x7DF, "02 01 0C 00 00 00 00 00"), (0x7E8, "04 41 0C 0C 30 00 00 00"),
                            (0x7E9, "04 41 0C 0D 30 00 00 00")])
        self.assertEqual(sorted(b.data.hex() for b in blocks), ["410c0c30", "410c0d30"])

    def test_replies_without_a_request_are_kept(self):
        (b,) = self._run([(0x7E8, "04 41 0C 0C 30 00 00 00")])
        self.assertEqual((b.module, b.request, b.status), ("7E0", "", "ok"))


class EndToEndTest(unittest.TestCase):
    def test_ask_over_a_fake_adapter(self):
        """A fake adapter that answers like the firmware: z, echo, then the ECU's reply."""
        import pty, threading, tempfile, io, contextlib
        m, s = pty.openpty()
        written = []
        stop = threading.Event()
        replies = {
            "t7E080221010000000000": ["t7E881008610111223344"] + ["t7E88210102030405AAAA"],
            "t7E0802010C0000000000": ["t7E8804410C0C80000000"],
            "t7E080221990000000000": ["t7E88037F211200000000"],
        }

        def adapter():
            buf = b""
            while not stop.is_set():
                try:
                    buf += os.read(m, 256)
                except OSError:
                    return
                while b"\r" in buf:
                    cmd, buf = buf.split(b"\r", 1)
                    cmd = cmd.decode()
                    written.append(cmd)
                    if cmd == "F":
                        os.write(m, b"F00\r")
                    elif cmd.startswith("t"):
                        out = "z\r" + cmd + "\r" + "".join(x + "\r" for x in replies.get(cmd, []))
                        if cmd in replies and len(replies[cmd]) > 1:  # the adapter's own flow control
                            out = "z\r" + cmd + "\r" + replies[cmd][0] + "\rt7E083000000000000000\r" + replies[cmd][1] + "\r"
                        os.write(m, out.encode())
                    else:
                        os.write(m, b"\r")

        th = threading.Thread(target=adapter, daemon=True)
        th.start()
        with tempfile.TemporaryDirectory() as d:
            out = io.StringIO()
            with contextlib.redirect_stdout(out):
                canlog.main(["ask", "010C", "2101", "2199", "--port", os.ttyname(s), "--out", d, "--seconds", "10"])
            stop.set()
            rows = open(glob.glob(os.path.join(d, "blocks-*.csv"))[0]).read().splitlines()
        self.assertEqual(written[:3], ["C", "S6", "O"])
        self.assertEqual(written[-1], "L")
        sent = [w for w in written if w.startswith("t")]
        self.assertEqual(sent, ["t7E0802010C0000000000", "t7E080221010000000000", "t7E080221990000000000"])
        self.assertTrue(all(w in ("C", "S6", "O", "L", "F") or w in sent for w in written))
        self.assertEqual([r.split(",")[2:7] for r in rows[1:]],
                         [["7E0", "010C", "ok", "4", "4"], ["7E0", "2101", "ok", "8", "8"],
                          ["7E0", "2199", "refused", "3", "3"]])
        self.assertIn("1 complete passes over 3 requests", out.getvalue())

    def test_ask_waits_until_the_adapter_accepts_open(self):
        """V1015 refuses O (BEL) for its first 3 s; canlog sends O again and asks nothing until one is accepted."""
        import pty, threading, tempfile, io, contextlib
        m, s = pty.openpty()
        written, stop, opens = [], threading.Event(), [0]

        def adapter():
            buf = b""
            while not stop.is_set():
                try:
                    buf += os.read(m, 256)
                except OSError:
                    return
                while b"\r" in buf:
                    cmd, buf = buf.split(b"\r", 1)
                    cmd = cmd.decode()
                    written.append(cmd)
                    if cmd == "O":
                        opens[0] += 1
                        os.write(m, b"\a" if opens[0] <= 2 else b"\r")
                    elif cmd == "F":
                        os.write(m, b"F00\r")
                    elif cmd.startswith("t"):
                        os.write(m, ("z\r" + cmd + "\rt7E8804410C0C80000000\r").encode())
                    else:
                        os.write(m, b"\r")

        threading.Thread(target=adapter, daemon=True).start()
        with tempfile.TemporaryDirectory() as d:
            with contextlib.redirect_stdout(io.StringIO()):
                canlog.main(["ask", "010C", "--port", os.ttyname(s), "--out", d, "--seconds", "4", "--passes", "1"])
            stop.set()
        self.assertEqual(opens[0], 3)
        first_t = next(i for i, w in enumerate(written) if w.startswith("t"))
        self.assertEqual([w for w in written[:first_t] if w == "O"], ["O", "O", "O"])
        self.assertIn("t7E0802010C0000000000", written)

    def test_ask_gives_up_when_the_adapter_never_accepts_open(self):
        """An adapter that refuses every O: canlog asks nothing, says why, and leaves the adapter silent."""
        import pty, threading, tempfile, io, contextlib
        m, s = pty.openpty()
        written, stop = [], threading.Event()

        def adapter():
            buf = b""
            while not stop.is_set():
                try:
                    buf += os.read(m, 256)
                except OSError:
                    return
                while b"\r" in buf:
                    cmd, buf = buf.split(b"\r", 1)
                    written.append(cmd.decode())
                    os.write(m, b"\a" if cmd == b"O" else (b"F00\r" if cmd == b"F" else b"\r"))

        threading.Thread(target=adapter, daemon=True).start()
        old = canlog.OPEN_GIVE_UP_S
        canlog.OPEN_GIVE_UP_S = 2.5
        try:
            with tempfile.TemporaryDirectory() as d:
                out = io.StringIO()
                with contextlib.redirect_stdout(out):
                    canlog.main(["ask", "010C", "--port", os.ttyname(s), "--out", d, "--seconds", "8"])
                stop.set()
        finally:
            canlog.OPEN_GIVE_UP_S = old
        self.assertFalse(any(w.startswith("t") for w in written))
        self.assertGreaterEqual(written.count("O"), 2)
        self.assertEqual(written[-1], "L")
        self.assertIn("would not start asking", out.getvalue())

    def test_replay_writes_blocks(self):
        with tempfile.TemporaryDirectory() as d:
            log, csv = os.path.join(d, "can.log"), os.path.join(d, "blocks.csv")
            with open(log, "w") as f:
                f.write("# start_epoch_ms=1000000 port=test\n")
                for i, (can_id, hx) in enumerate(VIN_FRAMES + BLOCK_2101_FIRST_FIVE):
                    f.write(f"{i * 10} {slcan(can_id, hx)}\n")
            canlog.main(["replay", log, "--csv", csv, "--quiet"])
            rows = open(csv).read().splitlines()
            self.assertEqual(rows[0], canlog.CSV_HEADER)
            self.assertTrue(rows[1].startswith("1000010,10,7E0,0902,ok,20,20,49 02 01 4D"))
            self.assertTrue(rows[2].startswith("1000060,60,7E0,2101,short,40,34,61 01 FF"))

    def test_capture_over_a_fake_serial_port(self):
        master, slave = pty.openpty()
        sent = []

        def adapter():
            buf = b""
            while buf.count(b"\r") < 3:
                buf += os.read(master, 64)
            sent.extend(buf.split(b"\r")[:3])
            for can_id, hx in VIN_FRAMES:
                os.write(master, (slcan(can_id, hx) + "\r").encode())
            os.write(master, b"t3168051AF80C1A00007F\r")

        threading.Thread(target=adapter, daemon=True).start()
        with tempfile.TemporaryDirectory() as d:
            import contextlib
            with contextlib.redirect_stdout(io.StringIO()) as out:
                canlog.main(["capture", "--port", os.ttyname(slave), "--out", d, "--seconds", "1"])
            files = sorted(os.listdir(d))
            self.assertEqual(len(files), 2)
            blocks = open(os.path.join(d, files[0])).read().splitlines()
            raw = open(os.path.join(d, files[1])).read().splitlines()
        self.assertEqual(sent, [b"C", b"S6", b"L"])
        self.assertEqual(len(raw), 1 + 6)
        self.assertIn(",7E0,0902,ok,20,20,", blocks[1])
        self.assertIn("6 frames, 3 distinct ids", out.getvalue())


if __name__ == "__main__":
    unittest.main()
