#include "guard.h"

#include <stddef.h>

bool guard_service_allowed(uint8_t service) {
    switch (service) {
    case 0x01: // current data
    case 0x02: // freeze-frame data
    case 0x03: // stored trouble codes
    case 0x07: // pending trouble codes
    case 0x09: // vehicle information
    case 0x1A: // KWP2000 read ECU identification
    case 0x21: // KWP2000 read data by local id
    case 0x22: // UDS read data by id
        return true;
    default:
        return false;
    }
}

static bool is_physical_request_id(const heard_t *heard, uint32_t can_id) {
    if (can_id < 0x700 || can_id > 0x7F7 || can_id == 0x7DF)
        return false;
    return heard != NULL && !heard_refuses(heard, can_id); // no heard set: refuse (fail closed)
}

bool guard_request_id_allowed(const heard_t *heard, uint32_t can_id) {
    return can_id == 0x7DF || is_physical_request_id(heard, can_id);
}

bool guard_tx_frame_allowed(const heard_t *heard, uint32_t can_id, const uint8_t *data, uint8_t dlc) {
    if (data == NULL || dlc == 0 || dlc > 8 || !guard_request_id_allowed(heard, can_id))
        return false;

    uint8_t pci = data[0];
    if ((pci & 0xF0) == 0x00) { // single frame
        uint8_t len = pci & 0x0F;
        if (len == 0 || len > 7 || len > dlc - 1)
            return false;
        return guard_service_allowed(data[1]);
    }
    if (pci == 0x30) // flow control, continue to send
        return dlc >= 3 && is_physical_request_id(heard, can_id);

    return false;
}
