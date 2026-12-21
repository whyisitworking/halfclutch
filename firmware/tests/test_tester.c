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
    CHECK(guard_tx_frame_allowed(&h, fc.id, fc.data, fc.dlc));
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
    heard_follow_tester(&h, &t, false); // a frame before ours went out: nothing to follow yet
    CHECK(heard_refuses(&h, 0x7E8));
    tester_on_sent(&t, &req, 1); // sent
    bool was = t.armed;
    CHECK(!rx(0x7E8, 0x03, 0x7F, 0x21, 0x78, 50)); // please wait
    heard_follow_tester(&h, &t, was);
    heard_expire(&h, TESTER_PENDING_WINDOW_MS + 10);
    CHECK(heard_refuses(&h, 0x7E8)); // held past the first deadline
    was = t.armed;
    CHECK(rx(0x7E8, 0x10, 0x28, 0x61, 0x01, 4000)); // first frame: the tester disarms
    heard_follow_tester(&h, &t, was);
    CHECK(!heard_refuses(&h, 0x7E8));
}

static void a_silent_module_lets_its_reply_id_go_after_the_window(void) {
    heard_t h;
    heard_init(&h);
    tester_init(&t);
    can_frame_t req = frame(0x7D1, 0x02, 0x21, 0x01, 0);
    heard_on_sent(&h, &req, 0);
    tester_on_sent(&t, &req, 0);
    bool was = t.armed;
    CHECK(!rx(0x316, 0x05, 0, 0, 0, 100)); // broadcast traffic inside the window
    heard_follow_tester(&h, &t, was);
    CHECK(heard_refuses(&h, 0x7D9));
    was = t.armed;
    CHECK(!rx(0x316, 0x05, 0, 0, 0, TESTER_REPLY_WINDOW_MS + 1)); // window over
    heard_follow_tester(&h, &t, was);
    CHECK(!heard_refuses(&h, 0x7D9));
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
    return TEST_SUMMARY();
}
