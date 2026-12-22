#include "test.h"
#include "../core/tester.h"
#include "../core/guard.h"
#include "../core/heard.h"

static tester_t t;
static can_frame_t fc;

static can_frame_t frame(uint32_t id, uint8_t b0, uint8_t b1, uint8_t b2, uint8_t b3) {
    can_frame_t f = {.id = id, .dlc = 8, .data = {b0, b1, b2, b3}};
    return f;
}

static bool rx(uint32_t id, uint8_t b0, uint8_t b1, uint8_t b2, uint8_t b3, uint32_t now) {
    can_frame_t f = frame(id, b0, b1, b2, b3);
    return tester_on_received(&t, &f, now, &fc);
}

static void sent(uint32_t id, uint8_t b0, uint8_t b1, uint8_t b2, uint32_t now) {
    can_frame_t f = frame(id, b0, b1, b2, 0);
    tester_on_sent(&t, &f, now);
}

static void silent_until_a_request_was_sent(void) {
    tester_init(&t);
    CHECK(!rx(0x7E8, 0x10, 0x28, 0x61, 0x01, 100)); // e.g. the clone's conversation
}

static void answers_the_first_frame_once(void) {
    tester_init(&t);
    sent(0x7E0, 0x02, 0x21, 0x01, 1000);
    CHECK(!rx(0x316, 0x10, 0x28, 0x61, 0x01, 1001)); // broadcast traffic
    CHECK(rx(0x7E8, 0x10, 0x28, 0x61, 0x01, 1002));
    CHECK(fc.id == 0x7E0 && fc.dlc == 8 && !fc.extended && !fc.remote);
    CHECK(fc.data[0] == 0x30 && fc.data[1] == 0x00 && fc.data[2] == 0x00);
    heard_t h;
    heard_init(&h);
    CHECK(guard_tx_frame_allowed(&h, &fc));
    CHECK(!rx(0x7E8, 0x21, 0x0E, 0x28, 0x00, 1003)); // consecutive frames
    CHECK(!rx(0x7E8, 0x10, 0x28, 0x61, 0x01, 1004)); // a second first frame
}

static void follows_the_ecu_that_was_asked(void) {
    tester_init(&t);
    sent(0x7E1, 0x02, 0x21, 0x01, 0);
    CHECK(!rx(0x7E8, 0x10, 0x28, 0x61, 0x01, 1));
    CHECK(rx(0x7E9, 0x10, 0x28, 0x61, 0x01, 2));
    CHECK(fc.id == 0x7E1);
}

static void a_single_frame_reply_ends_it(void) {
    tester_init(&t);
    sent(0x7E0, 0x02, 0x01, 0x0C, 0);
    CHECK(!rx(0x7E8, 0x04, 0x41, 0x0C, 0x0A, 5));
    CHECK(!rx(0x7E8, 0x10, 0x28, 0x61, 0x01, 6));
    sent(0x7E0, 0x02, 0x21, 0x99, 10);
    CHECK(!rx(0x7E8, 0x03, 0x7F, 0x21, 0x12, 12)); // refused
    CHECK(!rx(0x7E8, 0x10, 0x28, 0x61, 0x01, 13));
}

static void please_wait_keeps_it_armed(void) {
    tester_init(&t);
    sent(0x7E0, 0x02, 0x21, 0x9F, 0);
    CHECK(!rx(0x7E8, 0x03, 0x7F, 0x21, 0x78, 50));
    CHECK(rx(0x7E8, 0x10, 0x58, 0x61, 0x9F, 4000)); // well after the normal window
}

static void gives_up_after_the_window(void) {
    tester_init(&t);
    sent(0x7E0, 0x02, 0x21, 0x01, 0);
    CHECK(!rx(0x7E8, 0x10, 0x28, 0x61, 0x01, TESTER_REPLY_WINDOW_MS + 1));
    CHECK(!rx(0x7E8, 0x10, 0x28, 0x61, 0x01, 10)); // stays disarmed
}

static void survives_clock_wraparound(void) {
    tester_init(&t);
    sent(0x7E0, 0x02, 0x21, 0x01, 0xFFFFFFF0u);
    CHECK(rx(0x7E8, 0x10, 0x28, 0x61, 0x01, 0x00000010u));
}

static void only_requests_arm_it(void) {
    tester_init(&t);
    sent(0x7E0, 0x30, 0x00, 0x00, 0); // our own flow control
    CHECK(!rx(0x7E8, 0x10, 0x28, 0x61, 0x01, 1));
    sent(0x7DF, 0x02, 0x01, 0x00, 0); // functional request: several ECUs may answer
    CHECK(!rx(0x7E8, 0x10, 0x14, 0x49, 0x02, 1));
    can_frame_t ext = frame(0x7E0, 0x02, 0x21, 0x01, 0);
    ext.extended = true;
    tester_on_sent(&t, &ext, 0);
    CHECK(!rx(0x7E8, 0x10, 0x28, 0x61, 0x01, 1));
}

static void ignores_odd_frames_from_the_ecu(void) {
    tester_init(&t);
    sent(0x7E0, 0x02, 0x21, 0x01, 0);
    can_frame_t shortff = frame(0x7E8, 0x10, 0x28, 0x61, 0x01);
    shortff.dlc = 3;
    CHECK(!tester_on_received(&t, &shortff, 1, &fc));
    can_frame_t ext = frame(0x7E8, 0x10, 0x28, 0x61, 0x01);
    ext.extended = true;
    CHECK(!tester_on_received(&t, &ext, 2, &fc));
    CHECK(rx(0x7E8, 0x10, 0x28, 0x61, 0x01, 3)); // the real one still gets its answer
}

static void arms_for_any_physical_id_0x700_to_0x7F7(void) {
    tester_init(&t);
    sent(0x7D1, 0x02, 0x21, 0x01, 0);
    CHECK(!rx(0x7D8, 0x10, 0x28, 0x61, 0x01, 1)); // not the reply id
    CHECK(!rx(0x7DA, 0x10, 0x28, 0x61, 0x01, 1));
    CHECK(rx(0x7D9, 0x10, 0x28, 0x61, 0x01, 2));
    CHECK(fc.id == 0x7D1);
    tester_init(&t);
    sent(0x7F7, 0x02, 0x21, 0x01, 0);
    CHECK(rx(0x7FF, 0x10, 0x28, 0x61, 0x01, 1));
    CHECK(fc.id == 0x7F7);
}

static void never_arms_outside_the_physical_range(void) {
    tester_init(&t);
    sent(0x7E0, 0x02, 0x21, 0x01, 0);
    sent(0x6FF, 0x02, 0x21, 0x01, 1); // must not re-arm
    sent(0x7F8, 0x02, 0x21, 0x01, 2);
    CHECK(!rx(0x707, 0x10, 0x28, 0x61, 0x01, 3));
    CHECK(!rx(0x7F8, 0x10, 0x28, 0x61, 0x01, 3));
    CHECK(rx(0x7E8, 0x10, 0x28, 0x61, 0x01, 4)); // still following 7E0
    CHECK(fc.id == 0x7E0);
}

// The board's glue (main.c): after each received frame, heard_follow_tester
// lets the pending reply id go when the tester disarms, and holds it while
// "please wait" keeps the tester waiting (Ruling Y).
static void the_pending_reply_id_follows_the_tester(void) {
    heard_t h;
    heard_init(&h);
    tester_init(&t);
    can_frame_t req = frame(0x7E0, 0x02, 0x21, 0x01, 0);
    heard_on_sent(&h, &req, 0); // queued
    heard_follow_tester(&h, &t); // a frame before ours went out: nothing to follow yet
    CHECK(heard_refuses(&h, 0x7E8));
    tester_on_sent(&t, &req, 1); // sent
    CHECK(!rx(0x7E8, 0x03, 0x7F, 0x21, 0x78, 50)); // please wait
    heard_follow_tester(&h, &t);
    heard_expire(&h, TESTER_PENDING_WINDOW_MS + 10);
    CHECK(heard_refuses(&h, 0x7E8)); // held past the first deadline
    CHECK(rx(0x7E8, 0x10, 0x28, 0x61, 0x01, 4000)); // first frame: the tester disarms
    heard_follow_tester(&h, &t);
    CHECK(!heard_refuses(&h, 0x7E8));
}

static void a_silent_module_lets_its_reply_id_go_after_the_window(void) {
    heard_t h;
    heard_init(&h);
    tester_init(&t);
    can_frame_t req = frame(0x7D1, 0x02, 0x21, 0x01, 0);
    heard_on_sent(&h, &req, 0);
    tester_on_sent(&t, &req, 0);
    CHECK(!rx(0x316, 0x05, 0, 0, 0, 100)); // broadcast traffic inside the window
    heard_follow_tester(&h, &t);
    CHECK(heard_refuses(&h, 0x7D9));
    CHECK(!rx(0x316, 0x05, 0, 0, 0, TESTER_REPLY_WINDOW_MS + 1)); // window over
    heard_follow_tester(&h, &t);
    CHECK(!heard_refuses(&h, 0x7D9));
}

// D51: many requests may be in flight; each is followed on its own.
static void two_requests_in_flight_each_get_their_flow_control(void) {
    tester_init(&t);
    sent(0x7E0, 0x02, 0x21, 0x01, 0);
    sent(0x7D1, 0x02, 0x1A, 0x80, 10);
    CHECK(rx(0x7D9, 0x10, 0x14, 0x5A, 0x80, 20)); // the later request's reply comes first
    CHECK(fc.id == 0x7D1);
    CHECK(rx(0x7E8, 0x10, 0x28, 0x61, 0x01, 30));
    CHECK(fc.id == 0x7E0);
    CHECK(!rx(0x7E8, 0x10, 0x28, 0x61, 0x01, 40)); // each answered once
    CHECK(!rx(0x7D9, 0x10, 0x14, 0x5A, 0x80, 41));

    tester_init(&t);
    sent(0x7E0, 0x02, 0x21, 0x01, 0);
    sent(0x7D1, 0x02, 0x1A, 0x80, 10);
    CHECK(rx(0x7E8, 0x10, 0x28, 0x61, 0x01, 20)); // in the order asked
    CHECK(fc.id == 0x7E0);
    CHECK(rx(0x7D9, 0x10, 0x14, 0x5A, 0x80, 30));
    CHECK(fc.id == 0x7D1);
}

static void a_reply_to_one_request_leaves_the_other_waiting(void) {
    tester_init(&t);
    sent(0x7E0, 0x02, 0x01, 0x0C, 0);
    sent(0x7D1, 0x02, 0x21, 0x01, 1);
    CHECK(!rx(0x7E8, 0x04, 0x41, 0x0C, 0x0A, 5)); // 7E0's whole reply in one frame
    CHECK(rx(0x7D9, 0x10, 0x28, 0x61, 0x01, 6));
    CHECK(fc.id == 0x7D1);
}

static void please_wait_extends_only_its_own_request(void) {
    tester_init(&t);
    sent(0x7E0, 0x02, 0x21, 0x9F, 0);
    sent(0x7D1, 0x02, 0x21, 0x01, 0);
    CHECK(!rx(0x7E8, 0x03, 0x7F, 0x21, 0x78, 50));
    CHECK(!rx(0x7D9, 0x10, 0x28, 0x61, 0x01, 4000)); // 7D1's window is over
    CHECK(rx(0x7E8, 0x10, 0x58, 0x61, 0x9F, 4001));
    CHECK(fc.id == 0x7E0);
}

static void a_functional_request_is_followed_but_never_answered(void) {
    tester_init(&t);
    sent(0x7DF, 0x02, 0x09, 0x02, 0);
    CHECK(tester_waiting(&t, 0x7E8) && tester_waiting(&t, 0x7EF));
    CHECK(!tester_waiting(&t, 0x7E7) && !tester_waiting(&t, 0x7F0));
    CHECK(!rx(0x7E8, 0x10, 0x14, 0x49, 0x02, 1)); // no flow control: the module was not asked by name
    CHECK(!tester_waiting(&t, 0x7E8)); // its reply has started
    CHECK(tester_waiting(&t, 0x7E9));
    // a physical request to the same module still gets its flow control
    tester_init(&t);
    sent(0x7E0, 0x02, 0x21, 0x01, 0);
    sent(0x7DF, 0x02, 0x09, 0x02, 1);
    CHECK(rx(0x7E8, 0x10, 0x28, 0x61, 0x01, 2));
    CHECK(fc.id == 0x7E0);
}

// Each pending reply id is released by its own reply, never by another's.
static void the_pending_reply_ids_follow_each_request(void) {
    heard_t h;
    heard_init(&h);
    tester_init(&t);
    can_frame_t a = frame(0x7E0, 0x02, 0x21, 0x01, 0);
    can_frame_t b = frame(0x7D1, 0x02, 0x21, 0x01, 0);
    heard_on_sent(&h, &a, 0);
    heard_on_sent(&h, &b, 0);
    tester_on_sent(&t, &a, 1);
    tester_on_sent(&t, &b, 2);
    CHECK(rx(0x7D9, 0x10, 0x28, 0x61, 0x01, 10)); // b's reply starts
    heard_follow_tester(&h, &t);
    CHECK(!heard_refuses(&h, 0x7D9));
    CHECK(heard_refuses(&h, 0x7E8)); // a's reply has not
    CHECK(!rx(0x7E8, 0x03, 0x7F, 0x21, 0x78, 20)); // a: please wait
    heard_follow_tester(&h, &t);
    heard_expire(&h, TESTER_PENDING_WINDOW_MS + 10);
    CHECK(heard_refuses(&h, 0x7E8)); // held past its first deadline
    CHECK(!rx(0x7E8, 0x05, 0x61, 0x01, 0x00, 3000)); // a's whole reply
    heard_follow_tester(&h, &t);
    CHECK(!heard_refuses(&h, 0x7E8));
}

static void a_functional_requests_reply_ids_are_released_one_by_one(void) {
    heard_t h;
    heard_init(&h);
    tester_init(&t);
    can_frame_t req = frame(0x7DF, 0x02, 0x01, 0x00, 0);
    heard_on_sent(&h, &req, 0);
    tester_on_sent(&t, &req, 1);
    CHECK(!rx(0x7E8, 0x06, 0x41, 0x00, 0xBE, 10)); // the engine ECU answers
    heard_follow_tester(&h, &t);
    CHECK(!heard_refuses(&h, 0x7E8));
    for (uint32_t id = 0x7E9; id <= 0x7EF; id++) CHECK(heard_refuses(&h, id));
    CHECK(!rx(0x7E9, 0x06, 0x41, 0x00, 0x98, 20)); // the gearbox answers
    heard_follow_tester(&h, &t);
    CHECK(!heard_refuses(&h, 0x7E9));
    CHECK(heard_refuses(&h, 0x7EA));
    CHECK(!rx(0x316, 0x05, 0, 0, 0, 1 + TESTER_REPLY_WINDOW_MS + 1)); // nobody else answers in time
    heard_follow_tester(&h, &t);
    for (uint32_t id = 0x7E8; id <= 0x7EF; id++) CHECK(!heard_refuses(&h, id));
}

// Review of V1015, finding 1: the board arms the tester and marks the reply id
// pending in one step when it queues a request (tester_on_queued), so an older
// wait ending can never release the id a newer request is about to be answered on.
static void a_newer_request_keeps_its_reply_id_pending_when_an_older_wait_ends(void) {
    heard_t h;
    heard_init(&h);
    tester_init(&t);
    can_frame_t req = frame(0x7D1, 0x02, 0x21, 0x01, 0);
    tester_on_queued(&t, &h, &req, 0);    // A: never answered
    tester_on_queued(&t, &h, &req, 1600); // B, to the same module, after A's window
    heard_expire(&h, 1601);
    CHECK(!rx(0x316, 0x05, 0, 0, 0, 1601)); // any frame: A's window is over
    heard_follow_tester(&h, &t);
    CHECK(heard_refuses(&h, 0x7D9));
    can_frame_t ask = frame(0x7D9, 0x02, 0x21, 0x01, 0);
    CHECK(!guard_tx_frame_allowed(&h, &ask)); // B's reply may come there
    CHECK(rx(0x7D9, 0x10, 0x28, 0x61, 0x01, 1700)); // and B still gets its flow control
    CHECK(fc.id == 0x7D1);
    heard_follow_tester(&h, &t);
    CHECK(!heard_refuses(&h, 0x7D9));
}

static void the_heard_table_follows_a_wait_it_had_dropped(void) {
    heard_t h;
    heard_init(&h);
    tester_init(&t);
    can_frame_t req = frame(0x7E0, 0x02, 0x21, 0x01, 0);
    tester_on_queued(&t, &h, &req, 0);
    heard_reply_over(&h, 0x7E8); // however the entry went, while the tester waits...
    CHECK(!rx(0x316, 0x05, 0, 0, 0, 10));
    heard_follow_tester(&h, &t);
    CHECK(heard_refuses(&h, 0x7E8)); // ...it is pending again
}

// Finding 2: every request answered on an id is counted; the first reply does
// not end the others.
static void a_broadcast_answer_does_not_end_a_physical_wait_on_the_same_id(void) {
    tester_init(&t);
    sent(0x7E0, 0x02, 0x21, 0x01, 0);
    sent(0x7DF, 0x02, 0x01, 0x00, 1);
    CHECK(!rx(0x7E8, 0x06, 0x41, 0x00, 0xBE, 5)); // the engine answers the broadcast in one frame
    CHECK(tester_waiting(&t, 0x7E8));
    CHECK(rx(0x7E8, 0x10, 0x28, 0x61, 0x01, 6)); // its answer to 7E0 still gets flow control
    CHECK(fc.id == 0x7E0);
    CHECK(!tester_waiting(&t, 0x7E8));
}

static void two_requests_to_one_module_both_get_flow_control(void) {
    tester_init(&t);
    sent(0x7E0, 0x02, 0x21, 0x01, 0);
    sent(0x7E0, 0x02, 0x21, 0x02, 1);
    CHECK(rx(0x7E8, 0x10, 0x28, 0x61, 0x01, 5));
    CHECK(tester_waiting(&t, 0x7E8));
    CHECK(rx(0x7E8, 0x10, 0x28, 0x61, 0x02, 6));
    CHECK(fc.id == 0x7E0);
    CHECK(!rx(0x7E8, 0x10, 0x28, 0x61, 0x03, 7)); // a third was never asked for
    CHECK(!tester_waiting(&t, 0x7E8));
}

static void a_functional_answer_alone_never_gets_flow_control(void) {
    tester_init(&t);
    sent(0x7DF, 0x02, 0x09, 0x02, 0);
    sent(0x7DF, 0x02, 0x09, 0x04, 1);
    CHECK(!rx(0x7E8, 0x10, 0x14, 0x49, 0x02, 2));
    CHECK(!rx(0x7E8, 0x10, 0x14, 0x49, 0x04, 3));
}

static void the_reply_id_stays_pending_until_every_wait_on_it_ends(void) {
    heard_t h;
    heard_init(&h);
    tester_init(&t);
    can_frame_t phys = frame(0x7E0, 0x02, 0x21, 0x01, 0);
    can_frame_t func = frame(0x7DF, 0x02, 0x01, 0x00, 0);
    tester_on_queued(&t, &h, &phys, 0);
    tester_on_queued(&t, &h, &func, 1);
    CHECK(!rx(0x7E8, 0x06, 0x41, 0x00, 0xBE, 5));
    heard_follow_tester(&h, &t);
    CHECK(heard_refuses(&h, 0x7E8));
    CHECK(rx(0x7E8, 0x10, 0x28, 0x61, 0x01, 6));
    heard_follow_tester(&h, &t);
    CHECK(!heard_refuses(&h, 0x7E8));
}

int main(void) {
    RUN(arms_for_any_physical_id_0x700_to_0x7F7);
    RUN(never_arms_outside_the_physical_range);
    RUN(silent_until_a_request_was_sent);
    RUN(answers_the_first_frame_once);
    RUN(follows_the_ecu_that_was_asked);
    RUN(a_single_frame_reply_ends_it);
    RUN(please_wait_keeps_it_armed);
    RUN(gives_up_after_the_window);
    RUN(survives_clock_wraparound);
    RUN(only_requests_arm_it);
    RUN(ignores_odd_frames_from_the_ecu);
    RUN(the_pending_reply_id_follows_the_tester);
    RUN(a_silent_module_lets_its_reply_id_go_after_the_window);
    RUN(two_requests_in_flight_each_get_their_flow_control);
    RUN(a_reply_to_one_request_leaves_the_other_waiting);
    RUN(please_wait_extends_only_its_own_request);
    RUN(a_functional_request_is_followed_but_never_answered);
    RUN(the_pending_reply_ids_follow_each_request);
    RUN(a_functional_requests_reply_ids_are_released_one_by_one);
    RUN(a_newer_request_keeps_its_reply_id_pending_when_an_older_wait_ends);
    RUN(the_heard_table_follows_a_wait_it_had_dropped);
    RUN(a_broadcast_answer_does_not_end_a_physical_wait_on_the_same_id);
    RUN(two_requests_to_one_module_both_get_flow_control);
    RUN(a_functional_answer_alone_never_gets_flow_control);
    RUN(the_reply_id_stays_pending_until_every_wait_on_it_ends);
    return TEST_SUMMARY();
}
