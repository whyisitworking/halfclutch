// Set of 11-bit CAN ids the car has been heard sending (D46).
// The guard refuses to transmit a request to any id in it, so the adapter
// never speaks on an id a module of the car already uses.
#ifndef CARDIAG_HEARD_H
#define CARDIAG_HEARD_H

#include <stdbool.h>
#include <stdint.h>

#include "can_frame.h"

typedef struct {
    uint32_t bits[64]; // 2048 ids
} heard_t;

void heard_init(heard_t *h);
// 11-bit ids only; ids of 0x800 and above are ignored.
void heard_mark(heard_t *h, uint32_t can_id);
bool heard_has(const heard_t *h, uint32_t can_id);

// Call when one of our own frames is queued for transmit (not after it is
// sent: the id must be refused from the moment the request is accepted).
// A frame to a physical id X (0x700-0x7F7, not 0x7DF) makes the module answer
// on X + 8, so it marks X + 8 only: we must never transmit on an id a module
// is about to use. X itself is not marked (only received frames do that).
void heard_on_sent(heard_t *h, const can_frame_t *frame);

#endif
