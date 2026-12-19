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

static bool is_physical_request_id(uint32_t can_id) {
    return can_id >= 0x7E0 && can_id <= 0x7E7;
}

bool guard_request_id_allowed(uint32_t can_id) {
    return can_id == 0x7DF || is_physical_request_id(can_id);
}

bool guard_tx_frame_allowed(uint32_t can_id, const uint8_t *data, uint8_t dlc) {
    if (data == NULL || dlc == 0 || dlc > 8 || !guard_request_id_allowed(can_id))
        return false;

    uint8_t pci = data[0];
    if ((pci & 0xF0) == 0x00) { // single frame
        uint8_t len = pci & 0x0F;
        if (len == 0 || len > 7 || len > dlc - 1)
            return false;
        return guard_service_allowed(data[1]);
    }
    if (pci == 0x30) // flow control, continue to send
        return dlc >= 3 && is_physical_request_id(can_id);

    return false;
}
