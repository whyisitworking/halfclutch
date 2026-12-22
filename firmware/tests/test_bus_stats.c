#include "test.h"
#include "../core/bus_stats.h"

static bus_stats_t st;

static void see(uint32_t id, bool extended, uint32_t now) {
    can_frame_t f = {.id = id, .extended = extended, .dlc = 0};
    bus_stats_on_frame(&st, &f, now);
}

static void starts_empty_and_inactive(void) {
    bus_stats_init(&st);
    CHECK(st.frames == 0 && st.unique_ids == 0);
    CHECK(!bus_stats_active(&st, 0));
    CHECK(!bus_stats_active(&st, 100)); // "no frame yet" must not look like "frame at time 0"
}

static void counts_frames_and_distinct_ids(void) {
    bus_stats_init(&st);
    see(0x316, false, 1); see(0x316, false, 2); see(0x329, false, 3); see(0x000, false, 4); see(0x7FF, false, 5);
    see(0x316, false, 6);
    CHECK(st.frames == 6);
    CHECK(st.unique_ids == 4);
}

static void extended_frames_count_but_are_not_tracked_by_id(void) {
    bus_stats_init(&st);
    see(0x18DAF110, true, 1);
    see(0x316, true, 2); // extended id that happens to be small: still not an 11-bit id
    CHECK(st.frames == 2);
    CHECK(st.unique_ids == 0);
}

static void active_only_while_frames_keep_arriving(void) {
    bus_stats_init(&st);
    see(0x316, false, 1000);
    CHECK(bus_stats_active(&st, 1000));
    CHECK(bus_stats_active(&st, 1000 + BUS_ACTIVE_WINDOW_MS));
    CHECK(!bus_stats_active(&st, 1000 + BUS_ACTIVE_WINDOW_MS + 1));
    see(0x316, false, 5000);
    CHECK(bus_stats_active(&st, 5001));
}

static void active_check_survives_clock_wrap(void) {
    bus_stats_init(&st);
    see(0x316, false, 0xFFFFFFF0u);
    CHECK(bus_stats_active(&st, 0x00000010u));  // 32 ms later
    CHECK(!bus_stats_active(&st, 0x00000400u)); // about a second later
}

static void rate_is_zero_until_a_full_second_has_passed(void) {
    rate_meter_t m; rate_meter_init(&m);
    CHECK(rate_meter_update(&m, 0, 0) == 0);
    CHECK(rate_meter_update(&m, 500, 400) == 0);
    CHECK(rate_meter_update(&m, 1500, 1000) == 1500);
}

static void rate_holds_between_refreshes_then_updates(void) {
    rate_meter_t m; rate_meter_init(&m);
    rate_meter_update(&m, 0, 0);
    CHECK(rate_meter_update(&m, 2000, 1000) == 2000);
    CHECK(rate_meter_update(&m, 2900, 1500) == 2000); // mid-window: still the last value
    CHECK(rate_meter_update(&m, 3000, 2000) == 1000);
    CHECK(rate_meter_update(&m, 3000, 3000) == 0);    // bus went quiet
}

static void rate_scales_when_the_window_is_longer_than_a_second(void) {
    rate_meter_t m; rate_meter_init(&m);
    rate_meter_update(&m, 0, 0);
    CHECK(rate_meter_update(&m, 3000, 2000) == 1500);
}

static void rate_does_not_depend_on_when_it_is_first_called(void) {
    rate_meter_t m; rate_meter_init(&m);
    CHECK(rate_meter_update(&m, 90000, 60000) == 0); // first sight of a bus that has been running
    CHECK(rate_meter_update(&m, 91200, 61000) == 1200);
}

static void rate_survives_counter_and_clock_wrap(void) {
    rate_meter_t m; rate_meter_init(&m);
    rate_meter_update(&m, 0xFFFFFF00u, 0xFFFFFE00u);
    CHECK(rate_meter_update(&m, 0x00000300u, 0x000001E8u) == 1024); // +1024 frames in 1000 ms
}

static int text_is(uint32_t n, const char *want) {
    char out[COUNT_TEXT_SIZE];
    format_count(n, out);
    if (strcmp(out, want) != 0) printf("    format_count(%u) = \"%s\", want \"%s\"\n", (unsigned)n, out, want);
    return strcmp(out, want) == 0;
}

static void small_counts_are_shown_exactly(void) {
    CHECK(text_is(0, "0"));
    CHECK(text_is(7, "7"));
    CHECK(text_is(1842, "1842"));
    CHECK(text_is(9999, "9999"));
}

static void thousands(void) {
    CHECK(text_is(10000, "10.0k"));
    CHECK(text_is(12345, "12.3k"));
    CHECK(text_is(99999, "99.9k")); // truncates: never shows more than was counted
    CHECK(text_is(100000, "100k"));
    CHECK(text_is(999999, "999k"));
}

static void millions_and_beyond(void) {
    CHECK(text_is(1000000, "1.0M"));
    CHECK(text_is(4567890, "4.5M"));
    CHECK(text_is(123456789, "123M"));
    CHECK(text_is(999999999, "999M"));
    CHECK(text_is(1000000000, "1.0G"));
    CHECK(text_is(0xFFFFFFFFu, "4.2G"));
}

// The board asks nothing until it has heard the car long enough to know
// which ids the car uses (M0): 3 s of frames with no gap over 1 s.
static void steady_after_three_seconds_of_frames_without_a_gap(void) {
    bus_stats_init(&st);
    CHECK(!bus_stats_steady(&st, 0));
    CHECK(!bus_stats_steady(&st, 10000)); // nothing heard at all
    for (uint32_t t = 1000; t < 4000; t += 100)
        see(0x316, false, t);
    CHECK(!bus_stats_steady(&st, 3900)); // 2.9 s
    see(0x316, false, 4000);
    CHECK(bus_stats_steady(&st, 4000)); // 3 s
    CHECK(bus_stats_steady(&st, 5000)); // the last frame 1 s ago
    CHECK(!bus_stats_steady(&st, 5001)); // the bus went quiet
}

static void a_gap_starts_the_three_seconds_again(void) {
    bus_stats_init(&st);
    for (uint32_t t = 0; t <= 5000; t += 100)
        see(0x316, false, t);
    CHECK(bus_stats_steady(&st, 5000));
    see(0x316, false, 6001); // 1001 ms after the last: the car slept and woke
    CHECK(!bus_stats_steady(&st, 6001));
    for (uint32_t t = 6001; t < 9001; t += 500)
        see(0x316, false, t);
    CHECK(!bus_stats_steady(&st, 8501));
    see(0x316, false, 9001);
    CHECK(bus_stats_steady(&st, 9001));
}

static void steady_check_survives_clock_wrap(void) {
    bus_stats_init(&st);
    for (uint32_t t = 0xFFFFF000u; t != 0x00000400u; t += 200)
        see(0x316, false, t);
    see(0x316, false, 0x00000400u);
    CHECK(bus_stats_steady(&st, 0x00000400u)); // 5 s across the wrap
}

int main(void) {
    RUN(starts_empty_and_inactive);
    RUN(counts_frames_and_distinct_ids);
    RUN(extended_frames_count_but_are_not_tracked_by_id);
    RUN(active_only_while_frames_keep_arriving);
    RUN(active_check_survives_clock_wrap);
    RUN(steady_after_three_seconds_of_frames_without_a_gap);
    RUN(a_gap_starts_the_three_seconds_again);
    RUN(steady_check_survives_clock_wrap);
    RUN(rate_is_zero_until_a_full_second_has_passed);
    RUN(rate_holds_between_refreshes_then_updates);
    RUN(rate_scales_when_the_window_is_longer_than_a_second);
    RUN(rate_does_not_depend_on_when_it_is_first_called);
    RUN(rate_survives_counter_and_clock_wrap);
    RUN(small_counts_are_shown_exactly);
    RUN(thousands);
    RUN(millions_and_beyond);
    return TEST_SUMMARY();
}
