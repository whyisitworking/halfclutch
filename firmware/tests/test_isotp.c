#include "test.h"
#include "../core/isotp.h"
#include "../core/guard.h"

static isotp_rx_t rx;

static isotp_result_t feed(const uint8_t f[8], uint32_t now) { return isotp_rx_feed(&rx, f, 8, now); }

// Feeds a whole message the way an ECU would send it, and returns the last result.
static isotp_result_t feed_message(const uint8_t *msg, uint16_t len, uint32_t t0) {
    uint8_t f[8];
    if (len <= 7) {
        memset(f, 0xAA, 8); f[0] = (uint8_t)len; memcpy(f + 1, msg, len);
        return feed(f, t0);
    }
    f[0] = (uint8_t)(0x10 | (len >> 8)); f[1] = (uint8_t)len; memcpy(f + 2, msg, 6);
    isotp_result_t r = feed(f, t0);
    if (r != ISOTP_NEED_FC) return r;
    uint16_t pos = 6; uint8_t sn = 1;
    while (pos < len) {
        uint16_t n = (uint16_t)(len - pos > 7 ? 7 : len - pos);
        memset(f, 0xAA, 8); f[0] = (uint8_t)(0x20 | sn); memcpy(f + 1, msg + pos, n);
        r = feed(f, ++t0);
        pos = (uint16_t)(pos + n); sn = (uint8_t)((sn + 1) & 0x0F);
        if (pos < len && r != ISOTP_NONE) return r;
    }
    return r;
}

static void build_single_frame(void) {
    uint8_t out[8]; memset(out, 0xEE, 8);
    const uint8_t req[] = {0x21, 0x01};
    CHECK(isotp_build_single(req, 2, out) == 0);
    const uint8_t want[8] = {0x02, 0x21, 0x01, 0, 0, 0, 0, 0};
    CHECK(memcmp(out, want, 8) == 0);
}

static void build_single_frame_of_seven_bytes(void) {
    uint8_t out[8];
    const uint8_t req[] = {0x22, 1, 2, 3, 4, 5, 6};
    CHECK(isotp_build_single(req, 7, out) == 0);
    const uint8_t want[8] = {0x07, 0x22, 1, 2, 3, 4, 5, 6};
    CHECK(memcmp(out, want, 8) == 0);
}

static void build_single_rejects_empty_and_oversize(void) {
    uint8_t out[8];
    const uint8_t req[8] = {0x22};
    CHECK(isotp_build_single(req, 0, out) == -1);
    CHECK(isotp_build_single(req, 8, out) == -1);
    CHECK(isotp_build_single(NULL, 2, out) == -1);
}

static void build_flow_control(void) {
    uint8_t out[8]; memset(out, 0xEE, 8);
    isotp_build_flow_control(out);
    const uint8_t want[8] = {0x30, 0x00, 0x00, 0, 0, 0, 0, 0};
    CHECK(memcmp(out, want, 8) == 0);
}

static void built_frames_pass_the_guard(void) {
    heard_t heard0;
    heard_init(&heard0);
    uint8_t out[8];
    const uint8_t req[] = {0x22, 0xF1, 0x90};
    isotp_build_single(req, 3, out);
    CHECK(guard_tx_frame_allowed(&heard0, 0x7E0, out, 8));
    isotp_build_flow_control(out);
    CHECK(guard_tx_frame_allowed(&heard0, 0x7E0, out, 8));
}

static void receive_single_frame(void) {
    isotp_rx_init(&rx);
    const uint8_t f[8] = {0x04, 0x41, 0x0C, 0x1A, 0xF8, 0xAA, 0xAA, 0xAA};
    CHECK(feed(f, 0) == ISOTP_COMPLETE);
    CHECK(rx.len == 4);
    const uint8_t want[] = {0x41, 0x0C, 0x1A, 0xF8};
    CHECK(memcmp(rx.buf, want, 4) == 0);
}

static void receive_single_frame_with_short_dlc(void) {
    isotp_rx_init(&rx);
    const uint8_t f[3] = {0x02, 0x61, 0x01};
    CHECK(isotp_rx_feed(&rx, f, 3, 0) == ISOTP_COMPLETE);
    CHECK(rx.len == 2);
}

static void single_frame_with_bad_length_is_an_error(void) {
    isotp_rx_init(&rx);
    const uint8_t zero[8] = {0x00, 1, 2, 3, 4, 5, 6, 7};
    CHECK(feed(zero, 0) == ISOTP_ERROR);
    CHECK(rx.error == ISOTP_ERR_BAD_LENGTH);
    const uint8_t eight[8] = {0x08, 1, 2, 3, 4, 5, 6, 7};
    CHECK(feed(eight, 0) == ISOTP_ERROR);
    const uint8_t f[3] = {0x05, 0x61, 0x01}; // claims 5 bytes, frame holds 2
    CHECK(isotp_rx_feed(&rx, f, 3, 0) == ISOTP_ERROR);
    CHECK(isotp_rx_feed(&rx, f, 0, 0) == ISOTP_ERROR);
}

static void receive_two_frame_message(void) {
    isotp_rx_init(&rx);
    // 10 bytes: 6 in the first frame, 4 in one consecutive frame.
    const uint8_t ff[8] = {0x10, 0x0A, 0x61, 0x01, 1, 2, 3, 4};
    const uint8_t cf[8] = {0x21, 5, 6, 7, 8, 0xAA, 0xAA, 0xAA};
    CHECK(feed(ff, 0) == ISOTP_NEED_FC);
    CHECK(feed(cf, 5) == ISOTP_COMPLETE);
    CHECK(rx.len == 10);
    const uint8_t want[] = {0x61, 0x01, 1, 2, 3, 4, 5, 6, 7, 8};
    CHECK(memcmp(rx.buf, want, 10) == 0);
}

static void receive_long_message_with_sequence_wrap(void) {
    isotp_rx_init(&rx);
    uint8_t msg[200];
    for (int i = 0; i < 200; i++) msg[i] = (uint8_t)(i * 7 + 3);
    CHECK(feed_message(msg, 200, 0) == ISOTP_COMPLETE); // 28 consecutive frames: sn wraps past 15
    CHECK(rx.len == 200);
    CHECK(memcmp(rx.buf, msg, 200) == 0);
}

static void receive_maximum_length_message(void) {
    isotp_rx_init(&rx);
    static uint8_t msg[ISOTP_MAX_PAYLOAD];
    for (int i = 0; i < ISOTP_MAX_PAYLOAD; i++) msg[i] = (uint8_t)(i ^ (i >> 8));
    CHECK(feed_message(msg, ISOTP_MAX_PAYLOAD, 0) == ISOTP_COMPLETE);
    CHECK(rx.len == ISOTP_MAX_PAYLOAD);
    CHECK(memcmp(rx.buf, msg, ISOTP_MAX_PAYLOAD) == 0);
}

static void receiver_is_reusable_after_a_message(void) {
    isotp_rx_init(&rx);
    uint8_t a[30], b[3] = {0x61, 0x02, 0x55};
    memset(a, 0x11, sizeof a);
    CHECK(feed_message(a, 30, 0) == ISOTP_COMPLETE);
    CHECK(feed_message(b, 3, 100) == ISOTP_COMPLETE);
    CHECK(rx.len == 3 && memcmp(rx.buf, b, 3) == 0);
}

static void wrong_sequence_number_aborts(void) {
    isotp_rx_init(&rx);
    const uint8_t ff[8] = {0x10, 0x14, 0x61, 0x01, 1, 2, 3, 4};
    const uint8_t skipped[8] = {0x22, 5, 6, 7, 8, 9, 10, 11}; // should have been 0x21
    const uint8_t next[8] = {0x21, 5, 6, 7, 8, 9, 10, 11};
    CHECK(feed(ff, 0) == ISOTP_NEED_FC);
    CHECK(feed(skipped, 1) == ISOTP_ERROR);
    CHECK(rx.error == ISOTP_ERR_SEQUENCE);
    // Reception was abandoned, so a following consecutive frame is unexpected.
    CHECK(feed(next, 2) == ISOTP_ERROR);
    CHECK(rx.error == ISOTP_ERR_UNEXPECTED_CF);
}

static void consecutive_frame_without_first_frame_is_an_error(void) {
    isotp_rx_init(&rx);
    const uint8_t cf[8] = {0x21, 1, 2, 3, 4, 5, 6, 7};
    CHECK(feed(cf, 0) == ISOTP_ERROR);
    CHECK(rx.error == ISOTP_ERR_UNEXPECTED_CF);
}

static void gap_longer_than_timeout_aborts(void) {
    isotp_rx_init(&rx);
    const uint8_t ff[8] = {0x10, 0x14, 0x61, 0x01, 1, 2, 3, 4};
    const uint8_t cf[8] = {0x21, 5, 6, 7, 8, 9, 10, 11};
    CHECK(feed(ff, 5000) == ISOTP_NEED_FC);
    CHECK(feed(cf, 5000 + ISOTP_FRAME_TIMEOUT_MS + 1) == ISOTP_ERROR);
    CHECK(rx.error == ISOTP_ERR_TIMEOUT);
}

static void gap_within_timeout_is_fine_even_across_clock_wrap(void) {
    isotp_rx_init(&rx);
    const uint8_t ff[8] = {0x10, 0x0A, 0x61, 0x01, 1, 2, 3, 4};
    const uint8_t cf[8] = {0x21, 5, 6, 7, 8, 0, 0, 0};
    CHECK(feed(ff, 0xFFFFFF00u) == ISOTP_NEED_FC);
    CHECK(feed(cf, 0x00000100u) == ISOTP_COMPLETE); // 512 ms later, millisecond counter wrapped
}

static void first_frame_with_bad_length_is_an_error(void) {
    isotp_rx_init(&rx);
    const uint8_t fits_single[8] = {0x10, 0x07, 0x61, 0x01, 1, 2, 3, 4};
    const uint8_t escape[8] = {0x10, 0x00, 0x00, 0x00, 0x10, 0x00, 1, 2}; // 32-bit length form
    CHECK(feed(fits_single, 0) == ISOTP_ERROR);
    CHECK(rx.error == ISOTP_ERR_BAD_LENGTH);
    CHECK(feed(escape, 0) == ISOTP_ERROR);
    const uint8_t ff[8] = {0x10, 0x0A, 0x61, 0x01, 1, 2, 3, 4};
    CHECK(isotp_rx_feed(&rx, ff, 7, 0) == ISOTP_ERROR); // a first frame must be 8 bytes
}

static void short_consecutive_frame_is_an_error(void) {
    isotp_rx_init(&rx);
    const uint8_t ff[8] = {0x10, 0x14, 0x61, 0x01, 1, 2, 3, 4};
    const uint8_t cf[4] = {0x21, 5, 6, 7}; // 14 bytes still due, frame carries 3
    CHECK(feed(ff, 0) == ISOTP_NEED_FC);
    CHECK(isotp_rx_feed(&rx, cf, 4, 1) == ISOTP_ERROR);
    CHECK(rx.error == ISOTP_ERR_BAD_LENGTH);
}

static void last_consecutive_frame_may_be_short(void) {
    isotp_rx_init(&rx);
    const uint8_t ff[8] = {0x10, 0x08, 0x61, 0x01, 1, 2, 3, 4};
    const uint8_t cf[3] = {0x21, 5, 6};
    CHECK(feed(ff, 0) == ISOTP_NEED_FC);
    CHECK(isotp_rx_feed(&rx, cf, 3, 1) == ISOTP_COMPLETE);
    CHECK(rx.len == 8);
}

static void new_message_replaces_one_in_progress(void) {
    isotp_rx_init(&rx);
    const uint8_t ff[8] = {0x10, 0x14, 0x61, 0x01, 1, 2, 3, 4};
    const uint8_t sf[8] = {0x03, 0x7F, 0x21, 0x12, 0, 0, 0, 0};
    const uint8_t cf[8] = {0x21, 5, 6, 7, 8, 9, 10, 11};
    CHECK(feed(ff, 0) == ISOTP_NEED_FC);
    CHECK(feed(sf, 1) == ISOTP_COMPLETE);
    CHECK(rx.len == 3 && rx.buf[0] == 0x7F);
    CHECK(feed(cf, 2) == ISOTP_ERROR); // the old transfer is gone
    CHECK(feed(ff, 3) == ISOTP_NEED_FC);
    CHECK(feed(ff, 4) == ISOTP_NEED_FC); // restart
    CHECK(feed(cf, 5) == ISOTP_NONE);
}

static void flow_control_and_unknown_frames(void) {
    isotp_rx_init(&rx);
    const uint8_t fc[8] = {0x30, 0, 0, 0, 0, 0, 0, 0};
    const uint8_t junk[8] = {0x40, 0, 0, 0, 0, 0, 0, 0};
    CHECK(feed(fc, 0) == ISOTP_NONE); // an ECU never needs to send us one; ignore it
    CHECK(feed(junk, 0) == ISOTP_ERROR);
    CHECK(rx.error == ISOTP_ERR_BAD_PCI);
    CHECK(isotp_rx_feed(&rx, NULL, 8, 0) == ISOTP_ERROR);
}

int main(void) {
    RUN(build_single_frame);
    RUN(build_single_frame_of_seven_bytes);
    RUN(build_single_rejects_empty_and_oversize);
    RUN(build_flow_control);
    RUN(built_frames_pass_the_guard);
    RUN(receive_single_frame);
    RUN(receive_single_frame_with_short_dlc);
    RUN(single_frame_with_bad_length_is_an_error);
    RUN(receive_two_frame_message);
    RUN(receive_long_message_with_sequence_wrap);
    RUN(receive_maximum_length_message);
    RUN(receiver_is_reusable_after_a_message);
    RUN(wrong_sequence_number_aborts);
    RUN(consecutive_frame_without_first_frame_is_an_error);
    RUN(gap_longer_than_timeout_aborts);
    RUN(gap_within_timeout_is_fine_even_across_clock_wrap);
    RUN(first_frame_with_bad_length_is_an_error);
    RUN(short_consecutive_frame_is_an_error);
    RUN(last_consecutive_frame_may_be_short);
    RUN(new_message_replaces_one_in_progress);
    RUN(flow_control_and_unknown_frames);
    return TEST_SUMMARY();
}
