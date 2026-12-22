// Decides when the adapter must send an ISO-TP flow-control frame, and
// follows every request of ours until its reply is over (D22, D46, D51).
// Requests are followed per reply id, counted, so several may wait on one id:
//  - a single-frame request to a physical id X (0x700-0x7F7, not 7DF) waits
//    on X + 8 and may be answered: a "first frame" from X + 8 gets one
//    "continue to send" to X;
//  - a single-frame request to 7DF waits on each of 7E8-7EF but may not be
//    answered (flow control goes only to a module we asked by name).
// Each reply (a first frame, or a single frame that is not "please wait") ends
// one wait on its id. Replies on one id cannot be told apart, so a first frame
// gets flow control while any answerable wait remains there, and a single
// frame ends a broadcast's wait before an answerable one. All waits on an id
// end when its window is over (1.5 s after the latest request, or 5.5 s after
// the latest "please wait"). Nothing else is ever answered. Pure C, host-tested.
#ifndef CARDIAG_TESTER_H
#define CARDIAG_TESTER_H

#include <stdbool.h>
#include <stdint.h>
#include "can_frame.h"
#include "can_ids.h"
#include "heard.h"

#define TESTER_REPLY_IDS 256 // reply ids 0x700-0x7FF, indexed by id - 0x700

typedef struct {
    uint32_t waiting[TESTER_REPLY_IDS / 32]; // waits[i] > 0, for a quick sweep
    uint32_t ended[TESTER_REPLY_IDS / 32];   // ids whose last wait ended since heard_follow_tester ran
    uint8_t waits[TESTER_REPLY_IDS];         // requests of ours waiting on this reply id
    uint8_t answers[TESTER_REPLY_IDS];       // ... of which asked this module by name (<= waits)
    uint32_t deadline_ms[TESTER_REPLY_IDS];
} tester_t;

void tester_init(tester_t *t);

// Call when one of our own frames is queued for transmit (not when it is
// sent, so the tester and the heard table start following it together).
void tester_on_sent(tester_t *t, const can_frame_t *frame, uint32_t now_ms);

// The board's one call when it queues a frame: heard_on_sent, then
// tester_on_sent, as one step. The heard table then always covers what the
// tester waits for.
void tester_on_queued(tester_t *t, heard_t *h, const can_frame_t *frame, uint32_t now_ms);

// Call for every received frame. Ends every wait whose window is over, then
// looks at the frame. Returns true when *fc must be transmitted.
bool tester_on_received(tester_t *t, const can_frame_t *frame, uint32_t now_ms, can_frame_t *fc);

// True while a request of ours waits for a reply on reply_id.
bool tester_waiting(const tester_t *t, uint32_t reply_id);

// Call after tester_on_received. Lets each pending reply id go once its last
// wait has ended (replies started, or its window is over), and keeps each id
// still waited on pending at least until its deadline (marking it again if
// its entry had gone).
void heard_follow_tester(heard_t *h, tester_t *t);

#endif
