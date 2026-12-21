#include "tester.h"

#include "isotp.h"

void tester_init(tester_t *t) {
    t->armed = false;
    t->request_id = 0;
    t->deadline_ms = 0;
}

void tester_on_sent(tester_t *t, const can_frame_t *f, uint32_t now_ms) {
    if (f->extended || f->remote || f->id < 0x700 || f->id > 0x7F7 || f->id == 0x7DF || f->dlc < 2)
        return;
    if ((f->data[0] & 0xF0) != 0x00 || (f->data[0] & 0x0F) == 0)
        return; // only a single-frame request arms us; our own flow control does not
    t->armed = true;
    t->request_id = f->id;
    t->deadline_ms = now_ms + TESTER_REPLY_WINDOW_MS;
}

bool tester_on_received(tester_t *t, const can_frame_t *f, uint32_t now_ms, can_frame_t *fc) {
    if (!t->armed)
        return false;
    if ((int32_t)(now_ms - t->deadline_ms) > 0) {
        t->armed = false;
        return false;
    }
    if (f->extended || f->remote || f->id != t->request_id + 8 || f->dlc == 0)
        return false;

    switch (f->data[0] & 0xF0) {
    case 0x00: // single frame: either "please wait" or the whole reply
        if (f->dlc >= 4 && f->data[1] == 0x7F && f->data[3] == 0x78)
            t->deadline_ms = now_ms + TESTER_PENDING_WINDOW_MS;
        else
            t->armed = false;
        return false;
    case 0x10: // first frame: answer it once
        if (f->dlc < 8)
            return false;
        t->armed = false;
        fc->id = t->request_id;
        fc->extended = false;
        fc->remote = false;
        fc->dlc = 8;
        isotp_build_flow_control(fc->data);
        return true;
    default:
        return false;
    }
}

void heard_follow_tester(heard_t *h, const tester_t *t, bool was_armed) {
    if (!was_armed)
        return;
    if (t->armed)
        heard_hold(h, t->request_id + 8, t->deadline_ms);
    else
        heard_reply_over(h, t->request_id + 8);
}
