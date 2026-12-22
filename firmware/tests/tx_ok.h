// Asks the guard about a standard (11-bit, data) frame given as id and bytes.
#ifndef CARDIAG_TEST_TX_OK_H
#define CARDIAG_TEST_TX_OK_H
#include <string.h>
#include "../core/guard.h"

static inline bool tx_ok(const heard_t *heard, uint32_t id, const uint8_t *data, uint8_t dlc) {
    can_frame_t f = {.id = id, .dlc = dlc};
    if (data != NULL)
        memcpy(f.data, data, dlc > 8 ? 8 : dlc);
    return guard_tx_frame_allowed(heard, data == NULL ? NULL : &f);
}
#endif
