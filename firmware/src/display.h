// Status screen on the board's 1.47" LCD. Everything here runs on core 1, so
// drawing can never delay CAN reception or USB on core 0.
#ifndef CARDIAG_DISPLAY_H
#define CARDIAG_DISPLAY_H

#include "bus_stats.h"

// Values core 0 owns and core 1 only reads.
typedef struct {
    const bus_stats_t *stats;
    const volatile uint32_t *queue_dropped; // frames lost because the USB side was too slow
    const volatile uint32_t *rx_overruns;   // frames lost inside the CAN driver
    const volatile bool *usb_connected;
    const volatile bool *tx_enabled; // the host opened the adapter to ask ('O')
    const volatile bool *tx_fault;   // a transmit was abandoned and the adapter went silent
} display_inputs_t;

// Starts the display task on core 1 and returns immediately.
void display_start(const display_inputs_t *inputs);

#endif
