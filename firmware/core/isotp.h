// ISO-TP (ISO 15765-2) for a diagnostic tester on classic CAN, normal addressing.
// The board sends single-frame requests built by the host and checked by the guard;
// the only frame it builds itself is the flow control for a reply's first frame.
// Pure C with no hardware dependencies, so it is tested on the host.
#ifndef CARDIAG_ISOTP_H
#define CARDIAG_ISOTP_H

#include <stdint.h>

#define ISOTP_PAD_BYTE 0x00

// Builds "continue to send, no block limit, no delay": 30 00 00 + padding.
void isotp_build_flow_control(uint8_t out[8]);

#endif
