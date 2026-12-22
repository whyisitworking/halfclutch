// Live desktop window for the status screen.
//
// Runs the board's screen code (src/ui.c) and its statistics code
// (core/bus_stats.c) against a pretend CAN bus, in an SDL window at 3x size.
//
// Keys:  B  bus on/off      U  USB host on/off
//        D  drop some frames    O  driver overrun    R  reset counters
//        A  asking on/off       F  transmit fault on/off
//
// Usage: ui_live [--exit-after-ms N]   (the option is for automated checks)

#include <stdio.h>
#include <stdlib.h>
#include <string.h>

#include <SDL2/SDL.h>

#include "lvgl.h"
#include "src/drivers/sdl/lv_sdl_window.h"
#include "src/drivers/sdl/lv_sdl_keyboard.h"

#include "bus_stats.h"
#include "ui.h"

#define ZOOM 3
#define REFRESH_MS 200 // same as the board (display.c)

// A handful of ids the Verna is expected to broadcast (docs/DECISIONS.md D7),
// padded out so "IDs seen" looks like a real bus.
static const uint32_t FAKE_IDS[] = {
    0x316, 0x329, 0x43F, 0x440, 0x4B0, 0x4F0, 0x545, 0x18F, 0x260, 0x2A0, 0x2B0, 0x350,
    0x370, 0x381, 0x386, 0x387, 0x394, 0x436, 0x50C, 0x520, 0x553, 0x593, 0x5A0, 0x690,
};
#define FAKE_ID_COUNT (sizeof FAKE_IDS / sizeof FAKE_IDS[0])

static bus_stats_t stats;
static rate_meter_t rate_meter;
static bool bus_on = true;
static bool usb_on = true;
static bool asking, tx_fault;
static uint32_t dropped;
static uint32_t overruns;
static uint32_t last_feed_ms;
static uint32_t next_id;

static uint32_t now_ms(void) {
    return SDL_GetTicks();
}

// Pretends frames arrived since the last call: about 1,500 a second, wobbling.
static void feed_fake_bus(uint32_t now) {
    uint32_t elapsed = now - last_feed_ms;
    last_feed_ms = now;
    if (!bus_on)
        return;
    uint32_t per_second = 1400 + (uint32_t)(rand() % 200);
    uint32_t count = per_second * elapsed / 1000;
    for (uint32_t i = 0; i < count; i++) {
        can_frame_t frame = {.id = FAKE_IDS[next_id++ % FAKE_ID_COUNT], .dlc = 8};
        bus_stats_on_frame(&stats, &frame, now);
    }
}

static void refresh(lv_timer_t *timer) {
    (void)timer;
    uint32_t now = now_ms();
    feed_fake_bus(now);
    uint32_t frames = stats.frames;
    const ui_values_t values = {
        .bus_active = bus_stats_active(&stats, now),
        .frames_per_second = rate_meter_update(&rate_meter, frames, now),
        .frames = frames,
        .unique_ids = stats.unique_ids,
        .dropped = dropped,
        .overruns = overruns,
        .usb_connected = usb_on,
        .asking = asking,
        .tx_fault = tx_fault,
    };
    ui_show(&values);
}

static void on_key(lv_event_t *e) {
    switch (lv_event_get_key(e)) {
    case 'b': case 'B': bus_on = !bus_on; break;
    case 'u': case 'U': usb_on = !usb_on; break;
    case 'a': case 'A': asking = !asking; tx_fault = false; break;
    case 'f': case 'F': tx_fault = !tx_fault; asking = false; break;
    case 'd': case 'D': dropped += 37; break;
    case 'o': case 'O': overruns += 1; break;
    case 'r': case 'R':
        bus_stats_init(&stats);
        rate_meter_init(&rate_meter);
        dropped = overruns = 0;
        break;
    default: break;
    }
}

int main(int argc, char **argv) {
    uint32_t exit_after_ms = 0;
    if (argc == 3 && strcmp(argv[1], "--exit-after-ms") == 0)
        exit_after_ms = (uint32_t)strtoul(argv[2], NULL, 10);

    lv_init();
    lv_tick_set_cb(now_ms);

    lv_display_t *disp = lv_sdl_window_create(UI_WIDTH, UI_HEIGHT);
    lv_sdl_window_set_zoom(disp, ZOOM);
    lv_sdl_window_set_title(disp, "cardiag screen  (B bus, U usb, D drop, O overrun, R reset)");

    bus_stats_init(&stats);
    rate_meter_init(&rate_meter);
    ui_build();

    // Route keyboard keys to the screen.
    lv_group_t *group = lv_group_create();
    lv_group_add_obj(group, lv_screen_active());
    lv_indev_set_group(lv_sdl_keyboard_create(), group);
    lv_obj_add_event_cb(lv_screen_active(), on_key, LV_EVENT_KEY, NULL);

    last_feed_ms = now_ms();
    lv_timer_create(refresh, REFRESH_MS, NULL);

    for (;;) {
        uint32_t wait_ms = lv_timer_handler();
        SDL_Delay(wait_ms < 10 ? wait_ms : 10);
        if (exit_after_ms && now_ms() >= exit_after_ms) {
            printf("frames=%u ids=%u\n", (unsigned)stats.frames, (unsigned)stats.unique_ids);
            return 0;
        }
    }
}
