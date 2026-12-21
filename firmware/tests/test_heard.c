#include "test.h"
#include "../core/heard.h"

static void a_fresh_set_has_nothing(void) {
    heard_t h;
    heard_init(&h);
    for (uint32_t id = 0; id < 0x800; id++) CHECK(!heard_has(&h, id));
    CHECK(!heard_has(&h, 0x800));
}

static void marked_ids_are_remembered(void) {
    heard_t h;
    heard_init(&h);
    heard_mark(&h, 0x7E8);
    CHECK(heard_has(&h, 0x7E8));
    CHECK(!heard_has(&h, 0x7E0));
    CHECK(!heard_has(&h, 0x7E9));
}

static void ids_of_eleven_bits_or_more_are_ignored(void) {
    heard_t h;
    heard_init(&h);
    heard_mark(&h, 0x800);
    heard_mark(&h, 0x18DB33F1);
    CHECK(!heard_has(&h, 0x800));
    CHECK(!heard_has(&h, 0x18DB33F1));
    for (uint32_t id = 0; id < 0x800; id++) CHECK(!heard_has(&h, id));
}

int main(void) {
    RUN(a_fresh_set_has_nothing);
    RUN(marked_ids_are_remembered);
    RUN(ids_of_eleven_bits_or_more_are_ignored);
    return TEST_SUMMARY();
}
