#include "guard.h"

#include <stddef.h>

bool guard_service_allowed(uint8_t service) {
    switch (service) {
    case 0x01: // current data
    case 0x02: // freeze-frame data
    case 0x03: // stored trouble codes
    case 0x06: // on-board test results (D52)
    case 0x07: // pending trouble codes
    case 0x09: // vehicle information
    case 0x0A: // permanent trouble codes (D52)
    case 0x18: // KWP2000 read DTCs by status (D52)
    case 0x19: // UDS read DTC information (D52)
    case 0x1A: // KWP2000 read ECU identification
    case 0x21: // KWP2000 read data by local id
    case 0x22: // UDS read data by id
        return true;
    default:
        return false;
    }
}

static bool physical_id_allowed(const heard_t *heard, uint32_t can_id) {
    if (!is_physical_request_id(can_id))
        return false;
    return heard != NULL && !heard_refuses(heard, can_id); // no heard set: refuse (fail closed)
}

bool guard_request_id_allowed(const heard_t *heard, uint32_t can_id) {
    return can_id == 0x7DF || physical_id_allowed(heard, can_id);
}

bool guard_tx_frame_allowed(const heard_t *heard, const can_frame_t *frame) {
    if (frame == NULL || frame->extended || frame->remote)
        return false;
    const uint8_t *data = frame->data;
    uint8_t dlc = frame->dlc;
    if (dlc == 0 || dlc > 8 || !guard_request_id_allowed(heard, frame->id))
        return false;

    uint8_t pci = data[0];
    if ((pci & 0xF0) == 0x00) { // single frame
        uint8_t len = pci & 0x0F;
        if (len == 0 || len > 7 || len > dlc - 1)
            return false;
        for (uint8_t i = (uint8_t)(len + 1); i < dlc; i++)
            if (data[i] != 0x00) // padding must be zero, so nothing rides along after the request
                return false;
        return guard_service_allowed(data[1]);
    }
    if (pci == 0x30) // flow control, continue to send
        return dlc >= 3 && physical_id_allowed(heard, frame->id);

    return false;
}
