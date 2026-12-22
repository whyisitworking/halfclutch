#!/usr/bin/env python3
"""Log CAN frames from the RP2350 adapter and rebuild whole diagnostic replies.

capture is listen-only: the only bytes it writes to the adapter are the SLCAN
commands in ALLOWED_COMMANDS, none of which puts a frame on the bus (D2, D12).
ask also sends read requests to the engine ECU, or any module with --to (D22, D46): single frames for the
services in READ_SERVICES, each checked by request_frame() before it is written.
The adapter checks them again and sends the flow control itself.

  python3 canlog.py capture            # log from the adapter until Ctrl-C
  python3 canlog.py ask                # ask for Mode 21 blocks and log the replies
  python3 canlog.py replay can-....log # rebuild blocks from a saved log

Needs only the Python standard library.
"""
import argparse
import glob
import os
import select
import sys
import termios
import time
import tty
from collections import Counter
from datetime import datetime

REQUEST_ID = 0x7E0   # tester -> engine ECU
RESPONSE_ID = 0x7E8  # engine ECU -> tester

# close, 500 kbit/s, open listen-only, version, status flags
ALLOWED_COMMANDS = ("C", "S6", "L", "V", "F")

# Services that only read (D2, D52). ask refuses anything else, 14 (clear codes) included.
READ_SERVICES = (0x01, 0x02, 0x03, 0x06, 0x07, 0x09, 0x0A, 0x18, 0x19, 0x1A, 0x21, 0x22)
DEFAULT_REQUESTS = ("010C 2101 2102 2103 2104 2105 2106 2107 2108 210C 210E 2126 2127 219F 21F1 "
                    "1A80 1A8C 1A90").split()
REPLY_TIMEOUT_S = 3.0
OPEN_SETTLE_S = 1.5  # an O with no BEL by then was accepted; a BEL can lag behind a busy bus's frames
OPEN_GIVE_UP_S = 10  # the board allows O after 3 s of steady bus

CSV_HEADER = "epoch_ms,t_ms,module,request,status,declared,read,data"
FUNCTIONAL_ID = 0x7DF  # asks every module at once


def check_command(cmd):
    """Refuses anything that is not a known non-transmitting command."""
    if cmd not in ALLOWED_COMMANDS:
        raise ValueError(f"refused to send {cmd!r}: not a listen-only command")
    return cmd


def is_physical_request_id(can_id):
    return 0x700 <= can_id <= 0x7F7 and can_id != FUNCTIONAL_ID


def request_frame(request, to=REQUEST_ID):
    """'2101' -> 't7E080221010000000000'. Refuses anything that is not a read.

    to is 0x7DF or a 0x700..0x7F7 id (D46); the adapter checks it again.
    """
    if not (to == FUNCTIONAL_ID or is_physical_request_id(to)):
        raise ValueError(f"refused id {to:#x}: not 0x7DF or 0x700..0x7F7")
    try:
        payload = bytes.fromhex(request.replace(" ", ""))
    except ValueError:
        raise ValueError(f"refused {request!r}: not hex")
    if not 1 <= len(payload) <= 7 or payload[0] not in READ_SERVICES:
        raise ValueError(f"refused {request!r}: not a read-only request")
    data = bytes([len(payload)]) + payload + bytes(7 - len(payload))
    return f"t{to:03X}8{data.hex().upper()}"


def parse_slcan(line):
    """'t7E8803410C0AF0' -> (0x7E8, bytes). Returns None for anything else."""
    line = line.strip()
    try:
        if line[:1] == "t":
            can_id, rest = int(line[1:4], 16), line[4:]
        elif line[:1] == "T":
            can_id, rest = int(line[1:9], 16), line[9:]
        else:
            return None
        n = int(rest[0], 16)
        if n > 8 or len(rest) < 1 + 2 * n:
            return None
        return can_id, bytes.fromhex(rest[1:1 + 2 * n])
    except (ValueError, IndexError):
        return None


class Block:
    def __init__(self, t_ms, request, status, declared, data, module="7E0"):
        self.t_ms, self.request, self.status = t_ms, request, status
        self.declared, self.data, self.module = declared, data, module

    def csv(self, epoch0_ms=0):
        hexdata = " ".join(f"{b:02X}" for b in self.data)
        return (f"{epoch0_ms + self.t_ms},{self.t_ms},{self.module},{self.request},{self.status},"
                f"{self.declared},{len(self.data)},{hexdata}")


class Reassembler:
    """Rebuilds ISO-TP messages by watching both sides of a conversation.

    status is one of:
      ok        the whole reply was seen
      short     the reply stopped before its declared length
      gap       a consecutive frame was missing or out of order
      refused   the ECU answered 7F (negative response); data holds it
    "Please wait" replies (7F xx 78) are skipped; the real reply follows.
    """

    def __init__(self, request_id=REQUEST_ID, response_id=RESPONSE_ID):
        self.request_id, self.response_id = request_id, response_id
        self.request = ""
        self.module = f"{request_id:03X}"
        self._reset()

    def _reset(self):
        self.buf, self.declared, self.next_seq, self.start, self.bad = None, 0, 0, 0, False

    def _flush(self, out):
        if self.buf is not None:
            status = "gap" if self.bad else "short"
            out.append(Block(self.start, self.request, status, self.declared, bytes(self.buf), self.module))
        self._reset()

    def _done(self, out, t_ms, data, declared):
        if len(data) >= 3 and data[0] == 0x7F:
            if data[2] == 0x78:  # response pending
                return
            out.append(Block(t_ms, self.request, "refused", declared, data, self.module))
        else:
            out.append(Block(t_ms, self.request, "ok", declared, data, self.module))

    def feed(self, t_ms, can_id, data):
        """Takes one frame; returns the blocks it completed (usually none)."""
        out = []
        if not data:
            return out
        kind = data[0] >> 4
        if can_id == self.request_id:
            if kind == 0 and 1 <= (data[0] & 0x0F) <= len(data) - 1:
                self._flush(out)
                n = data[0] & 0x0F
                self.request = data[1:1 + n].hex().upper()
            return out  # flow-control frames from the tester are ignored
        if can_id != self.response_id:
            return out
        if kind == 0:
            self._flush(out)
            n = data[0] & 0x0F
            if 1 <= n <= len(data) - 1:
                self._done(out, t_ms, data[1:1 + n], n)
        elif kind == 1 and len(data) >= 2:
            self._flush(out)
            self.declared = ((data[0] & 0x0F) << 8) | data[1]
            self.buf, self.next_seq, self.start = bytearray(data[2:]), 1, t_ms
        elif kind == 2 and self.buf is not None:
            if (data[0] & 0x0F) != self.next_seq:
                self.bad = True
            self.next_seq = ((data[0] & 0x0F) + 1) & 0x0F
            self.buf += data[1:]
            if len(self.buf) >= self.declared:
                block, declared, start, bad = bytes(self.buf[:self.declared]), self.declared, self.start, self.bad
                self._reset()
                if bad:
                    out.append(Block(start, self.request, "gap", declared, block, self.module))
                else:
                    self._done(out, start, block, declared)
        return out

    def finish(self):
        out = []
        self._flush(out)
        return out


class MultiReassembler:
    """One Reassembler per request id; the reply id is the request id + 8.

    The 0x7E0/0x7E8 pair always exists, so replies seen without their request
    still give blocks. Other pairs are created when a single-frame read request
    is seen on a 0x700..0x7F7 id. A request to 0x7DF is answered by 0x7E8..0x7EF:
    while it is the latest request, replies on those ids are rebuilt as module
    7DF, one reassembler per answering id. Replies on any other id are ignored.
    """

    def __init__(self):
        self.pairs = {REQUEST_ID: Reassembler()}
        self.by_id = {}  # frame id -> the pairs that want it, in creation order
        self._index(self.pairs[REQUEST_ID])
        self.functional = {}
        self.last_request_id = None
        self.functional_request = ""

    def _index(self, re_):
        for i in (re_.request_id, re_.response_id):
            self.by_id.setdefault(i, []).append(re_)

    def feed(self, t_ms, can_id, data):
        out = []
        is_request = (data and (is_physical_request_id(can_id) or can_id == FUNCTIONAL_ID)
                      and data[0] >> 4 == 0 and 1 <= (data[0] & 0x0F) <= len(data) - 1
                      and data[1] in READ_SERVICES)
        if is_request:
            self.last_request_id = can_id
            if can_id == FUNCTIONAL_ID:
                self.functional_request = data[1:1 + (data[0] & 0x0F)].hex().upper()
                for re_ in self.functional.values():
                    out += re_.feed(t_ms, can_id, data)
                return out
            if can_id not in self.pairs:
                self.pairs[can_id] = Reassembler(can_id, can_id + 8)
                self._index(self.pairs[can_id])
        elif self.last_request_id == FUNCTIONAL_ID and 0x7E8 <= can_id <= 0x7EF:
            if can_id not in self.functional:
                re_ = Reassembler(FUNCTIONAL_ID, can_id)
                re_.module, re_.request = f"{FUNCTIONAL_ID:03X}", self.functional_request
                self.functional[can_id] = re_
            return self.functional[can_id].feed(t_ms, can_id, data)
        for re_ in self.by_id.get(can_id, ()):
            out += re_.feed(t_ms, can_id, data)
        return out

    def finish(self):
        out = []
        for re_ in list(self.pairs.values()) + list(self.functional.values()):
            out += re_.finish()
        return out


class Session:
    """Shared by capture and replay: counts frames and collects blocks."""

    def __init__(self, block_file, epoch0_ms=0, echo=True):
        self.re, self.block_file, self.epoch0_ms, self.echo = MultiReassembler(), block_file, epoch0_ms, echo
        self.ids, self.frames, self.status, self.replies = Counter(), 0, Counter(), 0
        if block_file:
            block_file.write(CSV_HEADER + "\n")

    def _emit(self, blocks):
        for b in blocks:
            self.replies += 1
            self.status[b.status] += 1
            if self.block_file:
                self.block_file.write(b.csv(self.epoch0_ms) + "\n")
                self.block_file.flush()
            if self.echo and (len(b.data) > 7 or b.status != "ok"):
                print(f"\r{b.t_ms / 1000:9.3f}s  {b.module} {b.request:<6} {b.status:<7} "
                      f"{len(b.data)}/{b.declared} bytes" + " " * 20)

    def line(self, t_ms, text):
        frame = parse_slcan(text)
        if frame is None:
            return False
        self.frames += 1
        self.ids[frame[0]] += 1
        self._emit(self.re.feed(t_ms, *frame))
        return True

    def close(self):
        self._emit(self.re.finish())

    def summary(self):
        lines = [f"{self.frames} frames, {len(self.ids)} distinct ids"]
        s = self.status
        lines.append(f"diagnostic replies: {s['ok']} whole, {s['short']} cut short, "
                     f"{s['gap']} with gaps, {s['refused']} refused")
        if self.ids:
            lines.append("frames per id: " + ", ".join(f"{i:03X}×{n}" for i, n in sorted(self.ids.items())))
        return "\n".join(lines)


def find_port():
    ports = sorted(glob.glob("/dev/cu.usbmodem*"))
    if len(ports) == 1:
        return ports[0]
    if not ports:
        sys.exit("No /dev/cu.usbmodem* port found. Is the adapter plugged in with a data cable?")
    sys.exit("More than one USB serial port; pick one with --port:\n  " + "\n  ".join(ports))


def capture(args):
    port = args.port or find_port()
    os.makedirs(args.out, exist_ok=True)
    stamp = datetime.now().strftime("%Y%m%d-%H%M%S")
    raw_path = os.path.join(args.out, f"can-{stamp}.log")
    csv_path = os.path.join(args.out, f"blocks-{stamp}.csv")
    fd = os.open(port, os.O_RDWR | os.O_NOCTTY | os.O_NONBLOCK)
    tty.setraw(fd)
    termios.tcflush(fd, termios.TCIOFLUSH)

    def send(cmd):
        os.write(fd, (check_command(cmd) + "\r").encode())

    asking = getattr(args, "requests", None)
    to = getattr(args, "to", REQUEST_ID)
    queue = [(r.replace(" ", "").upper(), request_frame(r, to)) for r in asking] if asking else []
    send("C"); send("S6")
    if queue:
        os.write(fd, b"O\r")  # may transmit: only the frames built by request_frame()
    else:
        send("L")
    next_i, waiting_since, replies_seen, passes, refused, tx_fault = 0, None, 0, 0, 0, False
    epoch0 = int(time.time() * 1000)
    t0 = time.monotonic()
    # From V1015 the board refuses O (BEL) until it has heard the car steadily for 3 s.
    # Nothing is asked until an O went unrefused; it is sent again each second until then.
    opened, opened_at, open_refused = not queue, 0.0, False
    print(f"{'Asking' if queue else 'Listening'} on {port}. Ctrl-C to stop.\n  frames: {raw_path}\n  blocks: {csv_path}")
    pending, dropped, last_status, last_flag = b"", False, 0.0, 0.0
    with open(raw_path, "w") as raw, open(csv_path, "w") as blocks:
        raw.write(f"# start_epoch_ms={epoch0} port={port}\n")
        session = Session(blocks, epoch0)
        try:
            while True:
                ready, _, _ = select.select([fd], [], [], 0.2)
                now = time.monotonic() - t0
                if args.seconds and now >= args.seconds:
                    break
                if ready:
                    chunk = os.read(fd, 65536)
                    if not chunk:
                        print("\nAdapter disconnected.")
                        break
                    t_ms = int(now * 1000)
                    refused += chunk.count(b"\a")
                    pending += chunk
                    *lines, pending = pending.replace(b"\a", b"\r").split(b"\r")
                    for ln in lines:
                        text = ln.decode("ascii", "replace").strip()
                        if not text:
                            continue
                        if len(text) == 3 and text[0] == "F":
                            try:
                                flags = int(text[1:], 16)
                            except ValueError:
                                flags = 0
                            dropped = dropped or bool(flags & 0x01)
                            tx_fault = tx_fault or bool(flags & 0x80)
                        if session.line(t_ms, text):
                            raw.write(f"{t_ms} {text}\n")
                if queue and not opened:
                    if refused:
                        refused, open_refused = 0, True
                    if open_refused and now > OPEN_GIVE_UP_S:
                        print("\nThe adapter would not start asking: has it heard the car for 3 s?")
                        break
                    if open_refused and now - opened_at >= 1:
                        os.write(fd, b"O\r"); opened_at, open_refused = now, False
                    elif not open_refused and now - opened_at > OPEN_SETTLE_S:
                        opened = True
                elif queue:
                    if refused or tx_fault:
                        break
                    if waiting_since is not None and session.replies > replies_seen:
                        waiting_since = None
                    if waiting_since is not None and now - waiting_since > REPLY_TIMEOUT_S:
                        print(f"\r{now:9.3f}s  {queue[next_i - 1][0]:<6} no reply" + " " * 30)
                        waiting_since = None
                    if waiting_since is None:
                        if next_i == len(queue):
                            next_i, passes = 0, passes + 1
                            if args.passes and passes >= args.passes:
                                break
                        replies_seen = session.replies
                        os.write(fd, (queue[next_i][1] + "\r").encode())
                        next_i, waiting_since = next_i + 1, now
                if now - last_flag > (1 if queue else 5):
                    send("F"); last_flag = now
                if now - last_status > 1:
                    s = session.status
                    print(f"\r{now:7.0f}s  {session.frames} frames  {len(session.ids)} ids  "
                          f"{s['ok']} whole / {s['short'] + s['gap']} bad replies"
                          + ("  ADAPTER DROPPED FRAMES" if dropped else ""), end="", flush=True)
                    last_status = now
        except KeyboardInterrupt:
            pass
        except OSError as e:
            print(f"\nAdapter error: {e}")
        session.close()
    try:
        send("L")  # leave the adapter silent
        time.sleep(0.05)
    except OSError:
        pass
    try:
        os.close(fd)
    except OSError:
        pass
    print("\n" + session.summary())
    if dropped:
        print("The adapter reported dropped frames: its queue overflowed at some point.")
    if queue:
        print(f"{passes} complete passes over {len(queue)} requests")
    if refused:
        print("The adapter refused a command. Is it running V1015 or newer, and was the request read-only?")
    if tx_fault:
        print("The adapter could not send a frame, went silent and reported a transmit fault.")


def replay(args):
    out = open(args.csv, "w") if args.csv else None
    session = Session(out, 0, echo=not args.quiet)
    with open(args.log) as f:
        for row in f:
            if row.startswith("#"):
                for part in row.split():
                    if part.startswith("start_epoch_ms="):
                        session.epoch0_ms = int(part.split("=")[1])
                continue
            t, _, text = row.strip().partition(" ")
            if t.isdigit():
                session.line(int(t), text)
    session.close()
    if out:
        out.close()
    print(session.summary())


def main(argv=None):
    p = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    sub = p.add_subparsers(dest="cmd", required=True)
    c = sub.add_parser("capture", help="log from the adapter until Ctrl-C")
    c.add_argument("--port", help="serial port (default: the only /dev/cu.usbmodem*)")
    c.add_argument("--out", default="captures", help="folder for the log files (default: captures)")
    c.add_argument("--seconds", type=float, help="stop by itself after this long")
    c.set_defaults(fn=capture)
    a = sub.add_parser("ask", help="ask a module (default the engine ECU) for data and log the replies")
    a.add_argument("requests", nargs="*", default=DEFAULT_REQUESTS,
                   help="requests as hex, e.g. 2101 21F1 010C (default: the known blocks)")
    a.add_argument("--to", type=lambda x: int(x, 16), default=REQUEST_ID,
                   help="request id in hex, 7DF or 700..7F7 (default 7E0)")
    a.add_argument("--passes", type=int, default=1, help="times through the list; 0 = until Ctrl-C (default 1)")
    a.add_argument("--port", help="serial port (default: the only /dev/cu.usbmodem*)")
    a.add_argument("--out", default="captures", help="folder for the log files (default: captures)")
    a.add_argument("--seconds", type=float, help="stop by itself after this long")
    a.set_defaults(fn=capture)
    r = sub.add_parser("replay", help="rebuild blocks from a saved can-*.log")
    r.add_argument("log")
    r.add_argument("--csv", help="write the blocks to this CSV file")
    r.add_argument("--quiet", action="store_true")
    r.set_defaults(fn=replay)
    args = p.parse_args(argv)
    args.fn(args)


if __name__ == "__main__":
    main()
