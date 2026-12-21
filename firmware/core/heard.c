#include "heard.h"

#include <string.h>

void heard_init(heard_t *h) {
    memset(h->bits, 0, sizeof h->bits);
}

void heard_mark(heard_t *h, uint32_t can_id) {
    if (can_id >= 0x800)
        return;
    h->bits[can_id >> 5] |= (uint32_t)1 << (can_id & 31);
}

bool heard_has(const heard_t *h, uint32_t can_id) {
    if (can_id >= 0x800)
        return false;
    return (h->bits[can_id >> 5] >> (can_id & 31) & 1u) != 0;
}

void heard_on_sent(heard_t *h, const can_frame_t *frame) {
    if (frame->extended || frame->remote || frame->id < 0x700 || frame->id > 0x7F7 || frame->id == 0x7DF)
        return;
    heard_mark(h, frame->id + 8);
}
