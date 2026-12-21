// Set of 11-bit CAN ids the car has been heard sending (D46).
// The guard refuses to transmit a request to any id in it, so the adapter
// never speaks on an id a module of the car already uses.
#ifndef CARDIAG_HEARD_H
#define CARDIAG_HEARD_H

#include <stdbool.h>
#include <stdint.h>

typedef struct {
    uint32_t bits[64]; // 2048 ids
} heard_t;

void heard_init(heard_t *h);
// 11-bit ids only; ids of 0x800 and above are ignored.
void heard_mark(heard_t *h, uint32_t can_id);
bool heard_has(const heard_t *h, uint32_t can_id);

#endif
