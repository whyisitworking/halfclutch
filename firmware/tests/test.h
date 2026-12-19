#ifndef CARDIAG_TEST_H
#define CARDIAG_TEST_H
#include <stdio.h>
#include <string.h>

static int test_checks, test_failures;

#define CHECK(cond) do { \
    test_checks++; \
    if (!(cond)) { test_failures++; printf("  FAIL %s:%d  %s\n", __FILE__, __LINE__, #cond); } \
} while (0)

#define RUN(fn) do { printf("%s\n", #fn); fn(); } while (0)

#define TEST_SUMMARY() ( \
    printf("%d checks, %d failed\n", test_checks, test_failures), test_failures ? 1 : 0)
#endif
