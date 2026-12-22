// The serial protocol spoken over USB: SLCAN (Lawicel), which python-can,
// SavvyCAN and Linux slcand already understand.
// Starts listen-only. After 'O' it accepts 't' transmit commands, but only for
// frames that pass the read-only guard (D2, D22); 'L' or 'C' makes it silent again.
// 'O' itself is refused until the board has heard the car long enough (bus_steady).
#ifndef CARDIAG_SLCAN_H
#define CARDIAG_SLCAN_H

#include <stddef.h>
#include "can_frame.h"
#include "heard.h"

#define SLCAN_MAX_LINE 32
#define SLCAN_BELL '\a' // the protocol's error reply

#define SLCAN_STATUS_RX_OVERFLOW 0x01 // frames were dropped since the last 'F'
#define SLCAN_STATUS_TX_FAULT 0x80    // a transmit was abandoned; adapter went silent

typedef struct {
    bool streaming;  // frames are forwarded to the host
    bool tx_enabled; // 'O' was received: guarded transmit commands are accepted
    const heard_t *heard; // ids the car has been heard using; requests to them are refused (D46)
    bool bus_steady; // set by the caller before each command: bus_stats_steady(); 'O' is refused while false
} slcan_state_t;

#define SLCAN_VERSION "V1015"
#ifdef CARDIAG_BENCH
#define SLCAN_NAME "NCDB1" // the bench image (D60): the app does not take it for a car adapter
#else
#define SLCAN_NAME "NCDG1"
#endif

typedef enum {
    SLCAN_DO_NOTHING,
    SLCAN_DO_LISTEN,   // stop driving the bus (listen-only)
    SLCAN_DO_NORMAL,   // allow transmitting
    SLCAN_DO_TRANSMIT, // send req->frame; it has already passed the guard
} slcan_do_t;

typedef struct {
    slcan_do_t what;
    can_frame_t frame;
} slcan_request_t;

// heard may be NULL, which refuses every physical request id.
void slcan_init(slcan_state_t *s, const heard_t *heard);

// Writes one frame as a line ending in '\r' (not NUL-terminated).
// Returns its length, or 0 if the frame is invalid.
size_t slcan_format_frame(const can_frame_t *frame, char out[SLCAN_MAX_LINE]);

// Handles one command line from the host (without its '\r').
// status: SLCAN_STATUS_* bits to report for 'F'.
// Writes the reply into out and returns its length; *req says what the
// caller must do. If a transmit then fails, the caller replies BEL instead.
// A 't' line is pre-checked here against the heard table without a lock, so the
// caller must run heard_expire (interrupts off) before every call; the real,
// locked check is the caller's send_guarded.
size_t slcan_handle_command(slcan_state_t *s, const char *line, size_t len,
                            uint8_t status, char out[SLCAN_MAX_LINE], slcan_request_t *req);

#endif
