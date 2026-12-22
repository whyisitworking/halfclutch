#include "ui.h"

#include "lvgl.h"

#include "bus_stats.h" // format_count

#define COLOR_BG 0x0B0F14
#define COLOR_PANEL 0x161C24
#define COLOR_TEXT 0xE6EDF3
#define COLOR_MUTED 0x8B98A5
#define COLOR_GOOD 0x3FB950
#define COLOR_IDLE 0xD29922
#define COLOR_BAD 0xF85149
#define COLOR_ASKING 0x58A6FF

static lv_obj_t *mode_label;
static lv_obj_t *status_label;
static lv_obj_t *rate_label;
static lv_obj_t *frames_value;
static lv_obj_t *ids_value;
static lv_obj_t *dropped_value;
static lv_obj_t *overruns_value;
static lv_obj_t *usb_value;

static lv_obj_t *label(lv_obj_t *parent, const lv_font_t *font, uint32_t color, const char *text) {
    lv_obj_t *l = lv_label_create(parent);
    lv_obj_set_style_text_font(l, font, 0);
    lv_obj_set_style_text_color(l, lv_color_hex(color), 0);
    lv_label_set_text(l, text);
    return l;
}

// One "name ........ value" line; returns the value label.
static lv_obj_t *row(lv_obj_t *parent, int32_t y, const char *name) {
    lv_obj_t *n = label(parent, &lv_font_montserrat_14, COLOR_MUTED, name);
    lv_obj_align(n, LV_ALIGN_TOP_LEFT, 0, y);
    lv_obj_t *v = label(parent, &lv_font_montserrat_14, COLOR_TEXT, "0");
    lv_obj_align(v, LV_ALIGN_TOP_RIGHT, 0, y);
    return v;
}

void ui_build(void) {
    lv_obj_t *screen = lv_screen_active();
    lv_obj_set_style_bg_color(screen, lv_color_hex(COLOR_BG), 0);
    lv_obj_set_style_bg_opa(screen, LV_OPA_COVER, 0);
    lv_obj_set_style_pad_all(screen, 10, 0);
    lv_obj_remove_flag(screen, LV_OBJ_FLAG_SCROLLABLE);

    lv_obj_t *title = label(screen, &lv_font_montserrat_20, COLOR_TEXT, "cardiag");
    lv_obj_align(title, LV_ALIGN_TOP_LEFT, 0, 0);

    mode_label = label(screen, &lv_font_montserrat_14, COLOR_MUTED, "LISTEN ONLY");
    lv_obj_align(mode_label, LV_ALIGN_TOP_LEFT, 0, 28);

    status_label = label(screen, &lv_font_montserrat_20, COLOR_IDLE, "NO BUS");
    lv_obj_align(status_label, LV_ALIGN_TOP_LEFT, 0, 62);

    rate_label = label(screen, &lv_font_montserrat_28, COLOR_TEXT, "0");
    lv_obj_align(rate_label, LV_ALIGN_TOP_LEFT, 0, 92);
    lv_obj_t *rate_caption = label(screen, &lv_font_montserrat_14, COLOR_MUTED, "frames / s");
    lv_obj_align(rate_caption, LV_ALIGN_TOP_LEFT, 0, 128);

    lv_obj_t *panel = lv_obj_create(screen);
    lv_obj_set_size(panel, LV_PCT(100), 132);
    lv_obj_align(panel, LV_ALIGN_BOTTOM_MID, 0, 0);
    lv_obj_set_style_bg_color(panel, lv_color_hex(COLOR_PANEL), 0);
    lv_obj_set_style_bg_opa(panel, LV_OPA_COVER, 0);
    lv_obj_set_style_pad_all(panel, 8, 0);
    lv_obj_remove_flag(panel, LV_OBJ_FLAG_SCROLLABLE);

    frames_value = row(panel, 0, "Frames");
    ids_value = row(panel, 23, "IDs seen");
    dropped_value = row(panel, 46, "Dropped");
    overruns_value = row(panel, 69, "Overruns");
    usb_value = row(panel, 92, "USB");
}

static void set_count(lv_obj_t *value_label, uint32_t n, bool bad_if_nonzero) {
    char text[COUNT_TEXT_SIZE];
    format_count(n, text);
    lv_label_set_text(value_label, text);
    uint32_t color = (bad_if_nonzero && n > 0) ? COLOR_BAD : COLOR_TEXT;
    lv_obj_set_style_text_color(value_label, lv_color_hex(color), 0);
}

// Whether the board may transmit. A fault outranks asking: it means the
// board has just gone silent.
static void show_mode(const ui_values_t *v) {
    const char *text = "LISTEN ONLY";
    uint32_t color = COLOR_MUTED;
    if (v->tx_fault) {
        text = "SILENT: TX FAULT";
        color = COLOR_BAD;
    } else if (v->asking) {
        text = "ASKING";
        color = COLOR_ASKING;
    }
    lv_label_set_text(mode_label, text);
    lv_obj_set_style_text_color(mode_label, lv_color_hex(color), 0);
}

void ui_show(const ui_values_t *v) {
    show_mode(v);
    lv_label_set_text(status_label, v->bus_active ? "LISTENING" : "NO BUS");
    lv_obj_set_style_text_color(status_label, lv_color_hex(v->bus_active ? COLOR_GOOD : COLOR_IDLE), 0);

    char text[COUNT_TEXT_SIZE];
    format_count(v->frames_per_second, text);
    lv_label_set_text(rate_label, text);

    set_count(frames_value, v->frames, false);
    set_count(ids_value, v->unique_ids, false);
    set_count(dropped_value, v->dropped, true);
    set_count(overruns_value, v->overruns, true);

    lv_label_set_text(usb_value, v->usb_connected ? "connected" : "no host");
    lv_obj_set_style_text_color(usb_value, lv_color_hex(v->usb_connected ? COLOR_TEXT : COLOR_MUTED), 0);
}
