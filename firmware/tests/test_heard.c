#include "test.h"
#include "../core/heard.h"
#include "../core/guard.h"
#include "../core/can_frame.h"
#include "../core/tester.h"

static void a_fresh_set_has_nothing(void) {
    heard_t h;
    heard_init(&h);
    for (uint32_t id = 0; id < 0x800; id++) CHECK(!heard_has(&h, id));
    CHECK(!heard_has(&h, 0x800));
}

static void marked_ids_are_remembered(void) {
    heard_t h;
    heard_init(&h);
    heard_mark(&h, 0x7E8);
    CHECK(heard_has(&h, 0x7E8));
    CHECK(!heard_has(&h, 0x7E0));
    CHECK(!heard_has(&h, 0x7E9));
}

static void ids_of_eleven_bits_or_more_are_ignored(void) {
    heard_t h;
    heard_init(&h);
    heard_mark(&h, 0x800);
    heard_mark(&h, 0x18DB33F1);
    CHECK(!heard_has(&h, 0x800));
    CHECK(!heard_has(&h, 0x18DB33F1));
    for (uint32_t id = 0; id < 0x800; id++) CHECK(!heard_has(&h, id));
}

static void word_boundaries_set_only_their_own_id(void) {
    static const uint32_t edges[] = {0x000, 0x001, 0x01F, 0x020, 0x021, 0x7DF, 0x7E0, 0x7FE, 0x7FF};
    for (size_t i = 0; i < sizeof edges / sizeof edges[0]; i++) {
        heard_t h;
        heard_init(&h);
        heard_mark(&h, edges[i]);
        for (uint32_t id = 0; id < 0x800; id++)
            CHECK(heard_has(&h, id) == (id == edges[i]));
    }
}

static void a_request_makes_its_reply_id_pending_not_heard(void) {
    heard_t h;
    heard_init(&h);
    can_frame_t f = {.id = 0x7E0, .dlc = 8, .data = {0x02, 0x21, 0x01}};
    heard_on_sent(&h, &f, 1000);
    CHECK(!heard_has(&h, 0x7E8)); // pending, not heard (Ruling Y)
    CHECK(!heard_has(&h, 0x7E0)); // our own request id is not "heard"
    CHECK(heard_refuses(&h, 0x7E8));
    CHECK(!guard_request_id_allowed(&h, 0x7E8));
    CHECK(guard_request_id_allowed(&h, 0x7E1));
    CHECK(guard_request_id_allowed(&h, 0x7E0));
}

static void a_queued_request_refuses_its_reply_id_at_once(void) {
    heard_t h;
    heard_init(&h);
    uint8_t d[8] = {0x02, 0x21, 0x01};
    CHECK(guard_tx_frame_allowed(&h, 0x7D1, d, 8));
    CHECK(guard_tx_frame_allowed(&h, 0x7D9, d, 8)); // pipelined second request, not yet queued
    can_frame_t f = {.id = 0x7D1, .dlc = 8, .data = {0x02, 0x21, 0x01}};
    heard_on_sent(&h, &f, 0); // queue time; no transmit-complete event simulated
    CHECK(!guard_tx_frame_allowed(&h, 0x7D9, d, 8));
    CHECK(guard_tx_frame_allowed(&h, 0x7D1, d, 8)); // asking the same module again is fine
}

static void the_reply_id_is_free_again_when_the_reply_is_over(void) {
    heard_t h;
    heard_init(&h);
    can_frame_t f = {.id = 0x7E0, .dlc = 8, .data = {0x02, 0x21, 0x01}};
    heard_on_sent(&h, &f, 1000);
    heard_reply_over(&h, 0x7E9); // another id's reply: no effect
    CHECK(heard_refuses(&h, 0x7E8));
    heard_reply_over(&h, 0x7E8); // the tester disarmed: reply complete or its window over
    CHECK(!heard_refuses(&h, 0x7E8));
    CHECK(guard_request_id_allowed(&h, 0x7E8));
}

static void the_reply_id_is_free_again_at_the_deadline(void) {
    heard_t h;
    heard_init(&h);
    can_frame_t f = {.id = 0x7E0, .dlc = 8, .data = {0x02, 0x21, 0x01}};
    heard_on_sent(&h, &f, 1000);
    heard_expire(&h, 1000 + TESTER_PENDING_WINDOW_MS);
    CHECK(heard_refuses(&h, 0x7E8)); // still inside the window
    heard_expire(&h, 1000 + TESTER_PENDING_WINDOW_MS + 1);
    CHECK(!heard_refuses(&h, 0x7E8));
    // Across the clock wrap too.
    heard_on_sent(&h, &f, 0xFFFFFF00u);
    heard_expire(&h, 0x00000010u);
    CHECK(heard_refuses(&h, 0x7E8));
    heard_expire(&h, 0xFFFFFF00u + TESTER_PENDING_WINDOW_MS + 1);
    CHECK(!heard_refuses(&h, 0x7E8));
}

static void please_wait_holds_the_reply_id_longer(void) {
    heard_t h;
    heard_init(&h);
    can_frame_t f = {.id = 0x7E0, .dlc = 8, .data = {0x02, 0x21, 0x01}};
    heard_on_sent(&h, &f, 0);
    heard_hold(&h, 0x7E8, 9000); // the tester's window was extended
    heard_expire(&h, TESTER_PENDING_WINDOW_MS + 1);
    CHECK(heard_refuses(&h, 0x7E8));
    heard_hold(&h, 0x7E9, 20000); // another id: no effect
    heard_expire(&h, 9001);
    CHECK(!heard_refuses(&h, 0x7E8));
}

static void a_reply_id_the_car_used_stays_refused(void) {
    heard_t h;
    heard_init(&h);
    can_frame_t f = {.id = 0x7E0, .dlc = 8, .data = {0x02, 0x21, 0x01}};
    heard_on_sent(&h, &f, 0);
    heard_mark(&h, 0x7E8); // the ECU replied
    heard_reply_over(&h, 0x7E8);
    heard_expire(&h, 60000);
    CHECK(heard_refuses(&h, 0x7E8));
    CHECK(!guard_request_id_allowed(&h, 0x7E8));
}

static void a_later_request_does_not_release_an_earlier_reply_id(void) {
    heard_t h;
    heard_init(&h);
    uint8_t d[8] = {0x02, 0x21, 0x01};
    can_frame_t f = {.id = 0x7D1, .dlc = 8, .data = {0x02, 0x21, 0x01}};
    heard_on_sent(&h, &f, 0); // X
    CHECK(guard_tx_frame_allowed(&h, 0x7A0, d, 8)); // Y is allowed while X is pending
    f.id = 0x7A0;
    heard_on_sent(&h, &f, 100); // Y
    CHECK(heard_refuses(&h, 0x7D9)); // X+8 still refused
    CHECK(heard_refuses(&h, 0x7A8));
    CHECK(!guard_tx_frame_allowed(&h, 0x7D9, d, 8));
    CHECK(!guard_tx_frame_allowed(&h, 0x7A8, d, 8));
    heard_reply_over(&h, 0x7A8); // Y's reply is over: only Y+8 is free
    CHECK(!heard_refuses(&h, 0x7A8));
    CHECK(heard_refuses(&h, 0x7D9));
    heard_reply_over(&h, 0x7D9);
    CHECK(guard_tx_frame_allowed(&h, 0x7D9, d, 8));
}

static void each_reply_id_expires_at_its_own_deadline(void) {
    heard_t h;
    heard_init(&h);
    can_frame_t f = {.id = 0x7D1, .dlc = 8, .data = {0x02, 0x21, 0x01}};
    heard_on_sent(&h, &f, 0);
    f.id = 0x7A0;
    heard_on_sent(&h, &f, 3000);
    heard_expire(&h, TESTER_PENDING_WINDOW_MS + 1); // X's deadline passed, Y's not
    CHECK(!heard_refuses(&h, 0x7D9));
    CHECK(heard_refuses(&h, 0x7A8));
    heard_hold(&h, 0x7A8, 20000); // "please wait" for Y only
    f.id = 0x7D1;
    heard_on_sent(&h, &f, 6000);
    heard_hold(&h, 0x7A8, 30000);
    heard_expire(&h, 6000 + TESTER_PENDING_WINDOW_MS + 1);
    CHECK(!heard_refuses(&h, 0x7D9)); // not extended by Y's hold
    CHECK(heard_refuses(&h, 0x7A8));
}

static void a_short_request_frame_still_makes_its_reply_id_pending(void) {
    heard_t h;
    heard_init(&h);
    can_frame_t f = {.id = 0x7E0, .dlc = 1, .data = {0x02}};
    heard_on_sent(&h, &f, 0); // the guard never lets dlc 1 through; if it did, fail closed
    CHECK(heard_refuses(&h, 0x7E8));
}

static void flow_control_does_not_make_an_id_pending(void) {
    heard_t h;
    heard_init(&h);
    can_frame_t f = {.id = 0x7E0, .dlc = 8, .data = {0x30, 0x00, 0x00}};
    heard_on_sent(&h, &f, 0);
    CHECK(!heard_refuses(&h, 0x7E8));
}

static void only_physical_requests_mark_a_reply_id(void) {
    heard_t h;
    heard_init(&h);
    can_frame_t f = {.id = 0x7DF, .dlc = 8, .data = {0x02, 0x01, 0x00}};
    heard_on_sent(&h, &f, 0); // functional: its +8 (7E7) is a request id, must stay free
    CHECK(!heard_refuses(&h, 0x7E7));
    f.id = 0x6FF;
    heard_on_sent(&h, &f, 0);
    CHECK(!heard_refuses(&h, 0x707));
    f.id = 0x7F8;
    heard_on_sent(&h, &f, 0);
    CHECK(!heard_refuses(&h, 0x800));
    f.id = 0x7E0;
    f.extended = true;
    heard_on_sent(&h, &f, 0);
    f.extended = false;
    f.remote = true;
    heard_on_sent(&h, &f, 0);
    for (uint32_t id = 0; id < 0x800; id++) CHECK(!heard_refuses(&h, id));
}

static void an_expired_reply_id_stays_free_however_long_after(void) {
    heard_t h;
    heard_init(&h);
    can_frame_t f = {.id = 0x7E0, .dlc = 8, .data = {0x02, 0x21, 0x01}};
    heard_on_sent(&h, &f, 1000);
    heard_expire(&h, 1000 + TESTER_PENDING_WINDOW_MS + 1);
    CHECK(!heard_refuses(&h, 0x7E8));
    // more than 2^31 ms later the signed difference turns over; the entry must already be gone
    heard_expire(&h, 1000 + 0x80000000u + 100);
    CHECK(!heard_refuses(&h, 0x7E8));
}

int main(void) {
    RUN(word_boundaries_set_only_their_own_id);
    RUN(a_request_makes_its_reply_id_pending_not_heard);
    RUN(a_queued_request_refuses_its_reply_id_at_once);
    RUN(the_reply_id_is_free_again_when_the_reply_is_over);
    RUN(the_reply_id_is_free_again_at_the_deadline);
    RUN(please_wait_holds_the_reply_id_longer);
    RUN(a_reply_id_the_car_used_stays_refused);
    RUN(a_later_request_does_not_release_an_earlier_reply_id);
    RUN(each_reply_id_expires_at_its_own_deadline);
    RUN(an_expired_reply_id_stays_free_however_long_after);
    RUN(a_short_request_frame_still_makes_its_reply_id_pending);
    RUN(flow_control_does_not_make_an_id_pending);
    RUN(only_physical_requests_mark_a_reply_id);
    RUN(a_fresh_set_has_nothing);
    RUN(marked_ids_are_remembered);
    RUN(ids_of_eleven_bits_or_more_are_ignored);
    return TEST_SUMMARY();
}
