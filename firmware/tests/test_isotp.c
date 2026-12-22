#include "test.h"
#include "../core/isotp.h"
#include "../core/guard.h"
#include "tx_ok.h"

static void build_flow_control(void) {
    uint8_t out[8]; memset(out, 0xEE, 8);
    isotp_build_flow_control(out);
    const uint8_t want[8] = {0x30, 0x00, 0x00, 0, 0, 0, 0, 0};
    CHECK(memcmp(out, want, 8) == 0);
}

static void built_flow_control_passes_the_guard(void) {
    heard_t heard0;
    heard_init(&heard0);
    uint8_t out[8];
    isotp_build_flow_control(out);
    CHECK(tx_ok(&heard0, 0x7E0, out, 8));
}

int main(void) {
    RUN(build_flow_control);
    RUN(built_flow_control_passes_the_guard);
    return TEST_SUMMARY();
}
