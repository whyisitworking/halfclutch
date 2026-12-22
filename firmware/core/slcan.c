#include "slcan.h"

#include <string.h>

#include "guard.h"

static const char HEX[] = "0123456789ABCDEF";

void slcan_init(slcan_state_t *s, const heard_t *heard) {
    s->heard = heard;
    s->streaming = true;
    s->tx_enabled = false;
    s->bus_steady = false;
}

size_t slcan_format_frame(const can_frame_t *frame, char out[SLCAN_MAX_LINE]) {
    uint32_t max_id = frame->extended ? 0x1FFFFFFF : 0x7FF;
    if (frame->dlc > 8 || frame->id > max_id)
        return 0;

    size_t n = 0;
    if (frame->remote)
        out[n++] = frame->extended ? 'R' : 'r';
    else
        out[n++] = frame->extended ? 'T' : 't';

    for (int shift = frame->extended ? 28 : 8; shift >= 0; shift -= 4)
        out[n++] = HEX[(frame->id >> shift) & 0xF];
    out[n++] = HEX[frame->dlc];

    if (!frame->remote) {
        for (uint8_t i = 0; i < frame->dlc; i++) {
            out[n++] = HEX[frame->data[i] >> 4];
            out[n++] = HEX[frame->data[i] & 0xF];
        }
    }
    out[n++] = '\r';
    return n;
}

static size_t reply(char out[SLCAN_MAX_LINE], const char *text) {
    size_t n = strlen(text);
    memcpy(out, text, n);
    return n;
}

static int hex_value(char c) {
    if (c >= '0' && c <= '9') return c - '0';
    if (c >= 'A' && c <= 'F') return c - 'A' + 10;
    if (c >= 'a' && c <= 'f') return c - 'a' + 10;
    return -1;
}

// Parses "tIIILDD..." into frame. Accepts only what we would ever send:
// an 11-bit id, exactly 8 data bytes, an ISO-TP single frame, and it must
// pass the read-only guard.
static bool parse_request_frame(const slcan_state_t *s, const char *line, size_t len, can_frame_t *frame) {
    if (len != 21 || line[0] != 't' || line[4] != '8')
        return false;
    uint32_t id = 0;
    for (int i = 1; i <= 3; i++) {
        int v = hex_value(line[i]);
        if (v < 0)
            return false;
        id = (id << 4) | (uint32_t)v;
    }
    for (int i = 0; i < 8; i++) {
        int hi = hex_value(line[5 + 2 * i]), lo = hex_value(line[6 + 2 * i]);
        if (hi < 0 || lo < 0)
            return false;
        frame->data[i] = (uint8_t)((hi << 4) | lo);
    }
    frame->id = id;
    frame->extended = false;
    frame->remote = false;
    frame->dlc = 8;
    if ((frame->data[0] & 0xF0) != 0x00) // the adapter sends flow control itself
        return false;
    return guard_tx_frame_allowed(s->heard, frame);
}

size_t slcan_handle_command(slcan_state_t *s, const char *line, size_t len,
                            uint8_t status, char out[SLCAN_MAX_LINE], slcan_request_t *req) {
    req->what = SLCAN_DO_NOTHING;
    if (len == 0)
        return reply(out, "\r");

    switch (line[0]) {
    case 'O': // open, may transmit guarded requests, once the car has been heard long enough
        if (!s->bus_steady) { // refused: fail closed, as 'L'
            s->tx_enabled = false;
            req->what = SLCAN_DO_LISTEN;
            return reply(out, "\a");
        }
        s->streaming = true;
        s->tx_enabled = true;
        req->what = SLCAN_DO_NORMAL;
        return reply(out, "\r");
    case 'L': // open, listen-only
        s->streaming = true;
        s->tx_enabled = false;
        req->what = SLCAN_DO_LISTEN;
        return reply(out, "\r");
    case 'C': // close
        s->streaming = false;
        s->tx_enabled = false;
        req->what = SLCAN_DO_LISTEN;
        return reply(out, "\r");
    case 't': // transmit one guarded request frame
        if (!s->tx_enabled || !parse_request_frame(s, line, len, &req->frame))
            return reply(out, "\a");
        req->what = SLCAN_DO_TRANSMIT;
        return reply(out, "z\r");
    case 'S': // bit rate: the bus runs at 500 kbit/s (S6) and nothing else
        return reply(out, (len == 2 && line[1] == '6') ? "\r" : "\a");
    case 'V':
        return reply(out, SLCAN_VERSION "\r");
    case 'N':
        return reply(out, SLCAN_NAME "\r");
    case 'F': // status flags
        out[0] = 'F';
        out[1] = HEX[status >> 4];
        out[2] = HEX[status & 0xF];
        out[3] = '\r';
        return 4;
    default:
        // Includes T, r, R: extended and remote frames are never sent. Also
        // D, H and E, which only the bench image answers (D60).
        return reply(out, "\a");
    }
}
