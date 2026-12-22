// Bench diagnostics, only in the bench image (cardiag-bench.uf2, D60).
// 'D' and 'H' drive the CAN transmit pin directly, outside can2040 and the
// read-only guard, so this image must never be plugged into a car. The car's
// image (cardiag.uf2) is built without this file and answers these letters
// with BEL. The bench image also answers 'N' with NCDB1 instead of NCDG1, so
// the app does not take it for a car adapter.
#ifndef CARDIAG_BENCH_H
#define CARDIAG_BENCH_H

#include <stdbool.h>
#include <stdint.h>

#include "bus_stats.h"
#include "can2040.h"

typedef struct {
    struct can2040 *bus;
    bool tx_enabled;            // can2040 owns the transmit pin
    const bus_stats_t *bus_stats; // when the bus last carried a frame
    uint32_t now_ms;
} bench_state_t;

// True for the letters this file answers: D, H, E.
bool bench_is_command(char c);

// Runs one bench command and prints its answer. False when refused (the
// caller answers BEL): D and H are refused while transmit is enabled, in the
// first 2 s after power-up, and within 2 s of the last frame on the bus.
bool bench_command(const bench_state_t *s, char c);

// Call when a transmit is abandoned, before going silent: samples the
// transmit pin for 10 ms and keeps the driver's counters, for 'E'.
void bench_on_tx_fault(struct can2040 *bus);

#endif
