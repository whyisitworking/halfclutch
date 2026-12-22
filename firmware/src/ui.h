// The status screen itself: layout and how values are shown.
// Depends only on LVGL, so the same code runs on the board (display.c) and in
// the desktop preview (sim/).
#ifndef CARDIAG_UI_H
#define CARDIAG_UI_H

#include <stdbool.h>
#include <stdint.h>

#define UI_WIDTH 172
#define UI_HEIGHT 320

typedef struct {
    bool bus_active;
    uint32_t frames_per_second;
    uint32_t frames;
    uint32_t unique_ids;
    uint32_t dropped;      // frames lost because the USB side was too slow
    uint32_t overruns;     // frames lost inside the CAN driver
    bool usb_connected;
    bool asking;           // transmit enabled: the board may send guarded read requests
    bool tx_fault;         // a transmit was abandoned and the board went silent
} ui_values_t;

// Builds the screen on LVGL's active display. Call once, after lv_init().
void ui_build(void);

void ui_show(const ui_values_t *values);

#endif
