#include "frame_queue.h"

// push_pos and pull_pos count frames ever pushed and popped; they are free to
// wrap around 32 bits because only their difference is used.

void frame_queue_init(frame_queue_t *q) {
    q->push_pos = 0;
    q->pull_pos = 0;
    q->dropped = 0;
}

bool frame_queue_push(frame_queue_t *q, const can_frame_t *frame) {
    uint32_t push_pos = q->push_pos;
    if (push_pos - q->pull_pos >= FRAME_QUEUE_SIZE) {
        q->dropped = q->dropped + 1;
        return false;
    }
    q->frames[push_pos % FRAME_QUEUE_SIZE] = *frame;
    q->push_pos = push_pos + 1; // publish only after the frame is stored
    return true;
}

bool frame_queue_pop(frame_queue_t *q, can_frame_t *out) {
    uint32_t pull_pos = q->pull_pos;
    if (pull_pos == q->push_pos)
        return false;
    *out = q->frames[pull_pos % FRAME_QUEUE_SIZE];
    q->pull_pos = pull_pos + 1;
    return true;
}
