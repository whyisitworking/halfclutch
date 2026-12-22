// Ids and windows shared by the guard, the heard set and the tester (D46).
#ifndef CARDIAG_CAN_IDS_H
#define CARDIAG_CAN_IDS_H

#include <stdbool.h>
#include <stdint.h>

#include "can_frame.h"

#define ISOTP_REPLY_OFFSET 8          // a module at request id X answers on X + 8
#define TESTER_REPLY_WINDOW_MS 1500   // wait this long for the reply to start
#define TESTER_PENDING_WINDOW_MS 5500 // extended by each "please wait" (7F xx 78)

#define OBD_FUNCTIONAL_ID 0x7DF // a request every OBD module may answer
#define OBD_REPLY_FIRST 0x7E8   // ... on one of these eight reply ids
#define OBD_REPLY_LAST 0x7EF

// A physical request id: 0x700-0x7F7, not the functional 0x7DF.
static inline bool is_physical_request_id(uint32_t can_id) {
    return can_id >= 0x700 && can_id <= 0x7F7 && can_id != OBD_FUNCTIONAL_ID;
}

// An ISO-TP single frame (length 1-7) as the first data byte says. Not a flow
// control or consecutive frame. Does not look at dlc: the guard already
// refuses a frame whose length does not fit its dlc.
static inline bool is_single_frame_pci(uint8_t pci) {
    return (pci & 0xF0) == 0x00 && (pci & 0x0F) != 0;
}

// One of our own single-frame requests to a physical id: the only frame that
// is answered, and so the only one that makes a reply id pending.
static inline bool is_physical_single_frame_request(const can_frame_t *f) {
    return !f->extended && !f->remote && is_physical_request_id(f->id) && is_single_frame_pci(f->data[0]);
}

// One of our own single-frame requests to 7DF: any of 7E8-7EF may answer it.
static inline bool is_functional_single_frame_request(const can_frame_t *f) {
    return !f->extended && !f->remote && f->id == OBD_FUNCTIONAL_ID && is_single_frame_pci(f->data[0]);
}

#endif
