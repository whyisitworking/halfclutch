// Read-only guard (docs/DECISIONS.md D2, D10).
// Every frame the firmware wants to transmit must pass guard_tx_frame_allowed()
// immediately before it is handed to the CAN driver.
#ifndef CARDIAG_GUARD_H
#define CARDIAG_GUARD_H

#include <stdbool.h>
#include <stdint.h>

// Diagnostic services that only read: 01, 02, 03, 07, 09, 1A, 21, 22.
bool guard_service_allowed(uint8_t service);

// OBD request ids on 11-bit CAN: 7DF (functional) and 7E0-7E7 (physical).
bool guard_request_id_allowed(uint32_t can_id);

// True only for:
//  - an ISO-TP single frame carrying an allowed service, to an allowed id;
//  - an ISO-TP flow-control "continue to send" frame, to a physical id.
bool guard_tx_frame_allowed(uint32_t can_id, const uint8_t *data, uint8_t dlc);

#endif
