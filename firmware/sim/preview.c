// Desktop preview of the status screen.
//
// Runs the same LVGL screen code as the board (src/ui.c, src/lv_conf.h), draws
// it into memory instead of the LCD, and saves one image per scenario.
//
// Usage: ui_preview <output directory>

#include <stdio.h>
#include <stdlib.h>
#include <string.h>

#include "lvgl.h"
#include "ui.h"

#define SCALE 3 // each LCD pixel becomes a 3x3 block, so the image is easy to see

static uint16_t framebuffer[UI_WIDTH * UI_HEIGHT];
static uint8_t draw_buffer[UI_WIDTH * 40 * 2];
static uint32_t fake_time_ms;

static uint32_t tick(void) {
    return fake_time_ms;
}

static void flush(lv_display_t *disp, const lv_area_t *area, uint8_t *px_map) {
    const uint16_t *src = (const uint16_t *)(void *)px_map;
    int32_t w = lv_area_get_width(area);
    for (int32_t y = area->y1; y <= area->y2; y++, src += w)
        memcpy(&framebuffer[y * UI_WIDTH + area->x1], src, (size_t)w * sizeof *src);
    lv_display_flush_ready(disp);
}

static void render(void) {
    for (int i = 0; i < 5; i++) {
        fake_time_ms += 50;
        lv_timer_handler();
    }
    lv_refr_now(NULL);
}

static void put_le(FILE *f, uint32_t value, int bytes) {
    for (int i = 0; i < bytes; i++)
        fputc((int)((value >> (8 * i)) & 0xFF), f);
}

// 24-bit BMP, bottom row first.
static int save_bmp(const char *path) {
    const uint32_t w = UI_WIDTH * SCALE, h = UI_HEIGHT * SCALE;
    const uint32_t row_bytes = (w * 3 + 3) & ~3u;
    FILE *f = fopen(path, "wb");
    if (!f)
        return -1;

    fputc('B', f); fputc('M', f);
    put_le(f, 54 + row_bytes * h, 4);
    put_le(f, 0, 4);
    put_le(f, 54, 4);
    put_le(f, 40, 4);
    put_le(f, w, 4);
    put_le(f, h, 4);
    put_le(f, 1, 2);
    put_le(f, 24, 2);
    put_le(f, 0, 4);
    put_le(f, row_bytes * h, 4);
    put_le(f, 2835, 4);
    put_le(f, 2835, 4);
    put_le(f, 0, 4);
    put_le(f, 0, 4);

    for (uint32_t y = h; y-- > 0;) {
        uint32_t written = 0;
        for (uint32_t x = 0; x < w; x++) {
            uint16_t p = framebuffer[(y / SCALE) * UI_WIDTH + x / SCALE];
            uint32_t r = (p >> 11) & 0x1F, g = (p >> 5) & 0x3F, b = p & 0x1F;
            fputc((int)((b << 3) | (b >> 2)), f);
            fputc((int)((g << 2) | (g >> 4)), f);
            fputc((int)((r << 3) | (r >> 2)), f);
            written += 3;
        }
        for (; written < row_bytes; written++)
            fputc(0, f);
    }
    return fclose(f);
}

typedef struct {
    const char *name;
    ui_values_t values;
} scenario_t;

static const scenario_t scenarios[] = {
    {"1-no-bus", {.bus_active = false}},
    {"2-listening", {.bus_active = true, .frames_per_second = 1480, .frames = 128450,
                     .unique_ids = 42, .usb_connected = true}},
    {"3-losing-frames", {.bus_active = true, .frames_per_second = 1912, .frames = 4567890,
                         .unique_ids = 57, .dropped = 37, .overruns = 2, .usb_connected = true}},
    {"4-no-usb-host", {.bus_active = true, .frames_per_second = 1480, .frames = 9999,
                       .unique_ids = 42, .usb_connected = false}},
    {"5-asking", {.bus_active = true, .frames_per_second = 1495, .frames = 212340,
                  .unique_ids = 44, .usb_connected = true, .asking = true}},
    {"6-tx-fault", {.bus_active = true, .frames_per_second = 1480, .frames = 215002,
                    .unique_ids = 44, .usb_connected = true, .tx_fault = true}},
};

int main(int argc, char **argv) {
    if (argc != 2) {
        fprintf(stderr, "usage: %s <output directory>\n", argv[0]);
        return 2;
    }

    lv_init();
    lv_tick_set_cb(tick);
    lv_display_t *disp = lv_display_create(UI_WIDTH, UI_HEIGHT);
    lv_display_set_flush_cb(disp, flush);
    lv_display_set_buffers(disp, draw_buffer, NULL, sizeof draw_buffer, LV_DISPLAY_RENDER_MODE_PARTIAL);

    ui_build();

    for (size_t i = 0; i < sizeof scenarios / sizeof scenarios[0]; i++) {
        ui_show(&scenarios[i].values);
        render();

        char path[1024];
        snprintf(path, sizeof path, "%s/%s.bmp", argv[1], scenarios[i].name);
        if (save_bmp(path) != 0) {
            fprintf(stderr, "could not write %s\n", path);
            return 1;
        }
        printf("%s\n", path);
    }
    return 0;
}
