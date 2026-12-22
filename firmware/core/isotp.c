#include "isotp.h"

#include <string.h>

void isotp_build_flow_control(uint8_t out[8]) {
    memset(out, ISOTP_PAD_BYTE, 8);
    out[0] = 0x30; // continue to send
    out[1] = 0x00; // no block limit
    out[2] = 0x00; // no minimum gap
}
