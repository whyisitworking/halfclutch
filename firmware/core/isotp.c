#include "isotp.h"

#include <string.h>

int isotp_build_single(const uint8_t *payload, size_t len, uint8_t out[8]) {
    if (payload == NULL || len == 0 || len > 7)
        return -1;
    memset(out, ISOTP_PAD_BYTE, 8);
    out[0] = (uint8_t)len;
    memcpy(out + 1, payload, len);
    return 0;
}

void isotp_build_flow_control(uint8_t out[8]) {
    memset(out, ISOTP_PAD_BYTE, 8);
    out[0] = 0x30; // continue to send
    out[1] = 0x00; // no block limit
    out[2] = 0x00; // no minimum gap
}

void isotp_rx_init(isotp_rx_t *rx) {
    rx->len = 0;
    rx->expected = 0;
    rx->next_sn = 0;
    rx->active = false;
    rx->last_ms = 0;
    rx->error = ISOTP_ERR_NONE;
}

static isotp_result_t fail(isotp_rx_t *rx, isotp_error_t error) {
    rx->active = false;
    rx->error = error;
    return ISOTP_ERROR;
}

static isotp_result_t on_single(isotp_rx_t *rx, const uint8_t *data, uint8_t dlc) {
    uint8_t len = data[0] & 0x0F;
    rx->active = false; // a new message replaces one in progress
    if (len == 0 || len > 7 || len > dlc - 1)
        return fail(rx, ISOTP_ERR_BAD_LENGTH);
    memcpy(rx->buf, data + 1, len);
    rx->len = len;
    return ISOTP_COMPLETE;
}

static isotp_result_t on_first(isotp_rx_t *rx, const uint8_t *data, uint8_t dlc, uint32_t now_ms) {
    rx->active = false;
    if (dlc < 8)
        return fail(rx, ISOTP_ERR_BAD_LENGTH);
    uint16_t total = (uint16_t)(((data[0] & 0x0F) << 8) | data[1]);
    if (total < 8) // would have fitted a single frame; 0 is the unsupported 32-bit length form
        return fail(rx, ISOTP_ERR_BAD_LENGTH);
    memcpy(rx->buf, data + 2, 6);
    rx->len = 6;
    rx->expected = total;
    rx->next_sn = 1;
    rx->last_ms = now_ms;
    rx->active = true;
    return ISOTP_NEED_FC;
}

static isotp_result_t on_consecutive(isotp_rx_t *rx, const uint8_t *data, uint8_t dlc, uint32_t now_ms) {
    if (!rx->active)
        return fail(rx, ISOTP_ERR_UNEXPECTED_CF);
    if ((uint32_t)(now_ms - rx->last_ms) > ISOTP_FRAME_TIMEOUT_MS)
        return fail(rx, ISOTP_ERR_TIMEOUT);
    if ((data[0] & 0x0F) != rx->next_sn)
        return fail(rx, ISOTP_ERR_SEQUENCE);

    uint16_t remaining = (uint16_t)(rx->expected - rx->len);
    uint16_t want = remaining > 7 ? 7 : remaining;
    if (dlc - 1 < want)
        return fail(rx, ISOTP_ERR_BAD_LENGTH);

    memcpy(rx->buf + rx->len, data + 1, want);
    rx->len = (uint16_t)(rx->len + want);
    rx->next_sn = (uint8_t)((rx->next_sn + 1) & 0x0F);
    rx->last_ms = now_ms;
    if (rx->len < rx->expected)
        return ISOTP_NONE;
    rx->active = false;
    return ISOTP_COMPLETE;
}

isotp_result_t isotp_rx_feed(isotp_rx_t *rx, const uint8_t *data, uint8_t dlc, uint32_t now_ms) {
    if (data == NULL || dlc == 0 || dlc > 8)
        return fail(rx, ISOTP_ERR_BAD_LENGTH);

    switch (data[0] & 0xF0) {
    case 0x00: return on_single(rx, data, dlc);
    case 0x10: return on_first(rx, data, dlc, now_ms);
    case 0x20: return on_consecutive(rx, data, dlc, now_ms);
    case 0x30: return ISOTP_NONE; // flow control is only ever sent by us
    default:   return fail(rx, ISOTP_ERR_BAD_PCI);
    }
}
