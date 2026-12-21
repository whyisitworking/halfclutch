// CAN to USB bridge with guarded, read-only requests
// (docs/DECISIONS.md D10, D12, D22).
//
// The adapter starts silent and returns to silence whenever it can:
//  1. CAN_TX_GPIO is driven high (recessive) as the first act of main().
//  2. can2040 starts with no transmit pin: it neither transmits nor
//     acknowledges. This is the state after power-up, after 'L' or 'C',
//     when the USB host goes away, and after a transmit fault.
//  3. Only the host command 'O' hands the pin to can2040.
//  4. The only frames ever passed to can2040_transmit() are a host request
//     that passed the read-only guard in slcan.c, and one ISO-TP flow-control
//     frame per multi-frame reply to such a request (tester.c), which passes
//     the same guard again here.
//  5. A frame that has not gone out within TX_GIVE_UP_MS makes the adapter
//     go silent and report a fault, instead of retrying on the car's bus.
// Before main() runs, the external pull-up on the transceiver's CTX input
// keeps the line recessive (docs/CIRCUIT.md).
//
// Received frames, and our own once sent, go to the USB serial port as SLCAN lines.

#include <stdio.h>

#include "pico/stdlib.h"
#include "pico/stdio_usb.h"
#include "hardware/clocks.h"
#include "hardware/irq.h"
#include "hardware/sync.h"

#include "bus_stats.h"
#include "can2040.h"
#include "display.h"
#include "frame_queue.h"
#include "guard.h"
#include "heard.h"
#include "slcan.h"
#include "tester.h"

#define CAN_BITRATE 500000
#define CAN_TX_DISABLED (-1)
#define TX_GIVE_UP_MS 100

static struct can2040 cbus;
static frame_queue_t rx_queue;
static volatile uint32_t rx_overruns; // frames can2040 itself had to discard
static volatile bool usb_connected;
static bus_stats_t bus_stats;

static bool can_running;
static volatile bool tx_enabled;        // can2040 owns the transmit pin
// Ids the car uses, and the pending reply id of our last request (D46,
// Ruling Y). Writers: the interrupt (heard_mark on every received frame,
// heard_follow_tester after the tester sees it) and send_guarded (heard_expire
// and heard_on_sent when a request is queued), which runs in the main loop and
// in the interrupt. Main-loop writes and the guard check that precedes them
// run with interrupts off, so a read-modify-write is never torn. The invariant:
// every reply id has its own pending entry. Once a request to X is accepted,
// X+8 is refused until X's reply is over or X's own deadline passes, whatever
// other requests follow, even ones pipelined in one USB read. Heard bits are
// only ever set.
static heard_t heard;
static tester_t tester;                 // touched only in the interrupt
static uint32_t tx_started_main;        // frames queued from the main loop
static volatile uint32_t tx_started_irq; // flow-control frames queued in the interrupt
static volatile uint32_t tx_finished;   // frames can2040 reports as sent
static bool tx_fault;                   // a transmit was abandoned; reported by 'F'
static uint32_t last_frame_ms;          // when the bus last carried a frame
static bool any_frame;
static struct can2040_stats fault_stats; // driver counters at the last transmit fault
static uint32_t pin_samples, pin_low_samples; // diagnostic: GP1 read back while a frame was pending

static uint32_t now_ms(void) {
    return to_ms_since_boot(get_absolute_time());
}

// The one place a frame is handed to the CAN driver.
static bool send_guarded(const can_frame_t *frame) {
    if (!tx_enabled || frame->extended || frame->remote)
        return false;
    // Check the guard and make the reply id (id + 8) pending as one step,
    // before the frame is queued: a later request to that id is then refused
    // at once, until the reply is over or its deadline passes.
    uint32_t now = now_ms();
    uint32_t irq_state = save_and_disable_interrupts();
    heard_expire(&heard, now);
    bool allowed = guard_tx_frame_allowed(&heard, frame->id, frame->data, frame->dlc);
    if (allowed)
        heard_on_sent(&heard, frame, now);
    restore_interrupts(irq_state);
    if (!allowed)
        return false;
    struct can2040_msg msg = {.id = frame->id, .dlc = frame->dlc};
    for (int i = 0; i < 8; i++)
        msg.data[i] = frame->data[i];
    return can2040_transmit(&cbus, &msg) == 0;
}

// Called by can2040 from the PIO interrupt.
static void on_can_event(struct can2040 *cd, uint32_t notify, struct can2040_msg *msg) {
    (void)cd;
    if (notify == CAN2040_NOTIFY_ERROR) {
        rx_overruns = rx_overruns + 1;
        return;
    }
    if (notify != CAN2040_NOTIFY_RX && notify != CAN2040_NOTIFY_TX)
        return;

    can_frame_t frame;
    frame.extended = (msg->id & CAN2040_ID_EFF) != 0;
    frame.remote = (msg->id & CAN2040_ID_RTR) != 0;
    frame.id = msg->id & (frame.extended ? 0x1FFFFFFF : 0x7FF);
    frame.dlc = (uint8_t)(msg->dlc > 8 ? 8 : msg->dlc);
    for (int i = 0; i < 8; i++)
        frame.data[i] = msg->data[i];
    frame_queue_push(&rx_queue, &frame); // counts the frame as dropped if full

    if (notify == CAN2040_NOTIFY_TX) {
        tx_finished = tx_finished + 1;
        tester_on_sent(&tester, &frame, now_ms());
        return;
    }
    if (!frame.extended) // a 29-bit id is not an 11-bit one
        heard_mark(&heard, frame.id); // received frames only, never our own
    // Flow control is sent from here, not the main loop: the ECU allows only
    // a short time for it.
    can_frame_t fc;
    bool was_armed = tester.armed;
    bool answer = tester_on_received(&tester, &frame, now_ms(), &fc);
    heard_follow_tester(&heard, &tester, was_armed);
    if (tx_enabled && answer && send_guarded(&fc))
        tx_started_irq = tx_started_irq + 1;
}

// Parks the transmit line in its idle (recessive) state. The pull-up goes on
// and the output is set high before the pin is switched to plain GPIO, so the
// line never dips low on the way, whether it comes from reset or from the PIO.
static void tx_pin_hold_recessive(void) {
    gpio_pull_up(CAN_TX_GPIO);
    gpio_put(CAN_TX_GPIO, 1);
    gpio_set_dir(CAN_TX_GPIO, GPIO_OUT);
    gpio_set_function(CAN_TX_GPIO, GPIO_FUNC_SIO);
}

static void pio_irq_handler(void) {
    can2040_pio_irq_handler(&cbus);
}

// (Re)starts the CAN driver, silent unless transmit is true. Restarting from
// scratch also empties the driver's transmit queue, so nothing queued before
// can go out later.
static void can_start(bool transmit) {
    irq_set_enabled(PIO0_IRQ_0, false);
    if (can_running)
        can2040_stop(&cbus);
    tx_pin_hold_recessive();
    tx_enabled = transmit;
    tester_init(&tester);
    tx_started_main = 0;
    tx_started_irq = 0;
    tx_finished = 0;
    can2040_setup(&cbus, 0);
    can2040_callback_config(&cbus, on_can_event);
    can2040_start(&cbus, clock_get_hz(clk_sys), CAN_BITRATE, CAN_RX_GPIO,
                  transmit ? CAN_TX_GPIO : CAN_TX_DISABLED);
    can_running = true;
    irq_set_enabled(PIO0_IRQ_0, true);
}

static void go_silent(slcan_state_t *state) {
    state->tx_enabled = false;
    if (tx_enabled)
        can_start(false);
}

// Gives up on a frame that will not go out, e.g. because nothing on the bus
// acknowledges it, so the adapter cannot keep retrying on the car's bus.
static void watch_transmit(slcan_state_t *state) {
    static bool waiting;
    static uint32_t waiting_since;
    int32_t outstanding = (int32_t)(tx_started_main + tx_started_irq - tx_finished);
    if (!tx_enabled || outstanding <= 0) {
        waiting = false;
        return;
    }
    uint32_t now = now_ms();
    if (!waiting) {
        waiting = true;
        waiting_since = now;
    } else if (now - waiting_since > TX_GIVE_UP_MS) {
        waiting = false;
        tx_fault = true;
        // Diagnostic for 'E': does the pin itself go low while the driver tries to send?
        absolute_time_t until = make_timeout_time_ms(10);
        pin_samples = pin_low_samples = 0;
        while (!time_reached(until)) {
            pin_samples++;
            if (!gpio_get(CAN_TX_GPIO))
                pin_low_samples++;
        }
        can2040_get_statistics(&cbus, &fault_stats);
        go_silent(state);
    }
}

static void usb_write(const char *bytes, size_t len) {
    for (size_t i = 0; i < len; i++)
        putchar_raw(bytes[i]);
}

// Reads host commands a byte at a time; a command ends with a carriage return.
static void poll_host_commands(slcan_state_t *state) {
    static char line[SLCAN_MAX_LINE];
    static size_t line_len;
    static bool line_too_long;
    static uint32_t dropped_reported;

    for (;;) {
        int c = getchar_timeout_us(0);
        if (c == PICO_ERROR_TIMEOUT)
            return;
        if (c != '\r' && c != '\n') {
            if (line_len < sizeof line)
                line[line_len++] = (char)c;
            else
                line_too_long = true;
            continue;
        }

        char reply[SLCAN_MAX_LINE];
        size_t reply_len;
        if (line_too_long) {
            reply[0] = SLCAN_BELL;
            reply_len = 1;
        } else if (line_len == 1 && line[0] == 'D') {
            // Bench self-test of the transmit path: pull the bus dominant for
            // 20 us, five times, and watch the receive pin follow. Refused
            // unless the bus has been silent for 2 s, i.e. not on a live car.
            uint32_t now = now_ms();
            if (tx_enabled || now < 2000 || (any_frame && now - last_frame_ms < 2000)) {
                reply[0] = SLCAN_BELL;
                reply_len = 1;
            } else {
                int idle = gpio_get(CAN_RX_GPIO);
                uint32_t echoed = 0, fall_us = 0, rise_us = 0;
                for (int i = 0; i < 5; i++) {
                    bool fell = false, rose = false;
                    uint32_t irq = save_and_disable_interrupts();
                    uint64_t t0 = time_us_64();
                    gpio_put(CAN_TX_GPIO, 0);
                    while (time_us_64() - t0 < 20) {
                        if (!fell && !gpio_get(CAN_RX_GPIO)) {
                            fell = true;
                            uint32_t d = (uint32_t)(time_us_64() - t0);
                            if (d > fall_us) fall_us = d;
                        }
                    }
                    gpio_put(CAN_TX_GPIO, 1);
                    t0 = time_us_64();
                    while (time_us_64() - t0 < 2000) {
                        if (gpio_get(CAN_RX_GPIO)) {
                            rose = true;
                            uint32_t d = (uint32_t)(time_us_64() - t0);
                            if (d > rise_us) rise_us = d;
                            break;
                        }
                    }
                    restore_interrupts(irq);
                    if (fell && rose)
                        echoed++;
                    sleep_ms(2);
                }
                printf("Didle=%d echoed=%lu/5 fall_us=%lu rise_us=%lu\r", idle,
                       (unsigned long)echoed, (unsigned long)fall_us, (unsigned long)rise_us);
                reply_len = 0;
            }
        } else if (line_len == 1 && line[0] == 'H') {
            // Bench test for a multimeter: hold the bus dominant for 2 s so the
            // CAN-H / CAN-L voltages can be measured. Same silent-bus rule as 'D'.
            uint32_t now = now_ms();
            if (tx_enabled || now < 2000 || (any_frame && now - last_frame_ms < 2000)) {
                reply[0] = SLCAN_BELL;
                reply_len = 1;
            } else {
                gpio_put(CAN_TX_GPIO, 0);
                sleep_ms(5);
                int pin = gpio_get(CAN_TX_GPIO), rx = gpio_get(CAN_RX_GPIO);
                sleep_ms(2000);
                gpio_put(CAN_TX_GPIO, 1);
                printf("Hheld_ms=2005 tx_pin=%d rx_pin=%d\r", pin, rx);
                reply_len = 0;
            }
        } else if (line_len == 1 && line[0] == 'E') {
            // Diagnostic: driver counters now, and as they were at the last transmit fault.
            struct can2040_stats now;
            can2040_get_statistics(&cbus, &now);
            printf("Epin=%lu/%lu rx=%lu tx=%lu try=%lu err=%lu | fault rx=%lu tx=%lu try=%lu err=%lu\r",
                   (unsigned long)pin_low_samples, (unsigned long)pin_samples,
                   (unsigned long)now.rx_total, (unsigned long)now.tx_total,
                   (unsigned long)now.tx_attempt, (unsigned long)now.parse_error,
                   (unsigned long)fault_stats.rx_total, (unsigned long)fault_stats.tx_total,
                   (unsigned long)fault_stats.tx_attempt, (unsigned long)fault_stats.parse_error);
            reply_len = 0;
        } else {
            uint32_t dropped = rx_queue.dropped;
            uint8_t status = 0;
            if (dropped != dropped_reported)
                status |= SLCAN_STATUS_RX_OVERFLOW;
            if (tx_fault)
                status |= SLCAN_STATUS_TX_FAULT;
            slcan_request_t req;
            uint32_t irq_state = save_and_disable_interrupts();
            heard_expire(&heard, now_ms()); // so a stale pending id is not refused
            restore_interrupts(irq_state);
            reply_len = slcan_handle_command(state, line, line_len, status, reply, &req);
            if (line_len > 0 && line[0] == 'F') {
                dropped_reported = dropped;
                tx_fault = false;
            }
            switch (req.what) {
            case SLCAN_DO_NORMAL:
                if (!tx_enabled)
                    can_start(true);
                break;
            case SLCAN_DO_LISTEN:
                go_silent(state);
                break;
            case SLCAN_DO_TRANSMIT:
                if (send_guarded(&req.frame)) {
                    tx_started_main++;
                } else {
                    reply[0] = SLCAN_BELL;
                    reply_len = 1;
                }
                break;
            case SLCAN_DO_NOTHING:
                break;
            }
        }
        usb_write(reply, reply_len);
        line_len = 0;
        line_too_long = false;
    }
}

int main(void) {
    tx_pin_hold_recessive(); // before anything else
    stdio_init_all();
    stdio_set_translate_crlf(&stdio_usb, false); // SLCAN lines end in a bare '\r'

    slcan_state_t state;
    heard_init(&heard);
    slcan_init(&state, &heard);
    frame_queue_init(&rx_queue);
    bus_stats_init(&bus_stats);

    // The screen runs on core 1; CAN and USB stay on this core.
    const display_inputs_t display_inputs = {
        .stats = &bus_stats,
        .queue_dropped = &rx_queue.dropped,
        .rx_overruns = &rx_overruns,
        .usb_connected = &usb_connected,
    };
    display_start(&display_inputs);

    irq_set_exclusive_handler(PIO0_IRQ_0, pio_irq_handler);
    irq_set_priority(PIO0_IRQ_0, 1);
    can_start(false);

    for (;;) {
        poll_host_commands(&state);
        usb_connected = stdio_usb_connected();
        if (!usb_connected)
            go_silent(&state); // nobody is asking, so nothing should be sent
        watch_transmit(&state);

        can_frame_t frame;
        while (frame_queue_pop(&rx_queue, &frame)) {
            bus_stats_on_frame(&bus_stats, &frame, now_ms());
            last_frame_ms = now_ms();
            any_frame = true;
            // Frames are drained even when nobody is listening, so the queue
            // holds fresh traffic when a host connects.
            if (!state.streaming || !usb_connected)
                continue;
            char line[SLCAN_MAX_LINE];
            size_t len = slcan_format_frame(&frame, line);
            usb_write(line, len);
        }
        stdio_flush();
    }
}
