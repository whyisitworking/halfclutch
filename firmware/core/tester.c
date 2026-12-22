#include "tester.h"

#include <string.h>

#include "isotp.h"

#define BIT(i) ((uint32_t)1 << ((i) & 31))

void tester_init(tester_t *t) {
    memset(t, 0, sizeof *t);
}

static bool reply_id_in_range(uint32_t id) {
    return id >= 0x700 && id < 0x700 + TESTER_REPLY_IDS;
}

static void wait_on(tester_t *t, uint32_t reply_id, bool answerable, uint32_t now_ms) {
    uint32_t i = reply_id - 0x700;
    uint32_t deadline = now_ms + TESTER_REPLY_WINDOW_MS;
    if (t->waits[i] > 0 && (int32_t)(now_ms - t->deadline_ms[i]) > 0)
        t->waits[i] = t->answers[i] = 0; // older waits whose window is over, not yet swept
    if (t->waits[i] == 0 || (int32_t)(deadline - t->deadline_ms[i]) > 0)
        t->deadline_ms[i] = deadline; // never shortens a "please wait"
    if (t->waits[i] < UINT8_MAX) {
        t->waits[i]++;
        if (answerable)
            t->answers[i]++;
    }
    t->waiting[i >> 5] |= BIT(i);
}

static void end_all(tester_t *t, uint32_t i) {
    t->waits[i] = 0;
    t->answers[i] = 0;
    t->waiting[i >> 5] &= ~BIT(i);
    t->ended[i >> 5] |= BIT(i);
}

// One reply arrived on index i: ends one wait, an answerable one if asked to.
static void end_one(tester_t *t, uint32_t i, bool answerable) {
    if (t->waits[i] <= 1) {
        end_all(t, i);
        return;
    }
    t->waits[i]--;
    if (answerable || t->answers[i] > t->waits[i])
        t->answers[i]--;
}

void tester_on_sent(tester_t *t, const can_frame_t *f, uint32_t now_ms) {
    // a frame too short for its length never gets here: the guard refused it first
    if (is_physical_single_frame_request(f)) {
        wait_on(t, f->id + ISOTP_REPLY_OFFSET, true, now_ms);
    } else if (is_functional_single_frame_request(f)) {
        for (uint32_t id = OBD_REPLY_FIRST; id <= OBD_REPLY_LAST; id++)
            wait_on(t, id, false, now_ms);
    }
    // our own flow control waits for nothing
}

void tester_on_queued(tester_t *t, heard_t *h, const can_frame_t *f, uint32_t now_ms) {
    heard_on_sent(h, f, now_ms);
    tester_on_sent(t, f, now_ms);
}

static void end_waits_past_their_window(tester_t *t, uint32_t now_ms) {
    for (uint32_t w = 0; w < TESTER_REPLY_IDS / 32; w++) {
        uint32_t bits = t->waiting[w];
        while (bits) {
            uint32_t i = w * 32 + (uint32_t)__builtin_ctz(bits);
            bits &= bits - 1;
            if ((int32_t)(now_ms - t->deadline_ms[i]) > 0)
                end_all(t, i);
        }
    }
}

bool tester_on_received(tester_t *t, const can_frame_t *f, uint32_t now_ms, can_frame_t *fc) {
    end_waits_past_their_window(t, now_ms);
    if (f->extended || f->remote || f->dlc == 0 || !tester_waiting(t, f->id))
        return false;
    uint32_t i = f->id - 0x700;

    switch (f->data[0] & 0xF0) {
    case 0x00: // single frame: either "please wait" or a whole reply
        if (f->dlc >= 4 && f->data[1] == 0x7F && f->data[3] == 0x78)
            t->deadline_ms[i] = now_ms + TESTER_PENDING_WINDOW_MS;
        else
            end_one(t, i, false); // a broadcast's wait first: keeps flow control for a named one
        return false;
    case 0x10: { // first frame: answer it once, if a wait here asked this module by name
        if (f->dlc < 8)
            return false;
        bool answer = t->answers[i] > 0;
        end_one(t, i, answer);
        if (!answer)
            return false;
        fc->id = f->id - ISOTP_REPLY_OFFSET;
        fc->extended = false;
        fc->remote = false;
        fc->dlc = 8;
        isotp_build_flow_control(fc->data);
        return true;
    }
    default:
        return false;
    }
}

bool tester_waiting(const tester_t *t, uint32_t reply_id) {
    return reply_id_in_range(reply_id) && t->waits[reply_id - 0x700] > 0;
}

void heard_follow_tester(heard_t *h, tester_t *t) {
    for (uint32_t w = 0; w < TESTER_REPLY_IDS / 32; w++) {
        uint32_t ended = t->ended[w] & ~t->waiting[w]; // a re-armed id is not over
        t->ended[w] = 0;
        while (ended) {
            uint32_t i = w * 32 + (uint32_t)__builtin_ctz(ended);
            ended &= ended - 1;
            heard_reply_over(h, 0x700 + i);
        }
        uint32_t waiting = t->waiting[w];
        while (waiting) {
            uint32_t i = w * 32 + (uint32_t)__builtin_ctz(waiting);
            waiting &= waiting - 1;
            heard_hold(h, 0x700 + i, t->deadline_ms[i]);
        }
    }
}
