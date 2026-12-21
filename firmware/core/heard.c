#include "heard.h"

#include <string.h>

#include "tester.h"

void heard_init(heard_t *h) {
    memset(h->bits, 0, sizeof h->bits);
    h->pending = false;
    h->pending_id = 0;
    h->pending_until_ms = 0;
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

bool heard_refuses(const heard_t *h, uint32_t can_id) {
    return heard_has(h, can_id) || (h->pending && h->pending_id == can_id);
}

void heard_on_sent(heard_t *h, const can_frame_t *frame, uint32_t now_ms) {
    if (frame->extended || frame->remote || frame->id < 0x700 || frame->id > 0x7F7 || frame->id == 0x7DF)
        return;
    if ((frame->data[0] & 0xF0) != 0x00 || (frame->data[0] & 0x0F) == 0)
        return; // only a single-frame request is answered; our flow control is not
    h->pending = true;
    h->pending_id = frame->id + 8;
    h->pending_until_ms = now_ms + TESTER_PENDING_WINDOW_MS;
}

void heard_reply_over(heard_t *h, uint32_t reply_id) {
    if (h->pending && h->pending_id == reply_id)
        h->pending = false;
}

void heard_hold(heard_t *h, uint32_t reply_id, uint32_t until_ms) {
    if (h->pending && h->pending_id == reply_id && (int32_t)(until_ms - h->pending_until_ms) > 0)
        h->pending_until_ms = until_ms;
}

void heard_expire(heard_t *h, uint32_t now_ms) {
    if (h->pending && (int32_t)(now_ms - h->pending_until_ms) > 0)
        h->pending = false;
}
