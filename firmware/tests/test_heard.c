#include "test.h"
#include "../core/heard.h"
#include "../core/guard.h"
#include "../core/can_frame.h"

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

static void sending_a_request_marks_its_reply_id(void) {
    heard_t h;
    heard_init(&h);
    can_frame_t f = {.id = 0x7E0, .dlc = 8, .data = {0x02, 0x21, 0x01}};
    heard_on_sent(&h, &f);
    CHECK(heard_has(&h, 0x7E8));
    CHECK(!heard_has(&h, 0x7E0)); // our own request id is not "heard"
    CHECK(!guard_request_id_allowed(&h, 0x7E8));
    CHECK(guard_request_id_allowed(&h, 0x7E1));
    heard_init(&h);
    f.id = 0x7D1;
    heard_on_sent(&h, &f);
    CHECK(heard_has(&h, 0x7D9));
}

static void a_queued_request_refuses_its_reply_id_at_once(void) {
    heard_t h;
    heard_init(&h);
    uint8_t d[8] = {0x02, 0x21, 0x01};
    CHECK(guard_tx_frame_allowed(&h, 0x7D1, d, 8));
    CHECK(guard_tx_frame_allowed(&h, 0x7D9, d, 8)); // pipelined second request, not yet queued
    can_frame_t f = {.id = 0x7D1, .dlc = 8, .data = {0x02, 0x21, 0x01}};
    heard_on_sent(&h, &f); // queue time; no transmit-complete event simulated
    CHECK(!guard_tx_frame_allowed(&h, 0x7D9, d, 8));
    CHECK(guard_tx_frame_allowed(&h, 0x7D1, d, 8)); // asking the same module again is fine
}

static void only_physical_requests_mark_a_reply_id(void) {
    heard_t h;
    heard_init(&h);
    can_frame_t f = {.id = 0x7DF, .dlc = 8, .data = {0x02, 0x01, 0x00}};
    heard_on_sent(&h, &f); // functional: its +8 (7E7) is a request id, must stay free
    CHECK(!heard_has(&h, 0x7E7));
    f.id = 0x6FF;
    heard_on_sent(&h, &f);
    CHECK(!heard_has(&h, 0x707));
    f.id = 0x7F8;
    heard_on_sent(&h, &f);
    CHECK(!heard_has(&h, 0x800));
    f.id = 0x7E0;
    f.extended = true;
    heard_on_sent(&h, &f);
    f.extended = false;
    f.remote = true;
    heard_on_sent(&h, &f);
    for (uint32_t id = 0; id < 0x800; id++) CHECK(!heard_has(&h, id));
}

int main(void) {
    RUN(word_boundaries_set_only_their_own_id);
    RUN(sending_a_request_marks_its_reply_id);
    RUN(a_queued_request_refuses_its_reply_id_at_once);
    RUN(only_physical_requests_mark_a_reply_id);
    RUN(a_fresh_set_has_nothing);
    RUN(marked_ids_are_remembered);
    RUN(ids_of_eleven_bits_or_more_are_ignored);
    return TEST_SUMMARY();
}
