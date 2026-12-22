// What the status screen shows about the bus.
//
// Core 0 calls bus_stats_on_frame() for every received frame. Core 1 (the
// display) only reads the volatile 32-bit fields, which is safe without a lock.
#ifndef CARDIAG_BUS_STATS_H
#define CARDIAG_BUS_STATS_H

#include "can_frame.h"

// The bus counts as active if a frame arrived this recently.
#define BUS_ACTIVE_WINDOW_MS 500

// The bus counts as steady once frames have kept arriving, with no gap longer
// than BUS_STEADY_GAP_MS, for BUS_STEADY_MS. Until then the board refuses 'O'
// (M0): in that time it learns which ids the car uses (D46).
#define BUS_STEADY_MS 3000
#define BUS_STEADY_GAP_MS 1000

typedef struct {
    volatile uint32_t frames;        // every frame received
    volatile uint32_t unique_ids;    // distinct 11-bit ids seen
    volatile uint32_t last_frame_ms;
    uint32_t run_start_ms;           // first frame of the current gap-free run; core 0 only
    uint32_t seen_ids[2048 / 32];    // written by core 0 only
} bus_stats_t;

void bus_stats_init(bus_stats_t *s);
void bus_stats_on_frame(bus_stats_t *s, const can_frame_t *frame, uint32_t now_ms);
bool bus_stats_active(const bus_stats_t *s, uint32_t now_ms);
// True once the first frame of the current run is at least BUS_STEADY_MS old
// and the latest is at most BUS_STEADY_GAP_MS old. A gap longer than that
// starts a new run.
bool bus_stats_steady(const bus_stats_t *s, uint32_t now_ms);

// Turns a running total into a per-second rate, refreshed once a second.
typedef struct {
    uint32_t last_count;
    uint32_t last_ms;
    uint32_t rate;
    bool primed;
} rate_meter_t;

void rate_meter_init(rate_meter_t *m);
uint32_t rate_meter_update(rate_meter_t *m, uint32_t count, uint32_t now_ms);

// Writes a count in at most 5 characters plus NUL: "0", "9999", "12.3k", "4.5M".
#define COUNT_TEXT_SIZE 8
void format_count(uint32_t n, char out[COUNT_TEXT_SIZE]);

#endif
