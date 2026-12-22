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
//     the same guard again here. 'O' is refused until the bus has been heard
//     steadily for 3 s (bus_stats_steady), so the heard set is filled first.
//  5. A frame that has not gone out within TX_GIVE_UP_MS makes the adapter
//     go silent and report a fault, instead of retrying on the car's bus.
// Before main() runs, the external pull-up on the transceiver's CTX input
// keeps the line recessive (docs/CIRCUIT.md).
//
// Received frames, and our own once sent, go to the USB serial port as SLCAN lines.
//
// This is the car's image. The bench image (cardiag-bench, CARDIAG_BENCH) adds
// the bench commands of bench.c, which drive the transmit pin directly; it is
// never plugged into a car (D60).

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
#ifdef CARDIAG_BENCH
#include "bench.h"
#endif

#define CAN_BITRATE 500000
#define CAN_TX_DISABLED (-1)
#define TX_GIVE_UP_MS 100
#define TX_DRAIN_MS 5

static struct can2040 cbus;
static frame_queue_t rx_queue;
static volatile uint32_t rx_overruns; // frames can2040 itself had to discard
static volatile bool usb_connected;
static bus_stats_t bus_stats;

static bool can_running;
static volatile bool tx_enabled;        // can2040 owns the transmit pin; shown on the screen
// Ids the car uses, and the pending reply ids of our requests (D46, D51,
// Ruling Y). Writers: the interrupt (heard_mark on every received frame,
// heard_follow_tester after the tester sees it) and send_guarded (heard_expire
// and tester_on_queued when a request is queued), which runs in the main loop and
// in the interrupt. Main-loop writes and the guard check that precedes them
// run with interrupts off, so a read-modify-write is never torn. The invariant:
// every reply id has its own pending entry. Once a request to X is accepted,
// X+8 is refused until X's reply is over or X's own deadline passes, whatever
// other requests follow, even ones pipelined in one USB read; after a request
// to 7DF, so is each of 7E8-7EF. Heard bits are only ever set.
static heard_t heard;
static tester_t tester;                 // touched in the interrupt, and in the main loop only with interrupts off
static uint32_t tx_started_main;        // frames queued from the main loop
static volatile uint32_t tx_started_irq; // flow-control frames queued in the interrupt
static volatile uint32_t tx_finished;   // frames can2040 reports as sent
static volatile bool tx_fault;          // a transmit was abandoned; reported (and cleared) by 'F'
static volatile bool tx_fault_shown;    // the same, kept on the screen until the next accepted 'O' 

static uint32_t now_ms(void) {
    return to_ms_since_boot(get_absolute_time());
}

// The one place a frame is handed to the CAN driver.
//
// can2040_transmit() pushes onto can2040's transmit queue without a lock, so
// it must never be interrupted by another call to itself. It is called here
// from the main loop and, for flow control, from can2040's own callback in the
// PIO interrupt, on the same core. The interrupt handler itself may run in the
// middle of a main-loop transmit (can2040's docs say it is reentrant safe
// with respect to calls on the same core); what is not safe is the callback's
// own transmit preempting a main-loop transmit halfway through its queue push.
// So the main-loop call runs with interrupts off, together with the guard
// check and tester_on_queued: check, mark pending, arm the tester and queue
// are one step, and the interrupt can neither preempt the queue push nor slip
// a frame in between the check and the push. Inside the PIO interrupt the
// same code briefly masks the interrupts that could preempt it (PRIMASK set)
// and then puts PRIMASK back to 0, as it was in the handler.
//
// Cost: one guard check, heard_expire over 8 words, then can2040's CRC and
// bit-stuffing of one 8-byte frame: roughly 1,000-1,500 cycles, about 7-10 us
// at 150 MHz, about 4-5 CAN bit times at 500 kbit/s, once per request (the
// app's sweep sends one every 150 ms). can2040 (docs/Features.md) loses
// frames only beyond about 80 bit times of interrupt latency and may be late
// with an acknowledge beyond about 7, and the car's own modules acknowledge
// every frame anyway. It is the same work the flow-control call already does
// inside the PIO interrupt, which the docs allow.
//
// Rejected: queueing main-loop requests for the interrupt to send (a software
// interrupt at the PIO interrupt's priority) blocks can2040 for exactly as
// long and adds a second queue; sending from core 1 would put CAN timing
// behind the LCD's drawing; sending flow control from the main loop would
// delay it by USB work, and the module allows it only a short time.
static bool send_guarded(const can_frame_t *frame) {
    if (!tx_enabled)
        return false;
    struct can2040_msg msg = {.id = frame->id, .dlc = frame->dlc};
    for (int i = 0; i < 8; i++)
        msg.data[i] = frame->data[i];
    uint32_t now = now_ms();
    uint32_t irq_state = save_and_disable_interrupts();
    heard_expire(&heard, now);
    bool sent = guard_tx_frame_allowed(&heard, frame) && can2040_transmit(&cbus, &msg) == 0;
    if (sent) // its reply id is refused at once, until the reply is over or its deadline passes
        tester_on_queued(&tester, &heard, frame, now);
    restore_interrupts(irq_state);
    return sent;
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
        return;
    }
    if (!frame.extended) // a 29-bit id is not an 11-bit one
        heard_mark(&heard, frame.id); // received frames only, never our own
    // Flow control is sent from here, not the main loop: the ECU allows only
    // a short time for it.
    can_frame_t fc;
    bool answer = tester_on_received(&tester, &frame, now_ms(), &fc);
    heard_follow_tester(&heard, &tester);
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

// Makes the adapter silent. With drain, a frame already queued or on the wire
// first gets up to TX_DRAIN_MS to finish (one frame takes about 0.25 ms; even
// four queued behind the car's traffic finish well inside it), so stopping
// can2040 does not cut a frame short and leave the car's modules an error to
// count. Nothing new is queued meanwhile: send_guarded refuses once
// tx_enabled is false. After a transmit fault there is no drain: that frame
// is not going out, and waiting would only keep retrying it.
static void go_silent(slcan_state_t *state, bool drain) {
    state->tx_enabled = false;
    if (!tx_enabled)
        return;
    tx_enabled = false;
    absolute_time_t until = make_timeout_time_ms(TX_DRAIN_MS);
    while (drain && (int32_t)(tx_started_main + tx_started_irq - tx_finished) > 0 && !time_reached(until))
        tight_loop_contents();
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
        tx_fault_shown = true;
#ifdef CARDIAG_BENCH
        bench_on_tx_fault(&cbus);
#endif
        go_silent(state, false);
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
#ifdef CARDIAG_BENCH
        } else if (line_len == 1 && bench_is_command(line[0])) {
            const bench_state_t bench = {.bus = &cbus, .tx_enabled = tx_enabled, .bus_stats = &bus_stats, .now_ms = now_ms()};
            if (bench_command(&bench, line[0])) {
                reply_len = 0; // it printed its own answer
            } else {
                reply[0] = SLCAN_BELL;
                reply_len = 1;
            }
#endif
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
            state->bus_steady = bus_stats_steady(&bus_stats, now_ms());
            reply_len = slcan_handle_command(state, line, line_len, status, reply, &req);
            if (line_len > 0 && line[0] == 'F') {
                dropped_reported = dropped;
                tx_fault = false;
            }
            switch (req.what) {
            case SLCAN_DO_NORMAL:
                tx_fault_shown = false;
                if (!tx_enabled)
                    can_start(true);
                break;
            case SLCAN_DO_LISTEN:
                go_silent(state, true);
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
        .tx_enabled = &tx_enabled,
        .tx_fault = &tx_fault_shown,
    };
    display_start(&display_inputs);

    irq_set_exclusive_handler(PIO0_IRQ_0, pio_irq_handler);
    irq_set_priority(PIO0_IRQ_0, 1);
    can_start(false);

    for (;;) {
        poll_host_commands(&state);
        usb_connected = stdio_usb_connected();
        if (!usb_connected)
            go_silent(&state, true); // nobody is asking, so nothing should be sent
        watch_transmit(&state);

        can_frame_t frame;
        while (frame_queue_pop(&rx_queue, &frame)) {
            bus_stats_on_frame(&bus_stats, &frame, now_ms());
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
