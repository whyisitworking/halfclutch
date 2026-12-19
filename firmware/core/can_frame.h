#ifndef CARDIAG_CAN_FRAME_H
#define CARDIAG_CAN_FRAME_H

#include <stdbool.h>
#include <stdint.h>

typedef struct {
    uint32_t id;      // 11-bit, or 29-bit when extended is set
    bool extended;
    bool remote;      // remote-transmission request: no data bytes
    uint8_t dlc;      // 0-8
    uint8_t data[8];
} can_frame_t;

#endif
