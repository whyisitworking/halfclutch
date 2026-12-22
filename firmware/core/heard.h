// Ids the adapter must not transmit on (D46).
// Heard: 11-bit CAN ids the car has been heard sending, kept until power-off.
// Pending: the reply id (X + 8) of each request of ours to a physical id X,
// and 7E8-7EF after each request of ours to 7DF,
// refused from the moment the request is queued until its reply is over or its
// own deadline passes (Ruling Y). Every reply id has its own entry, so a later
// request to another id never releases an earlier one. The guard refuses a
// request to a heard or pending id, so the adapter never speaks on an id a
// module of the car uses or is about to use.
#ifndef CARDIAG_HEARD_H
#define CARDIAG_HEARD_H

#include <stdbool.h>
#include <stdint.h>

#include "can_frame.h"

#define HEARD_PENDING_IDS 256 // reply ids 0x700-0x7FF, indexed by id - 0x700

typedef struct {
    uint32_t bits[64]; // 2048 ids
    uint32_t pending_bits[HEARD_PENDING_IDS / 32]; // reply ids 0x700..0x7FF
    uint32_t pending_until_ms[HEARD_PENDING_IDS];
    uint32_t now_ms; // the latest time given to heard_on_sent / heard_expire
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
// X + 8 pending until now_ms + TESTER_PENDING_WINDOW_MS; one to 7DF makes each
// of 7E8-7EF pending the same way, each with its own entry. Other pending ids
// are left as they are. Flow control and other frames do nothing.
// X itself is never marked (only received frames do that).
void heard_on_sent(heard_t *h, const can_frame_t *frame, uint32_t now_ms);

// The reply on reply_id is over (the tester's wait ended: reply started or its
// window is over). Clears the pending entry of reply_id.
void heard_reply_over(heard_t *h, uint32_t reply_id);

// The tester waits for reply_id until until_ms: keep that id pending at least
// that long, marking it again if its entry had gone. Other entries are not
// touched.
void heard_hold(heard_t *h, uint32_t reply_id, uint32_t until_ms);

// Gives the clock: a pending entry is refused until its deadline is before now_ms,
// and is dropped here once it is.
// O(1); entries are checked when asked about.
void heard_expire(heard_t *h, uint32_t now_ms);

#endif
