#include "test.h"
#include "../core/guard.h"
#include "tx_ok.h"
#include "../core/heard.h"

static void services_that_read_are_allowed(void) {
    const uint8_t ok[] = {0x01, 0x02, 0x03, 0x06, 0x07, 0x09, 0x0A, 0x18, 0x19, 0x1A, 0x21, 0x22};
    for (size_t i = 0; i < sizeof ok; i++) CHECK(guard_service_allowed(ok[i]));
}

static void every_other_service_is_refused(void) {
    int allowed = 0;
    for (int s = 0; s <= 0xFF; s++) allowed += guard_service_allowed((uint8_t)s);
    CHECK(allowed == 12); // D2 and D52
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
    CHECK(!guard_service_allowed(0x85)); // control DTC setting
    CHECK(!guard_service_allowed(0x28)); // communication control
    CHECK(!guard_service_allowed(0x17)); // KWP read status of DTC (not in D52)
}

static void the_d52_services_pass_in_frames(void) {
    heard_t h;
    heard_init(&h);
    const uint8_t m06[8] = {0x02, 0x06, 0x00, 0, 0, 0, 0, 0};
    const uint8_t m0a[8] = {0x01, 0x0A, 0, 0, 0, 0, 0, 0};
    const uint8_t m18[8] = {0x04, 0x18, 0x02, 0xFF, 0x00, 0, 0, 0};
    const uint8_t m19[8] = {0x06, 0x19, 0x04, 0x12, 0x34, 0x56, 0xFF, 0};
    CHECK(tx_ok(&h, 0x7E0, m06, 8));
    CHECK(tx_ok(&h, 0x7DF, m0a, 8));
    CHECK(tx_ok(&h, 0x7D1, m18, 8));
    CHECK(tx_ok(&h, 0x7F7, m19, 8));
    const uint8_t clear14[8] = {0x04, 0x14, 0xFF, 0xFF, 0xFF, 0, 0, 0};
    CHECK(!tx_ok(&h, 0x7E0, clear14, 8));
    CHECK(!tx_ok(&h, 0x7DF, clear14, 8));
}

static void physical_ids_0x700_to_0x7F7_are_allowed_when_not_heard(void) {
    heard_t h;
    heard_init(&h);
    CHECK(guard_request_id_allowed(&h, 0x7DF));
    CHECK(guard_request_id_allowed(&h, 0x700));
    CHECK(guard_request_id_allowed(&h, 0x7D1));
    CHECK(guard_request_id_allowed(&h, 0x7E0));
    CHECK(guard_request_id_allowed(&h, 0x7F7));
    CHECK(!guard_request_id_allowed(&h, 0x6FF));
    CHECK(!guard_request_id_allowed(&h, 0x7F8));
    CHECK(!guard_request_id_allowed(&h, 0x316)); // a broadcast id
    CHECK(!guard_request_id_allowed(&h, 0x000));
    CHECK(!guard_request_id_allowed(&h, 0x18DB33F1)); // 29-bit ids are not used on this car
}

static void a_heard_id_is_refused_but_0x7DF_never(void) {
    heard_t h;
    heard_init(&h);
    heard_mark(&h, 0x7D1);
    heard_mark(&h, 0x7DF);
    CHECK(!guard_request_id_allowed(&h, 0x7D1));
    CHECK(guard_request_id_allowed(&h, 0x7DF));
    CHECK(guard_request_id_allowed(&h, 0x7D2));
}

static void a_null_heard_set_fails_closed(void) {
    CHECK(!guard_request_id_allowed(NULL, 0x7E0));
    CHECK(!guard_request_id_allowed(NULL, 0x700));
    CHECK(!guard_request_id_allowed(NULL, 0x7F7));
    CHECK(guard_request_id_allowed(NULL, 0x7DF));
    CHECK(!guard_request_id_allowed(NULL, 0x6FF));
    uint8_t f[8] = {0x02, 0x21, 0x01};
    CHECK(!tx_ok(NULL, 0x7E0, f, 8));
    CHECK(tx_ok(NULL, 0x7DF, f, 8));
}

static void services_other_than_the_twelve_are_refused_at_every_id(void) {
    heard_t h;
    heard_init(&h);
    const uint8_t bad[] = {0x04, 0x10, 0x11, 0x14, 0x27, 0x2E, 0x31, 0x3E, 0x85};
    const uint32_t ids[] = {0x700, 0x7D1, 0x7DF, 0x7E0, 0x7F7};
    for (size_t i = 0; i < sizeof bad; i++)
        for (size_t j = 0; j < sizeof ids / sizeof ids[0]; j++) {
            const uint8_t f[8] = {0x02, bad[i], 0x00, 0, 0, 0, 0, 0};
            CHECK(!tx_ok(&h, ids[j], f, 8));
        }
}

static void a_read_request_passes_to_every_unheard_id(void) {
    heard_t h;
    heard_init(&h);
    const uint8_t f[8] = {0x02, 0x01, 0x00, 0, 0, 0, 0, 0};
    const uint32_t ok[] = {0x700, 0x7D1, 0x7E0, 0x7F7, 0x7DF};
    for (size_t i = 0; i < sizeof ok / sizeof ok[0]; i++)
        CHECK(tx_ok(&h, ok[i], f, 8));
    CHECK(!tx_ok(&h, 0x6FF, f, 8));
    CHECK(!tx_ok(&h, 0x7F8, f, 8));
    heard_mark(&h, 0x7D1);
    CHECK(!tx_ok(&h, 0x7D1, f, 8));
    heard_mark(&h, 0x7DF);
    CHECK(tx_ok(&h, 0x7DF, f, 8));
}

static void single_frame_read_requests_pass(void) {
    heard_t h;
    heard_init(&h);
    const uint8_t m21[8] = {0x02, 0x21, 0x01, 0, 0, 0, 0, 0};
    const uint8_t m22[8] = {0x03, 0x22, 0xF1, 0x90, 0, 0, 0, 0};
    const uint8_t m01[8] = {0x02, 0x01, 0x0C, 0, 0, 0, 0, 0};
    CHECK(tx_ok(&h, 0x7E0, m21, 8));
    CHECK(tx_ok(&h, 0x7E1, m22, 8));
    CHECK(tx_ok(&h, 0x7DF, m01, 8));
}

static void forbidden_services_are_blocked_in_frames(void) {
    heard_t h;
    heard_init(&h);
    const uint8_t session[8] = {0x02, 0x10, 0x03, 0, 0, 0, 0, 0};
    const uint8_t clear[8]   = {0x01, 0x04, 0, 0, 0, 0, 0, 0};
    const uint8_t write[8]   = {0x04, 0x2E, 0xF1, 0x90, 0x41, 0, 0, 0};
    CHECK(!tx_ok(&h, 0x7E0, session, 8));
    CHECK(!tx_ok(&h, 0x7DF, clear, 8));
    CHECK(!tx_ok(&h, 0x7E0, write, 8));
}

static void frames_to_other_ids_are_blocked(void) {
    heard_t h;
    heard_init(&h);
    const uint8_t m21[8] = {0x02, 0x21, 0x01, 0, 0, 0, 0, 0};
    CHECK(!tx_ok(&h, 0x316, m21, 8));
    CHECK(!tx_ok(&h, 0x7F8, m21, 8));
}

static void malformed_single_frames_are_blocked(void) {
    heard_t h;
    heard_init(&h);
    const uint8_t zero_len[8] = {0x00, 0x21, 0x01, 0, 0, 0, 0, 0};
    const uint8_t too_long[8] = {0x08, 0x21, 0x01, 0, 0, 0, 0, 0};
    const uint8_t m21[8]      = {0x02, 0x21, 0x01, 0, 0, 0, 0, 0};
    CHECK(!tx_ok(&h, 0x7E0, zero_len, 8));
    CHECK(!tx_ok(&h, 0x7E0, too_long, 8));
    CHECK(!tx_ok(&h, 0x7E0, m21, 2));  // length byte claims more than the frame holds
    CHECK(!tx_ok(&h, 0x7E0, m21, 0));
    CHECK(!tx_ok(&h, 0x7E0, m21, 9));
    CHECK(!tx_ok(&h, 0x7E0, NULL, 8));
}

static void flow_control_is_allowed_only_to_a_physical_id(void) {
    heard_t h;
    heard_init(&h);
    const uint8_t fc[8] = {0x30, 0x00, 0x00, 0, 0, 0, 0, 0};
    CHECK(tx_ok(&h, 0x7E0, fc, 8));
    CHECK(tx_ok(&h, 0x7E7, fc, 8));
    CHECK(!tx_ok(&h, 0x7DF, fc, 8));
    CHECK(tx_ok(&h, 0x7D1, fc, 8));
    heard_mark(&h, 0x7D1);
    CHECK(!tx_ok(&h, 0x7D1, fc, 8));
    CHECK(!tx_ok(&h, 0x7E0, fc, 2));
}

static void multi_frame_requests_and_other_frame_types_are_blocked(void) {
    heard_t h;
    heard_init(&h);
    const uint8_t first[8] = {0x10, 0x0A, 0x22, 0xF1, 0x90, 0, 0, 0};
    const uint8_t cons[8]  = {0x21, 0x22, 0xF1, 0x90, 0, 0, 0, 0};
    const uint8_t wait[8]  = {0x31, 0x00, 0x00, 0, 0, 0, 0, 0};
    const uint8_t ovfl[8]  = {0x32, 0x00, 0x00, 0, 0, 0, 0, 0};
    const uint8_t junk[8]  = {0x40, 0x21, 0x01, 0, 0, 0, 0, 0};
    CHECK(!tx_ok(&h, 0x7E0, first, 8));
    CHECK(!tx_ok(&h, 0x7E0, cons, 8));
    CHECK(!tx_ok(&h, 0x7E0, wait, 8));
    CHECK(!tx_ok(&h, 0x7E0, ovfl, 8));
    CHECK(!tx_ok(&h, 0x7E0, junk, 8));
}

static void extended_and_remote_frames_are_refused(void) {
    heard_t h;
    heard_init(&h);
    can_frame_t f = {.id = 0x7E0, .dlc = 8, .data = {0x02, 0x21, 0x01}};
    CHECK(guard_tx_frame_allowed(&h, &f)); // the same frame as a standard data frame passes
    f.extended = true;
    CHECK(!guard_tx_frame_allowed(&h, &f));
    f.id = 0x18DA10F1; // a 29-bit physical request id
    CHECK(!guard_tx_frame_allowed(&h, &f));
    f.id = 0x7E0;
    f.extended = false;
    f.remote = true;
    CHECK(!guard_tx_frame_allowed(&h, &f));
    can_frame_t fc = {.id = 0x7E0, .dlc = 8, .data = {0x30}, .remote = true};
    CHECK(!guard_tx_frame_allowed(&h, &fc));
    fc.remote = false;
    fc.extended = true;
    CHECK(!guard_tx_frame_allowed(&h, &fc));
}

static void bytes_after_a_single_frame_payload_must_be_zero(void) {
    heard_t h;
    heard_init(&h);
    const uint8_t padded[8] = {0x02, 0x21, 0x01, 0, 0, 0, 0, 0};
    const uint8_t full[8]   = {0x07, 0x19, 0x04, 0x12, 0x34, 0x56, 0xFF, 0x01}; // no padding left
    const uint8_t junk3[8]  = {0x02, 0x21, 0x01, 0x10, 0, 0, 0, 0};
    const uint8_t junk7[8]  = {0x02, 0x21, 0x01, 0, 0, 0, 0, 0x55};
    const uint8_t aa[8]     = {0x02, 0x21, 0x01, 0xAA, 0xAA, 0xAA, 0xAA, 0xAA}; // other testers' padding
    CHECK(tx_ok(&h, 0x7E0, padded, 8));
    CHECK(tx_ok(&h, 0x7E0, full, 8));
    CHECK(!tx_ok(&h, 0x7E0, junk3, 8));
    CHECK(!tx_ok(&h, 0x7E0, junk7, 8));
    CHECK(!tx_ok(&h, 0x7E0, aa, 8));
    CHECK(!tx_ok(&h, 0x7DF, junk3, 8));
    CHECK(tx_ok(&h, 0x7E0, padded, 3)); // a short frame has no padding to check
}

int main(void) {
    RUN(services_that_read_are_allowed);
    RUN(every_other_service_is_refused);
    RUN(physical_ids_0x700_to_0x7F7_are_allowed_when_not_heard);
    RUN(a_heard_id_is_refused_but_0x7DF_never);
    RUN(a_null_heard_set_fails_closed);
    RUN(services_other_than_the_twelve_are_refused_at_every_id);
    RUN(a_read_request_passes_to_every_unheard_id);
    RUN(single_frame_read_requests_pass);
    RUN(the_d52_services_pass_in_frames);
    RUN(forbidden_services_are_blocked_in_frames);
    RUN(frames_to_other_ids_are_blocked);
    RUN(malformed_single_frames_are_blocked);
    RUN(flow_control_is_allowed_only_to_a_physical_id);
    RUN(multi_frame_requests_and_other_frame_types_are_blocked);
    RUN(extended_and_remote_frames_are_refused);
    RUN(bytes_after_a_single_frame_payload_must_be_zero);
    return TEST_SUMMARY();
}
