#include "test.h"
#include "../core/guard.h"

static void services_that_read_are_allowed(void) {
    const uint8_t ok[] = {0x01, 0x02, 0x03, 0x07, 0x09, 0x1A, 0x21, 0x22};
    for (size_t i = 0; i < sizeof ok; i++) CHECK(guard_service_allowed(ok[i]));
}

static void every_other_service_is_refused(void) {
    int allowed = 0;
    for (int s = 0; s <= 0xFF; s++) allowed += guard_service_allowed((uint8_t)s);
    CHECK(allowed == 8);
    // The dangerous ones, named so a regression is obvious.
    CHECK(!guard_service_allowed(0x04)); // clear codes
    CHECK(!guard_service_allowed(0x08)); // control on-board system
    CHECK(!guard_service_allowed(0x10)); // diagnostic session control
    CHECK(!guard_service_allowed(0x11)); // ECU reset
    CHECK(!guard_service_allowed(0x14)); // clear diagnostic information
    CHECK(!guard_service_allowed(0x27)); // security access
    CHECK(!guard_service_allowed(0x2E)); // write data by id
    CHECK(!guard_service_allowed(0x2F)); // input/output control
    CHECK(!guard_service_allowed(0x30)); // KWP input/output control
    CHECK(!guard_service_allowed(0x31)); // routine control
    CHECK(!guard_service_allowed(0x34)); // request download
    CHECK(!guard_service_allowed(0x3B)); // KWP write data by local id
    CHECK(!guard_service_allowed(0x3D)); // write memory
    CHECK(!guard_service_allowed(0x3E)); // tester present
}

static void only_obd_request_ids_are_allowed(void) {
    CHECK(guard_request_id_allowed(0x7DF));
    for (uint32_t id = 0x7E0; id <= 0x7E7; id++) CHECK(guard_request_id_allowed(id));
    CHECK(!guard_request_id_allowed(0x7DE));
    CHECK(!guard_request_id_allowed(0x7E8)); // an ECU reply id
    CHECK(!guard_request_id_allowed(0x316)); // a broadcast id
    CHECK(!guard_request_id_allowed(0x000));
    CHECK(!guard_request_id_allowed(0x18DB33F1)); // 29-bit ids are not used on this car
}

static void single_frame_read_requests_pass(void) {
    const uint8_t m21[8] = {0x02, 0x21, 0x01, 0, 0, 0, 0, 0};
    const uint8_t m22[8] = {0x03, 0x22, 0xF1, 0x90, 0, 0, 0, 0};
    const uint8_t m01[8] = {0x02, 0x01, 0x0C, 0, 0, 0, 0, 0};
    CHECK(guard_tx_frame_allowed(0x7E0, m21, 8));
    CHECK(guard_tx_frame_allowed(0x7E1, m22, 8));
    CHECK(guard_tx_frame_allowed(0x7DF, m01, 8));
}

static void forbidden_services_are_blocked_in_frames(void) {
    const uint8_t session[8] = {0x02, 0x10, 0x03, 0, 0, 0, 0, 0};
    const uint8_t clear[8]   = {0x01, 0x04, 0, 0, 0, 0, 0, 0};
    const uint8_t write[8]   = {0x04, 0x2E, 0xF1, 0x90, 0x41, 0, 0, 0};
    CHECK(!guard_tx_frame_allowed(0x7E0, session, 8));
    CHECK(!guard_tx_frame_allowed(0x7DF, clear, 8));
    CHECK(!guard_tx_frame_allowed(0x7E0, write, 8));
}

static void frames_to_other_ids_are_blocked(void) {
    const uint8_t m21[8] = {0x02, 0x21, 0x01, 0, 0, 0, 0, 0};
    CHECK(!guard_tx_frame_allowed(0x316, m21, 8));
    CHECK(!guard_tx_frame_allowed(0x7E8, m21, 8));
}

static void malformed_single_frames_are_blocked(void) {
    const uint8_t zero_len[8] = {0x00, 0x21, 0x01, 0, 0, 0, 0, 0};
    const uint8_t too_long[8] = {0x08, 0x21, 0x01, 0, 0, 0, 0, 0};
    const uint8_t m21[8]      = {0x02, 0x21, 0x01, 0, 0, 0, 0, 0};
    CHECK(!guard_tx_frame_allowed(0x7E0, zero_len, 8));
    CHECK(!guard_tx_frame_allowed(0x7E0, too_long, 8));
    CHECK(!guard_tx_frame_allowed(0x7E0, m21, 2));  // length byte claims more than the frame holds
    CHECK(!guard_tx_frame_allowed(0x7E0, m21, 0));
    CHECK(!guard_tx_frame_allowed(0x7E0, m21, 9));
    CHECK(!guard_tx_frame_allowed(0x7E0, NULL, 8));
}

static void flow_control_is_allowed_only_to_a_physical_id(void) {
    const uint8_t fc[8] = {0x30, 0x00, 0x00, 0, 0, 0, 0, 0};
    CHECK(guard_tx_frame_allowed(0x7E0, fc, 8));
    CHECK(guard_tx_frame_allowed(0x7E7, fc, 8));
    CHECK(!guard_tx_frame_allowed(0x7DF, fc, 8));
    CHECK(!guard_tx_frame_allowed(0x7E0, fc, 2));
}

static void multi_frame_requests_and_other_frame_types_are_blocked(void) {
    const uint8_t first[8] = {0x10, 0x0A, 0x22, 0xF1, 0x90, 0, 0, 0};
    const uint8_t cons[8]  = {0x21, 0x22, 0xF1, 0x90, 0, 0, 0, 0};
    const uint8_t wait[8]  = {0x31, 0x00, 0x00, 0, 0, 0, 0, 0};
    const uint8_t ovfl[8]  = {0x32, 0x00, 0x00, 0, 0, 0, 0, 0};
    const uint8_t junk[8]  = {0x40, 0x21, 0x01, 0, 0, 0, 0, 0};
    CHECK(!guard_tx_frame_allowed(0x7E0, first, 8));
    CHECK(!guard_tx_frame_allowed(0x7E0, cons, 8));
    CHECK(!guard_tx_frame_allowed(0x7E0, wait, 8));
    CHECK(!guard_tx_frame_allowed(0x7E0, ovfl, 8));
    CHECK(!guard_tx_frame_allowed(0x7E0, junk, 8));
}

int main(void) {
    RUN(services_that_read_are_allowed);
    RUN(every_other_service_is_refused);
    RUN(only_obd_request_ids_are_allowed);
    RUN(single_frame_read_requests_pass);
    RUN(forbidden_services_are_blocked_in_frames);
    RUN(frames_to_other_ids_are_blocked);
    RUN(malformed_single_frames_are_blocked);
    RUN(flow_control_is_allowed_only_to_a_physical_id);
    RUN(multi_frame_requests_and_other_frame_types_are_blocked);
    return TEST_SUMMARY();
}
