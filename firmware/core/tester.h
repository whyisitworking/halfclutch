// Decides when the adapter must send an ISO-TP flow-control frame.
// After one of our single-frame requests has gone out to a physical request id (0x700-0x7F7, not the functional 7DF),
// the first "first frame" from that ECU (request id + 8) is answered with
// "continue to send". Nothing else is ever answered. Pure C, host-tested.
#ifndef CARDIAG_TESTER_H
#define CARDIAG_TESTER_H

#include <stdbool.h>
#include <stdint.h>
#include "can_frame.h"
#include "heard.h"

#define TESTER_REPLY_WINDOW_MS 1500   // wait this long for the reply to start
#define TESTER_PENDING_WINDOW_MS 5500 // extended by each "please wait" (7F xx 78)

typedef struct {
    bool armed;
    uint32_t request_id;
    uint32_t deadline_ms;
} tester_t;

void tester_init(tester_t *t);

// Call when one of our own frames has been sent on the bus.
void tester_on_sent(tester_t *t, const can_frame_t *frame, uint32_t now_ms);

// Call for every received frame. Returns true when *fc must be transmitted.
bool tester_on_received(tester_t *t, const can_frame_t *frame, uint32_t now_ms, can_frame_t *fc);

// Call after tester_on_received, with was_armed = t->armed from before it.
// Lets the pending reply id go once the tester disarms (reply started, or its
// window is over), and holds it while "please wait" extends the window.
void heard_follow_tester(heard_t *h, const tester_t *t, bool was_armed);

#endif
