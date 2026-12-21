// Ids the adapter must not transmit on (D46).
// Heard: 11-bit CAN ids the car has been heard sending, kept until power-off.
// Pending: the reply id (X + 8) of our latest request to a physical id X,
// refused from the moment the request is queued until its reply is over or
// its deadline passes (Ruling Y). The guard refuses a request to either, so
// the adapter never speaks on an id a module of the car uses or is about to use.
#ifndef CARDIAG_HEARD_H
#define CARDIAG_HEARD_H

#include <stdbool.h>
#include <stdint.h>

#include "can_frame.h"

typedef struct {
    uint32_t bits[64]; // 2048 ids
    bool pending;
    uint32_t pending_id;
    uint32_t pending_until_ms;
} heard_t;

void heard_init(heard_t *h);
// 11-bit ids only; ids of 0x800 and above are ignored.
void heard_mark(heard_t *h, uint32_t can_id);
bool heard_has(const heard_t *h, uint32_t can_id);

// True if the id was heard from the car or is the pending reply id.
bool heard_refuses(const heard_t *h, uint32_t can_id);

// Call when one of our own frames is queued for transmit (not after it is
// sent: the id must be refused from the moment the request is accepted).
// A single-frame request to a physical id X (0x700-0x7F7, not 0x7DF) makes
// X + 8 the pending reply id until now_ms + TESTER_PENDING_WINDOW_MS,
// replacing any earlier one. Flow control and other frames do nothing.
// X itself is never marked (only received frames do that).
void heard_on_sent(heard_t *h, const can_frame_t *frame, uint32_t now_ms);

// The reply on reply_id is over (the tester disarmed: reply started or its
// window is over). Clears the pending id if it is reply_id.
void heard_reply_over(heard_t *h, uint32_t reply_id);

// The tester waits for reply_id until until_ms ("please wait"): keep the
// pending id at least that long.
void heard_hold(heard_t *h, uint32_t reply_id, uint32_t until_ms);

// Clears the pending id once its deadline has passed.
void heard_expire(heard_t *h, uint32_t now_ms);

#endif
