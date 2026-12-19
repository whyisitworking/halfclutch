#include "test.h"
#include "../core/frame_queue.h"

static frame_queue_t q;

static can_frame_t frame(uint32_t id) {
    can_frame_t f = {.id = id, .dlc = 2, .data = {(uint8_t)id, (uint8_t)(id >> 8)}};
    return f;
}

static void empty_queue_pops_nothing(void) {
    frame_queue_init(&q);
    can_frame_t out;
    CHECK(!frame_queue_pop(&q, &out));
}

static void frames_come_out_in_order(void) {
    frame_queue_init(&q);
    for (uint32_t i = 1; i <= 3; i++) { can_frame_t f = frame(i); CHECK(frame_queue_push(&q, &f)); }
    can_frame_t out;
    for (uint32_t i = 1; i <= 3; i++) {
        CHECK(frame_queue_pop(&q, &out));
        CHECK(out.id == i && out.dlc == 2 && out.data[0] == (uint8_t)i);
    }
    CHECK(!frame_queue_pop(&q, &out));
}

static void full_queue_refuses_and_counts(void) {
    frame_queue_init(&q);
    for (uint32_t i = 0; i < FRAME_QUEUE_SIZE; i++) { can_frame_t f = frame(i); CHECK(frame_queue_push(&q, &f)); }
    can_frame_t extra = frame(0x7FF);
    CHECK(!frame_queue_push(&q, &extra));
    CHECK(!frame_queue_push(&q, &extra));
    CHECK(q.dropped == 2);
    can_frame_t out;
    CHECK(frame_queue_pop(&q, &out) && out.id == 0); // oldest frame survived
    CHECK(frame_queue_push(&q, &extra));              // room again
    CHECK(q.dropped == 2);
}

static void survives_index_wraparound(void) {
    frame_queue_init(&q);
    q.push_pos = q.pull_pos = 0xFFFFFFF0u; // just before the 32-bit counters wrap
    can_frame_t out;
    for (uint32_t i = 0; i < 100; i++) {
        can_frame_t f = frame(i);
        CHECK(frame_queue_push(&q, &f));
        CHECK(frame_queue_pop(&q, &out) && out.id == i);
    }
    for (uint32_t i = 0; i < FRAME_QUEUE_SIZE; i++) { can_frame_t f = frame(i); CHECK(frame_queue_push(&q, &f)); }
    can_frame_t extra = frame(1);
    CHECK(!frame_queue_push(&q, &extra));
}

int main(void) {
    RUN(empty_queue_pops_nothing);
    RUN(frames_come_out_in_order);
    RUN(full_queue_refuses_and_counts);
    RUN(survives_index_wraparound);
    return TEST_SUMMARY();
}
