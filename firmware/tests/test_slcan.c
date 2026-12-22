#include "test.h"
#include "../core/slcan.h"

static char out[SLCAN_MAX_LINE];
static slcan_state_t st;
static heard_t heard;

static int line_is(size_t n, const char *want) { return n == strlen(want) && memcmp(out, want, n) == 0; }

static slcan_request_t req;

static void init(void) {
    heard_init(&heard);
    slcan_init(&st, &heard);
    st.bus_steady = true; // most tests start after the board has heard the car long enough
}

static size_t cmd(const char *line, bool overflowed) {
    return slcan_handle_command(&st, line, strlen(line), overflowed ? SLCAN_STATUS_RX_OVERFLOW : 0, out, &req);
}

static void standard_frame(void) {
    can_frame_t f = {.id = 0x316, .dlc = 8, .data = {0x05, 0x1A, 0xF8, 0x0C, 0x1A, 0x00, 0x00, 0x7F}};
    CHECK(line_is(slcan_format_frame(&f, out), "t3168051AF80C1A00007F\r"));
}

static void short_frame_and_leading_zero_id(void) {
    can_frame_t f = {.id = 0x00A, .dlc = 1, .data = {0x0B}};
    CHECK(line_is(slcan_format_frame(&f, out), "t00A10B\r"));
    can_frame_t empty = {.id = 0x7E8, .dlc = 0};
    CHECK(line_is(slcan_format_frame(&empty, out), "t7E80\r"));
}

static void extended_frame(void) {
    can_frame_t f = {.id = 0x18DAF110, .extended = true, .dlc = 2, .data = {0xDE, 0xAD}};
    CHECK(line_is(slcan_format_frame(&f, out), "T18DAF1102DEAD\r"));
}

static void remote_frames_carry_no_data(void) {
    can_frame_t f = {.id = 0x123, .remote = true, .dlc = 4, .data = {1, 2, 3, 4}};
    CHECK(line_is(slcan_format_frame(&f, out), "r1234\r"));
    can_frame_t x = {.id = 0x1ABCDEF0, .extended = true, .remote = true, .dlc = 0};
    CHECK(line_is(slcan_format_frame(&x, out), "R1ABCDEF00\r"));
}

static void longest_line_fits_the_buffer(void) {
    can_frame_t f = {.id = 0x1FFFFFFF, .extended = true, .dlc = 8, .data = {255, 255, 255, 255, 255, 255, 255, 255}};
    size_t n = slcan_format_frame(&f, out);
    CHECK(n == 27 && n <= SLCAN_MAX_LINE);
}

static void invalid_frames_are_refused(void) {
    can_frame_t dlc9 = {.id = 0x123, .dlc = 9};
    can_frame_t wide = {.id = 0x800, .dlc = 0};
    can_frame_t wide_ext = {.id = 0x20000000, .extended = true, .dlc = 0};
    CHECK(slcan_format_frame(&dlc9, out) == 0);
    CHECK(slcan_format_frame(&wide, out) == 0);
    CHECK(slcan_format_frame(&wide_ext, out) == 0);
}

static void streams_by_default_and_follows_open_close(void) {
    init();
    CHECK(st.streaming);
    CHECK(line_is(cmd("C", false), "\r"));
    CHECK(!st.streaming);
    CHECK(line_is(cmd("O", false), "\r"));
    CHECK(st.streaming);
    cmd("C", false);
    CHECK(line_is(cmd("L", false), "\r")); // "open in listen-only mode"
    CHECK(st.streaming);
}

static void setup_commands_are_acknowledged(void) {
    init();
    CHECK(line_is(cmd("S6", false), "\r")); // 500 kbit/s: what we always run at
}

static void other_bit_rates_are_refused(void) {
    init();
    CHECK(line_is(cmd("S4", false), "\a"));
    CHECK(line_is(cmd("S", false), "\a"));
    CHECK(line_is(cmd("s031C", false), "\a"));
}

static void identity_and_status(void) {
    init();
    CHECK(line_is(cmd("V", false), "V1015\r"));
    CHECK(line_is(cmd("N", false), "NCDG1\r"));
    CHECK(line_is(cmd("F", false), "F00\r"));
    CHECK(line_is(cmd("F", true), "F01\r")); // bit 0: receive queue overflowed
}

static void status_reports_a_transmit_fault(void) {
    init();
    CHECK(line_is(slcan_handle_command(&st, "F", 1, SLCAN_STATUS_TX_FAULT, out, &req), "F80\r"));
    CHECK(line_is(slcan_handle_command(&st, "F", 1, SLCAN_STATUS_TX_FAULT | SLCAN_STATUS_RX_OVERFLOW, out, &req), "F81\r"));
}

static void starts_listen_only_and_refuses_transmit(void) {
    init();
    CHECK(!st.tx_enabled);
    CHECK(line_is(cmd("t7E080221010000000000", false), "\a"));
    CHECK(req.what == SLCAN_DO_NOTHING);
}

static void open_enables_guarded_transmit(void) {
    init();
    CHECK(line_is(cmd("O", false), "\r"));
    CHECK(req.what == SLCAN_DO_NORMAL && st.tx_enabled);
    CHECK(line_is(cmd("t7E080221010000000000", false), "z\r"));
    CHECK(req.what == SLCAN_DO_TRANSMIT);
    CHECK(req.frame.id == 0x7E0 && req.frame.dlc == 8 && !req.frame.extended && !req.frame.remote);
    CHECK(req.frame.data[0] == 0x02 && req.frame.data[1] == 0x21 && req.frame.data[2] == 0x01 && req.frame.data[7] == 0x00);
    CHECK(line_is(cmd("t7e08021a900000000000", false), "z\r")); // lower-case hex
    CHECK(line_is(cmd("t7DF802010000000000000", false), "\a")); // one digit too many
    CHECK(line_is(cmd("t7DF802010C0000000000", false), "z\r"));
    CHECK(line_is(cmd("t7DF8061904123456FF00", false), "z\r")); // D52: 19 04 <code> FF
    CHECK(line_is(cmd("t7DF80206000000000000", false), "z\r")); // 06 00
    CHECK(line_is(cmd("t7DF8010A000000000000", false), "z\r")); // 0A
    CHECK(line_is(cmd("t7DF8041802FF00000000", false), "z\r")); // 18 02 FF 00
    CHECK(line_is(cmd("t7DF80414FFFFFF000000", false), "\a")); // 14 clear stays refused
}

static void requests_follow_the_heard_set(void) {
    init();
    cmd("O", false);
    CHECK(line_is(cmd("t7D180221010000000000", false), "z\r")); // unheard, in the widened range
    CHECK(req.what == SLCAN_DO_TRANSMIT && req.frame.id == 0x7D1);
    heard_mark(&heard, 0x7D1);
    CHECK(line_is(cmd("t7D180221010000000000", false), "\a"));
    CHECK(req.what == SLCAN_DO_NOTHING);
    CHECK(line_is(cmd("t7D280221010000000000", false), "z\r"));
    CHECK(line_is(cmd("t7DF802010C0000000000", false), "z\r")); // functional always
    heard_mark(&heard, 0x7DF);
    CHECK(line_is(cmd("t7DF802010C0000000000", false), "z\r"));
    CHECK(line_is(cmd("t7F780221010000000000", false), "z\r"));
    CHECK(line_is(cmd("t7F880221010000000000", false), "\a"));
}

static void a_request_to_a_pending_reply_id_is_refused(void) {
    init();
    cmd("O", false);
    CHECK(line_is(cmd("t7E080221010000000000", false), "z\r"));
    heard_on_sent(&heard, &req.frame, 0); // what the board does when it queues it
    CHECK(line_is(cmd("t7E880221010000000000", false), "\a")); // the ECU may be about to answer there
    CHECK(line_is(cmd("t7F080221010000000000", false), "z\r")); // the next block of the sweep is not skipped
    heard_reply_over(&heard, 0x7E8);
    CHECK(line_is(cmd("t7E880221010000000000", false), "z\r"));
}

static void a_missing_heard_set_refuses_physical_ids(void) {
    slcan_init(&st, NULL);
    st.bus_steady = true;
    cmd("O", false);
    CHECK(line_is(cmd("t7E080221010000000000", false), "\a"));
    CHECK(line_is(cmd("t7DF802010C0000000000", false), "z\r"));
}

static void listen_and_close_disable_transmit(void) {
    init();
    cmd("O", false);
    CHECK(line_is(cmd("L", false), "\r"));
    CHECK(req.what == SLCAN_DO_LISTEN && !st.tx_enabled && st.streaming);
    CHECK(line_is(cmd("t7E080221010000000000", false), "\a"));
    cmd("O", false);
    CHECK(line_is(cmd("C", false), "\r"));
    CHECK(req.what == SLCAN_DO_LISTEN && !st.tx_enabled && !st.streaming);
    CHECK(line_is(cmd("t7E080221010000000000", false), "\a"));
}

static void only_read_requests_get_through(void) {
    static const char *refused[] = {
        "t7E080210810000000000", // 10: start diagnostic session
        "t7E080210030000000000",
        "t7E080227010000000000", // 27: security access
        "t7E08043101FF00000000", // 31: routine control
        "t7E080104000000000000", // 04: clear codes
        "t7E080314FF0000000000", // 14: clear diagnostic information
        "t7E08042E0101AA000000", // 2E: write data
        "t7E08033B01AA00000000", // 3B: write by local id
        "t7E080230010000000000", // 30 as a service: input/output control
        "t7E080211010000000000", // 11: ECU reset
        "t7E08023E000000000000", // 3E: tester present
        "t7E083000000000000000", // flow control from the host
        "t7E081008210100000000", // first frame (multi-frame request)
        "t7E082100000000000000", // consecutive frame
        "t7E080021010000000000", // single frame of length 0
        "t7F880221010000000000", // above the physical range
                "t31680221010000000000", // a broadcast id
        "t7E080221011000000000", // bytes after the payload must be zero
        "t7E0802210100000000AA", // even the last one
        "t7E07022101000000",   // not 8 bytes
        "t7E0802210100",       // truncated
        "t7E0802210100000000GG", // not hex
        "T000007E080221010000000000",
        "r7E08",
    };
    init();
    cmd("O", false);
    for (size_t i = 0; i < sizeof refused / sizeof refused[0]; i++) {
        size_t n = cmd(refused[i], false);
        CHECK(line_is(n, "\a"));
        CHECK(req.what == SLCAN_DO_NOTHING);
    }
}

static void transmit_commands_are_refused(void) {
    init();
    CHECK(line_is(cmd("t7E080221010000000000", false), "\a"));
    CHECK(line_is(cmd("T18DB33F1802010000000000", false), "\a"));
    CHECK(line_is(cmd("r7E00", false), "\a"));
    CHECK(line_is(cmd("R18DB33F10", false), "\a"));
}

static void unknown_and_empty_commands(void) {
    init();
    CHECK(line_is(cmd("?", false), "\a"));
    CHECK(line_is(cmd("", false), "\r")); // a bare carriage return is how hosts flush the line
    CHECK(st.streaming);
}

// M0: 'O' is refused until the board has heard the car for 3 s (bus_stats_steady).
static void open_is_refused_until_the_bus_is_steady(void) {
    heard_init(&heard);
    slcan_init(&st, &heard);
    CHECK(!st.bus_steady); // fails closed until the board says otherwise
    CHECK(line_is(cmd("O", false), "\a"));
    CHECK(req.what == SLCAN_DO_LISTEN && !st.tx_enabled);
    CHECK(st.streaming); // still streams what it hears
    CHECK(line_is(cmd("t7E080221010000000000", false), "\a"));
    st.bus_steady = true;
    CHECK(line_is(cmd("O", false), "\r"));
    CHECK(req.what == SLCAN_DO_NORMAL && st.tx_enabled);
    CHECK(line_is(cmd("t7E080221010000000000", false), "z\r"));
}

// D60: the car's image has no bench commands.
static void bench_commands_are_refused(void) {
    init();
    CHECK(line_is(cmd("D", false), "\a"));
    CHECK(line_is(cmd("H", false), "\a"));
    CHECK(line_is(cmd("E", false), "\a"));
    CHECK(req.what == SLCAN_DO_NOTHING);
}

// A refused 'O' fails closed: if the board was asking, it goes silent (as 'L').
static void a_refused_open_makes_the_board_silent(void) {
    init();
    cmd("O", false);
    CHECK(st.tx_enabled);
    st.bus_steady = false; // the bus went quiet
    CHECK(line_is(cmd("O", false), "\a"));
    CHECK(req.what == SLCAN_DO_LISTEN && !st.tx_enabled && st.streaming);
    CHECK(line_is(cmd("t7E080221010000000000", false), "\a"));
}

int main(void) {
    RUN(standard_frame);
    RUN(short_frame_and_leading_zero_id);
    RUN(extended_frame);
    RUN(remote_frames_carry_no_data);
    RUN(longest_line_fits_the_buffer);
    RUN(invalid_frames_are_refused);
    RUN(streams_by_default_and_follows_open_close);
    RUN(setup_commands_are_acknowledged);
    RUN(other_bit_rates_are_refused);
    RUN(identity_and_status);
    RUN(status_reports_a_transmit_fault);
    RUN(starts_listen_only_and_refuses_transmit);
    RUN(open_enables_guarded_transmit);
    RUN(requests_follow_the_heard_set);
    RUN(a_request_to_a_pending_reply_id_is_refused);
    RUN(a_missing_heard_set_refuses_physical_ids);
    RUN(listen_and_close_disable_transmit);
    RUN(only_read_requests_get_through);
    RUN(transmit_commands_are_refused);
    RUN(unknown_and_empty_commands);
    RUN(open_is_refused_until_the_bus_is_steady);
    RUN(bench_commands_are_refused);
    RUN(a_refused_open_makes_the_board_silent);
    return TEST_SUMMARY();
}
