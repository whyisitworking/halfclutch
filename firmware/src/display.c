#include "display.h"

#include "pico/stdlib.h"
#include "pico/multicore.h"
#include "hardware/spi.h"

#include "lvgl.h"
#include "ui.h"
#include "src/drivers/display/st7789/lv_st7789.h" // not pulled in by lvgl.h in 9.2

// On-board ST7789 wiring (docs/CIRCUIT.md, "Pin choice").
#define LCD_SPI spi0
#define LCD_PIN_DC 16
#define LCD_PIN_CS 17
#define LCD_PIN_SCK 18
#define LCD_PIN_MOSI 19
#define LCD_PIN_RST 20
#define LCD_PIN_BACKLIGHT 21
#define LCD_SPI_HZ (40 * 1000 * 1000)

// The panel is 172 pixels wide, centred in the controller's 240-pixel memory.
#define LCD_WIDTH UI_WIDTH
#define LCD_HEIGHT UI_HEIGHT
#define LCD_COLUMN_OFFSET 34

#define UI_REFRESH_MS 200

static display_inputs_t in;

// LVGL needs far more stack than core 1's 2 kB default.
static uint32_t core1_stack[4096];
static uint8_t draw_buffer[LCD_WIDTH * 40 * 2];

static rate_meter_t rate_meter;

static uint32_t now_ms(void) {
    return to_ms_since_boot(get_absolute_time());
}

// ---- ST7789 transport ----------------------------------------------------

static void lcd_write(const uint8_t *cmd, size_t cmd_size, const uint8_t *data, size_t data_size) {
    gpio_put(LCD_PIN_CS, 0);
    gpio_put(LCD_PIN_DC, 0);
    spi_write_blocking(LCD_SPI, cmd, cmd_size);
    if (data_size > 0) {
        gpio_put(LCD_PIN_DC, 1);
        spi_write_blocking(LCD_SPI, data, data_size);
    }
    gpio_put(LCD_PIN_CS, 1);
}

static void lcd_send_cmd(lv_display_t *disp, const uint8_t *cmd, size_t cmd_size,
                         const uint8_t *param, size_t param_size) {
    (void)disp;
    lcd_write(cmd, cmd_size, param, param_size);
}

static void lcd_send_color(lv_display_t *disp, const uint8_t *cmd, size_t cmd_size,
                           uint8_t *param, size_t param_size) {
    // LVGL renders little-endian RGB565; the panel wants the high byte first.
    lv_draw_sw_rgb565_swap(param, (uint32_t)(param_size / 2));
    lcd_write(cmd, cmd_size, param, param_size);
    lv_display_flush_ready(disp);
}

static void lcd_hardware_init(void) {
    spi_init(LCD_SPI, LCD_SPI_HZ);
    gpio_set_function(LCD_PIN_SCK, GPIO_FUNC_SPI);
    gpio_set_function(LCD_PIN_MOSI, GPIO_FUNC_SPI);

    const uint outputs[] = {LCD_PIN_DC, LCD_PIN_CS, LCD_PIN_RST, LCD_PIN_BACKLIGHT};
    for (size_t i = 0; i < count_of(outputs); i++) {
        gpio_init(outputs[i]);
        gpio_set_dir(outputs[i], GPIO_OUT);
    }
    gpio_put(LCD_PIN_CS, 1);
    gpio_put(LCD_PIN_BACKLIGHT, 0); // stay dark until the first frame is drawn

    gpio_put(LCD_PIN_RST, 0);
    sleep_ms(20);
    gpio_put(LCD_PIN_RST, 1);
    sleep_ms(120);
}

// ---- Screen refresh -----------------------------------------------------

static void refresh_screen(lv_timer_t *timer) {
    (void)timer;
    uint32_t now = now_ms();
    uint32_t frames = in.stats->frames;
    const ui_values_t values = {
        .bus_active = bus_stats_active(in.stats, now),
        .frames_per_second = rate_meter_update(&rate_meter, frames, now),
        .frames = frames,
        .unique_ids = in.stats->unique_ids,
        .dropped = *in.queue_dropped,
        .overruns = *in.rx_overruns,
        .usb_connected = *in.usb_connected,
        .asking = *in.tx_enabled,
        .tx_fault = *in.tx_fault,
    };
    ui_show(&values);
}

// ---- Core 1 --------------------------------------------------------------

static void display_task(void) {
    lcd_hardware_init();

    lv_init();
    lv_tick_set_cb(now_ms);

    lv_display_t *disp = lv_st7789_create(LCD_WIDTH, LCD_HEIGHT, LV_LCD_FLAG_NONE,
                                          lcd_send_cmd, lcd_send_color);
    lv_st7789_set_gap(disp, LCD_COLUMN_OFFSET, 0);
    // Upside down relative to the panel's native direction, to suit how the board
    // sits on the perfboard. The 34-column gap is the same on both sides.
    lv_display_set_rotation(disp, LV_DISPLAY_ROTATION_180);
    lv_st7789_set_invert(disp, true); // IPS panels of this type show inverted colours otherwise
    lv_display_set_buffers(disp, draw_buffer, NULL, sizeof draw_buffer,
                           LV_DISPLAY_RENDER_MODE_PARTIAL);

    rate_meter_init(&rate_meter);
    ui_build();
    lv_timer_create(refresh_screen, UI_REFRESH_MS, NULL);

    lv_timer_handler(); // draw the first frame before the backlight comes on
    gpio_put(LCD_PIN_BACKLIGHT, 1);

    for (;;) {
        uint32_t wait_ms = lv_timer_handler();
        sleep_ms(wait_ms < 20 ? wait_ms : 20);
    }
}

void display_start(const display_inputs_t *inputs) {
    in = *inputs;
    multicore_launch_core1_with_stack(display_task, core1_stack, sizeof core1_stack);
}
