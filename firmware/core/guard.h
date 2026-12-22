// Read-only guard (docs/DECISIONS.md D2, D10).
// Every frame the firmware wants to transmit must pass guard_tx_frame_allowed()
// immediately before it is handed to the CAN driver.
#ifndef CARDIAG_GUARD_H
#define CARDIAG_GUARD_H

#include <stdbool.h>
#include <stdint.h>

#include "can_ids.h"
#include "heard.h"

// Diagnostic services that only read: 01, 02, 03, 07, 09, 1A, 21, 22 (D2)
// and 06, 0A, 18, 19 (D52). 14 (clear) and everything else is refused.
bool guard_service_allowed(uint8_t service);

// Request ids: 7DF (functional) always; any physical id 700-7F7 that the car
// has not been heard using and that is not the pending reply id of our last
// request (D46, Ruling Y). A NULL heard set refuses every physical id (fail closed); 7DF stays allowed.
bool guard_request_id_allowed(const heard_t *heard, uint32_t can_id);

// True only for a standard (11-bit) data frame that is:
//  - an ISO-TP single frame carrying an allowed service, to an allowed id,
//    with every byte after its payload 0x00 (the padding the app, canlog and
//    the board use); or
//  - an ISO-TP flow-control "continue to send" frame, to a physical id.
// Extended (29-bit) and remote frames are always refused. A NULL frame is refused.
bool guard_tx_frame_allowed(const heard_t *heard, const can_frame_t *frame);

#endif
