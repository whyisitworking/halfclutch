// Bench diagnostics (D60). Compiled only into the bench image; see bench.h.
#include "bench.h"

#include <stdio.h>

#include "pico/stdlib.h"
#include "hardware/sync.h"

// The build checks for this string: it must be in cardiag-bench.elf and must
// not be in cardiag.elf (check_image.cmake), so bench code can never reach the car's image.
// Volatile, and read below, so the linker cannot drop it.
const volatile char bench_image_marker[] = "CARDIAG-BENCH-IMAGE";

#define BENCH_QUIET_MS 2000 // D and H need this long without a frame: not on a live bus

static struct can2040_stats fault_stats; // driver counters at the last transmit fault
static uint32_t pin_samples, pin_low_samples; // GP1 read back while a frame was pending

bool bench_is_command(char c) {
    (void)bench_image_marker[0];
    return c == 'D' || c == 'H' || c == 'E';
}

static bool bus_quiet(const bench_state_t *s) {
    if (s->tx_enabled || s->now_ms < BENCH_QUIET_MS)
        return false;
    return s->bus_stats->frames == 0 || s->now_ms - s->bus_stats->last_frame_ms >= BENCH_QUIET_MS;
}

// Bench self-test of the transmit path: pull the bus dominant for 20 us, five
// times, and watch the receive pin follow.
static void loopback(void) {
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
}

// Bench test for a multimeter: hold the bus dominant for 2 s so the CAN-H /
// CAN-L voltages can be measured.
static void hold_dominant(void) {
    gpio_put(CAN_TX_GPIO, 0);
    sleep_ms(5);
    int pin = gpio_get(CAN_TX_GPIO), rx = gpio_get(CAN_RX_GPIO);
    sleep_ms(2000);
    gpio_put(CAN_TX_GPIO, 1);
    printf("Hheld_ms=2005 tx_pin=%d rx_pin=%d\r", pin, rx);
}

// Driver counters now, and as they were at the last transmit fault.
static void counters(struct can2040 *bus) {
    struct can2040_stats now;
    can2040_get_statistics(bus, &now);
    printf("Epin=%lu/%lu rx=%lu tx=%lu try=%lu err=%lu | fault rx=%lu tx=%lu try=%lu err=%lu\r",
           (unsigned long)pin_low_samples, (unsigned long)pin_samples,
           (unsigned long)now.rx_total, (unsigned long)now.tx_total,
           (unsigned long)now.tx_attempt, (unsigned long)now.parse_error,
           (unsigned long)fault_stats.rx_total, (unsigned long)fault_stats.tx_total,
           (unsigned long)fault_stats.tx_attempt, (unsigned long)fault_stats.parse_error);
}

bool bench_command(const bench_state_t *s, char c) {
    switch (c) {
    case 'D':
        if (!bus_quiet(s))
            return false;
        loopback();
        return true;
    case 'H':
        if (!bus_quiet(s))
            return false;
        hold_dominant();
        return true;
    case 'E':
        counters(s->bus);
        return true;
    default:
        return false;
    }
}

void bench_on_tx_fault(struct can2040 *bus) {
    absolute_time_t until = make_timeout_time_ms(10);
    pin_samples = pin_low_samples = 0;
    while (!time_reached(until)) {
        pin_samples++;
        if (!gpio_get(CAN_TX_GPIO))
            pin_low_samples++;
    }
    can2040_get_statistics(bus, &fault_stats);
}
