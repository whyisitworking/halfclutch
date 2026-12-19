// ISO-TP (ISO 15765-2) for a diagnostic tester on classic CAN, normal addressing.
// Sends single-frame requests only; reassembles single- and multi-frame replies.
// Pure C with no hardware dependencies, so it is tested on the host.
#ifndef CARDIAG_ISOTP_H
#define CARDIAG_ISOTP_H

#include <stddef.h>
#include <stdbool.h>
#include <stdint.h>

#define ISOTP_MAX_PAYLOAD 4095
#define ISOTP_PAD_BYTE 0x00
// Longest allowed gap between frames of one multi-frame reply (N_Cr).
#define ISOTP_FRAME_TIMEOUT_MS 1000

typedef enum {
    ISOTP_NONE,      // frame consumed, nothing to report yet
    ISOTP_COMPLETE,  // rx->buf[0..rx->len) holds a whole message
    ISOTP_NEED_FC,   // first frame accepted: caller must send a flow-control frame
    ISOTP_ERROR,     // see rx->error; reception was abandoned
} isotp_result_t;

typedef enum {
    ISOTP_ERR_NONE,
    ISOTP_ERR_BAD_LENGTH,
    ISOTP_ERR_UNEXPECTED_CF,
    ISOTP_ERR_SEQUENCE,
    ISOTP_ERR_TIMEOUT,
    ISOTP_ERR_BAD_PCI,
} isotp_error_t;

typedef struct {
    uint8_t buf[ISOTP_MAX_PAYLOAD];
    uint16_t len;        // bytes received so far; the full length once complete
    uint16_t expected;   // total length announced by the first frame
    uint8_t next_sn;
    bool active;         // a multi-frame reply is in progress
    uint32_t last_ms;
    isotp_error_t error;
} isotp_rx_t;

// Builds an 8-byte single frame. Returns 0, or -1 if len is 0 or more than 7.
int isotp_build_single(const uint8_t *payload, size_t len, uint8_t out[8]);

// Builds "continue to send, no block limit, no delay": 30 00 00 + padding.
void isotp_build_flow_control(uint8_t out[8]);

void isotp_rx_init(isotp_rx_t *rx);

// Feeds one received CAN frame from the ECU being listened to.
isotp_result_t isotp_rx_feed(isotp_rx_t *rx, const uint8_t *data, uint8_t dlc, uint32_t now_ms);

#endif
