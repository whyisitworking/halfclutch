#include "bus_stats.h"

#include <stdio.h>
#include <string.h>

void bus_stats_init(bus_stats_t *s) {
    s->frames = 0;
    s->unique_ids = 0;
    s->last_frame_ms = 0;
    s->run_start_ms = 0;
    memset(s->seen_ids, 0, sizeof s->seen_ids);
}

void bus_stats_on_frame(bus_stats_t *s, const can_frame_t *frame, uint32_t now_ms) {
    if (!frame->extended && frame->id <= 0x7FF) {
        uint32_t bit = 1u << (frame->id % 32);
        uint32_t *word = &s->seen_ids[frame->id / 32];
        if (!(*word & bit)) {
            *word |= bit;
            s->unique_ids = s->unique_ids + 1;
        }
    }
    if (s->frames == 0 || (uint32_t)(now_ms - s->last_frame_ms) > BUS_STEADY_GAP_MS)
        s->run_start_ms = now_ms;
    s->last_frame_ms = now_ms;
    s->frames = s->frames + 1; // last, so a reader never sees a count without its time
}

bool bus_stats_active(const bus_stats_t *s, uint32_t now_ms) {
    if (s->frames == 0)
        return false;
    return (uint32_t)(now_ms - s->last_frame_ms) <= BUS_ACTIVE_WINDOW_MS;
}

bool bus_stats_steady(const bus_stats_t *s, uint32_t now_ms) {
    if (s->frames == 0)
        return false;
    return (uint32_t)(now_ms - s->last_frame_ms) <= BUS_STEADY_GAP_MS &&
           (uint32_t)(now_ms - s->run_start_ms) >= BUS_STEADY_MS;
}

void rate_meter_init(rate_meter_t *m) {
    m->last_count = 0;
    m->last_ms = 0;
    m->rate = 0;
    m->primed = false;
}

uint32_t rate_meter_update(rate_meter_t *m, uint32_t count, uint32_t now_ms) {
    if (!m->primed) {
        m->last_count = count;
        m->last_ms = now_ms;
        m->primed = true;
        return 0;
    }
    uint32_t elapsed = now_ms - m->last_ms;
    if (elapsed >= 1000) {
        uint32_t delta = count - m->last_count;
        m->rate = (uint32_t)((uint64_t)delta * 1000 / elapsed);
        m->last_count = count;
        m->last_ms = now_ms;
    }
    return m->rate;
}

// One decimal place below 100 of a unit, none above; always truncated.
static void scaled(uint32_t n, uint32_t unit, char suffix, char out[COUNT_TEXT_SIZE]) {
    uint32_t whole = n / unit;
    if (whole >= 100)
        snprintf(out, COUNT_TEXT_SIZE, "%u%c", (unsigned)whole, suffix);
    else
        snprintf(out, COUNT_TEXT_SIZE, "%u.%u%c", (unsigned)whole, (unsigned)(n % unit / (unit / 10)), suffix);
}

void format_count(uint32_t n, char out[COUNT_TEXT_SIZE]) {
    if (n < 10000)
        snprintf(out, COUNT_TEXT_SIZE, "%u", (unsigned)n);
    else if (n < 1000000)
        scaled(n, 1000, 'k', out);
    else if (n < 1000000000)
        scaled(n, 1000000, 'M', out);
    else
        scaled(n, 1000000000, 'G', out);
}
