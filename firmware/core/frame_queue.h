// Fixed-size queue from the CAN interrupt handler (one producer) to the main
// loop (one consumer). Frames that arrive while it is full are counted, not
// silently lost.
#ifndef CARDIAG_FRAME_QUEUE_H
#define CARDIAG_FRAME_QUEUE_H

#include "can_frame.h"

#define FRAME_QUEUE_SIZE 512 // must be a power of two

typedef struct {
    volatile uint32_t push_pos;
    volatile uint32_t pull_pos;
    volatile uint32_t dropped;
    can_frame_t frames[FRAME_QUEUE_SIZE];
} frame_queue_t;

void frame_queue_init(frame_queue_t *q);
bool frame_queue_push(frame_queue_t *q, const can_frame_t *frame); // false if full
bool frame_queue_pop(frame_queue_t *q, can_frame_t *out);          // false if empty

#endif
