# Host build: compiles the hardware-independent core and runs its tests.
# The board firmware is built with CMake; see README.md.
CC ?= cc
CFLAGS ?= -std=c11 -Wall -Wextra -Wpedantic -Wconversion -Werror -O1 -g -fsanitize=address,undefined
CORE := $(wildcard core/*.c)
HEADERS := $(wildcard core/*.h) $(wildcard tests/*.h)
TESTS := host-build/test_guard host-build/test_heard host-build/test_isotp host-build/test_frame_queue host-build/test_slcan host-build/test_bus_stats host-build/test_tester

.PHONY: test
test: $(TESTS)
	@for t in $(TESTS); do echo "== $$t"; ./$$t || exit 1; done

host-build/%: tests/%.c $(CORE) $(HEADERS)
	@mkdir -p host-build
	$(CC) $(CFLAGS) -o $@ $< $(CORE)
