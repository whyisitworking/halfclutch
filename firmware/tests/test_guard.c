#include <stdlib.h>

#include "test.h"
#include "../core/guard.h"
#include "tx_ok.h"
#include "../core/heard.h"

// Make runs in firmware/, so the shared files are here.
#define SERVICES_FILE "tests/shared/read-only-services.txt"
#define CASES_FILE "tests/shared/guard-cases.txt"

// Cuts a line at '#' and trims spaces at both ends; returns the start.
static char *strip(char *s) {
    char *hash = strchr(s, '#');
    if (hash != NULL) *hash = '\0';
    while (*s == ' ' || *s == '\t') s++;
    size_t n = strlen(s);
    while (n > 0 && (s[n - 1] == ' ' || s[n - 1] == '\t' || s[n - 1] == '\n' || s[n - 1] == '\r')) s[--n] = '\0';
    return s;
}

static void the_services_file_matches_the_guard_for_all_256_values(void) {
    FILE *f = fopen(SERVICES_FILE, "r");
    CHECK(f != NULL);
    if (f == NULL) return;
    bool listed[256] = {false};
    int lines = 0;
    char buf[128];
    while (fgets(buf, sizeof buf, f) != NULL) {
        char *s = strip(buf);
        if (*s == '\0') continue;
        char *end;
        unsigned long v = strtoul(s, &end, 16);
        CHECK(*end == '\0' && end - s == 2); // one hex byte a line
        CHECK(!listed[v & 0xFF]);           // no byte twice
        listed[v & 0xFF] = true;
        lines++;
    }
    fclose(f);
    CHECK(lines > 0);
    for (int s = 0; s <= 0xFF; s++)
        if (guard_service_allowed((uint8_t)s) != listed[s]) {
            printf("  service %02X: guard %d, file %d\n", s, guard_service_allowed((uint8_t)s), listed[s]);
            CHECK(false);
        }
}

static void services_that_could_change_the_car_are_refused(void) {
    // Named here as well as absent from the file, so a change to both is still caught.
    CHECK(!guard_service_allowed(0x04)); // clear codes
    CHECK(!guard_service_allowed(0x08)); // control on-board system
    CHECK(!guard_service_allowed(0x10)); // diagnostic session control
    CHECK(!guard_service_allowed(0x11)); // ECU reset
    CHECK(!guard_service_allowed(0x14)); // clear diagnostic information
    CHECK(!guard_service_allowed(0x27)); // security access
    CHECK(!guard_service_allowed(0x2E)); // write data by id
    CHECK(!guard_service_allowed(0x2F)); // input/output control
    CHECK(!guard_service_allowed(0x30)); // KWP input/output control
    CHECK(!guard_service_allowed(0x31)); // routine control
    CHECK(!guard_service_allowed(0x34)); // request download
    CHECK(!guard_service_allowed(0x3B)); // KWP write data by local id
    CHECK(!guard_service_allowed(0x3D)); // write memory
    CHECK(!guard_service_allowed(0x3E)); // tester present
    CHECK(!guard_service_allowed(0x85)); // control DTC setting
    CHECK(!guard_service_allowed(0x28)); // communication control
    CHECK(!guard_service_allowed(0x17)); // KWP read status of DTC (not in D52)
}

// Splits s at the next '|' and returns the field, stripped; *rest is after the '|', or NULL at the last field.
static char *field(char *s, char **rest) {
    char *bar = s == NULL ? NULL : strchr(s, '|');
    if (bar != NULL) *bar = '\0';
    *rest = bar == NULL ? NULL : bar + 1;
    return s == NULL ? NULL : strip(s);
}

// Runs one case line; returns false if the line is not a valid case.
static bool run_case(char *line, int line_no) {
    char *rest;
    char *heard_s = field(line, &rest);
    char *id_s = field(rest, &rest);
    char *bytes_s = field(rest, &rest);
    char *verdict = field(rest, &rest);
    char *who = field(rest, &rest);
    if (who == NULL || rest != NULL) return false;

    heard_t h;
    heard_init(&h);
    if (strcmp(heard_s, "-") != 0)
        for (char *p = heard_s; *p != '\0';) {
            char *end;
            unsigned long v = strtoul(p, &end, 16);
            if (end == p) return false;
            heard_mark(&h, (uint32_t)v);
            p = *end == ',' ? end + 1 : end;
        }

    can_frame_t f = {0};
    if (*id_s == 'x') { f.extended = true; id_s++; }
    else if (*id_s == 'r') { f.remote = true; id_s++; }
    char *end;
    f.id = (uint32_t)strtoul(id_s, &end, 16);
    if (end == id_s || *end != '\0') return false;

    if (strcmp(bytes_s, "-") != 0)
        for (char *p = bytes_s; *p != '\0';) {
            unsigned long v = strtoul(p, &end, 16);
            if (end == p || v > 0xFF || f.dlc > 8) return false;
            if (f.dlc < 8) f.data[f.dlc] = (uint8_t)v;
            f.dlc++;
            p = end;
            while (*p == ' ') p++;
        }

    bool want;
    if (strcmp(verdict, "allow") == 0) want = true;
    else if (strcmp(verdict, "refuse") == 0) want = false;
    else return false;
    if (strcmp(who, "both") != 0 && strcmp(who, "board") != 0) return false;

    if (guard_tx_frame_allowed(&h, &f) != want) {
        printf("  case at line %d: guard says %s\n", line_no, want ? "refuse" : "allow");
        CHECK(false);
    } else {
        CHECK(true);
    }
    return true;
}

static void every_guard_case_is_judged_as_written(void) {
    FILE *f = fopen(CASES_FILE, "r");
    CHECK(f != NULL);
    if (f == NULL) return;
    char buf[256];
    int line_no = 0, cases = 0;
    while (fgets(buf, sizeof buf, f) != NULL) {
        line_no++;
        char *s = strip(buf);
        if (*s == '\0') continue;
        if (!run_case(s, line_no)) {
            printf("  line %d is not a case\n", line_no);
            CHECK(false);
        }
        cases++;
    }
    fclose(f);
    CHECK(cases > 0);
    printf("  %d cases\n", cases);
}

static void physical_ids_0x700_to_0x7F7_are_allowed_when_not_heard(void) {
    heard_t h;
    heard_init(&h);
    CHECK(guard_request_id_allowed(&h, 0x7DF));
    CHECK(guard_request_id_allowed(&h, 0x700));
    CHECK(guard_request_id_allowed(&h, 0x7D1));
    CHECK(guard_request_id_allowed(&h, 0x7E0));
    CHECK(guard_request_id_allowed(&h, 0x7F7));
    CHECK(!guard_request_id_allowed(&h, 0x6FF));
    CHECK(!guard_request_id_allowed(&h, 0x7F8));
    CHECK(!guard_request_id_allowed(&h, 0x316)); // a broadcast id
    CHECK(!guard_request_id_allowed(&h, 0x000));
    CHECK(!guard_request_id_allowed(&h, 0x18DB33F1)); // 29-bit ids are not used on this car
}

static void a_heard_id_is_refused_but_0x7DF_never(void) {
    heard_t h;
    heard_init(&h);
    heard_mark(&h, 0x7D1);
    heard_mark(&h, 0x7DF);
    CHECK(!guard_request_id_allowed(&h, 0x7D1));
    CHECK(guard_request_id_allowed(&h, 0x7DF));
    CHECK(guard_request_id_allowed(&h, 0x7D2));
}

static void a_null_heard_set_fails_closed(void) {
    CHECK(!guard_request_id_allowed(NULL, 0x7E0));
    CHECK(!guard_request_id_allowed(NULL, 0x700));
    CHECK(!guard_request_id_allowed(NULL, 0x7F7));
    CHECK(guard_request_id_allowed(NULL, 0x7DF));
    CHECK(!guard_request_id_allowed(NULL, 0x6FF));
    uint8_t f[8] = {0x02, 0x21, 0x01};
    CHECK(!tx_ok(NULL, 0x7E0, f, 8));
    CHECK(tx_ok(NULL, 0x7DF, f, 8));
}

static void a_null_frame_is_refused(void) {
    heard_t h;
    heard_init(&h);
    CHECK(!guard_tx_frame_allowed(&h, NULL));
}

int main(void) {
    RUN(the_services_file_matches_the_guard_for_all_256_values);
    RUN(services_that_could_change_the_car_are_refused);
    RUN(every_guard_case_is_judged_as_written);
    RUN(physical_ids_0x700_to_0x7F7_are_allowed_when_not_heard);
    RUN(a_heard_id_is_refused_but_0x7DF_never);
    RUN(a_null_heard_set_fails_closed);
    RUN(a_null_frame_is_refused);
    return TEST_SUMMARY();
}
