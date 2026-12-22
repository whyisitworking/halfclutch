#include "heard.h"

#include <string.h>

#include "can_ids.h"

void heard_init(heard_t *h) {
    memset(h->bits, 0, sizeof h->bits);
    memset(h->pending_bits, 0, sizeof h->pending_bits);
    memset(h->pending_until_ms, 0, sizeof h->pending_until_ms);
    h->now_ms = 0;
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

static bool pending_has(const heard_t *h, uint32_t can_id) {
    if (can_id < 0x700 || can_id >= 0x700 + HEARD_PENDING_IDS)
        return false;
    uint32_t i = can_id - 0x700;
    return (h->pending_bits[i >> 5] >> (i & 31) & 1u) != 0 && (int32_t)(h->now_ms - h->pending_until_ms[i]) <= 0;
}

bool heard_refuses(const heard_t *h, uint32_t can_id) {
    return heard_has(h, can_id) || pending_has(h, can_id);
}

static void set_pending(heard_t *h, uint32_t reply_id, uint32_t now_ms) {
    uint32_t i = reply_id - 0x700;
    h->pending_bits[i >> 5] |= (uint32_t)1 << (i & 31);
    h->pending_until_ms[i] = now_ms + TESTER_PENDING_WINDOW_MS;
}

void heard_on_sent(heard_t *h, const can_frame_t *frame, uint32_t now_ms) {
    if (is_physical_single_frame_request(frame)) {
        h->now_ms = now_ms;
        set_pending(h, frame->id + ISOTP_REPLY_OFFSET, now_ms);
    } else if (is_functional_single_frame_request(frame)) {
        h->now_ms = now_ms;
        for (uint32_t id = OBD_REPLY_FIRST; id <= OBD_REPLY_LAST; id++)
            set_pending(h, id, now_ms);
    }
    // anything else (our flow control) is not answered, so marks nothing
}

void heard_reply_over(heard_t *h, uint32_t reply_id) {
    if (reply_id < 0x700 || reply_id >= 0x700 + HEARD_PENDING_IDS)
        return;
    uint32_t i = reply_id - 0x700;
    h->pending_bits[i >> 5] &= ~((uint32_t)1 << (i & 31));
}

void heard_hold(heard_t *h, uint32_t reply_id, uint32_t until_ms) {
    if (reply_id < 0x700 || reply_id >= 0x700 + HEARD_PENDING_IDS)
        return;
    uint32_t i = reply_id - 0x700;
    if (!pending_has(h, reply_id)) { // gone (or never set): the tester still waits, so mark it again
        h->pending_bits[i >> 5] |= (uint32_t)1 << (i & 31);
        h->pending_until_ms[i] = until_ms;
    } else if ((int32_t)(until_ms - h->pending_until_ms[i]) > 0) {
        h->pending_until_ms[i] = until_ms;
    }
}

void heard_expire(heard_t *h, uint32_t now_ms) {
    h->now_ms = now_ms;
    // drops the entries whose deadline has passed, so a stale one can never count as live once the clock wraps
    for (uint32_t w = 0; w < HEARD_PENDING_IDS / 32; w++) {
        uint32_t bits = h->pending_bits[w];
        while (bits) {
            uint32_t b = (uint32_t)__builtin_ctz(bits);
            bits &= bits - 1;
            uint32_t i = w * 32 + b;
            if ((int32_t)(now_ms - h->pending_until_ms[i]) > 0)
                h->pending_bits[w] &= ~((uint32_t)1 << b);
        }
    }
}
