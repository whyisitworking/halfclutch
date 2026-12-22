# Board firmware for the Waveshare RP2350-LCD-1.47 (docs/DECISIONS.md D10).
# Build steps are in README.md. Host tests use the Makefile, not this file.
cmake_minimum_required(VERSION 3.13)

# The SDK has no board file for the RP2350-LCD-1.47. pico2 has the same chip
# (RP2350A); it only under-reports the flash size, which this firmware fits in.
set(PICO_BOARD pico2 CACHE STRING "Board type")

include(pico_sdk_import.cmake)

project(cardiag_firmware C CXX ASM)
set(CMAKE_C_STANDARD 11)

pico_sdk_init()

# GPIO wired to the transceiver's CRX pin. GP0 is a free header pin on this
# board (the LCD uses GP16-GP21); GP1 is reserved for CAN TX later. See
# docs/CIRCUIT.md. Override with -DCAN_RX_GPIO=<n> if you wire it elsewhere.
set(CAN_RX_GPIO 0 CACHE STRING "GPIO wired to the transceiver's CRX pin")
# GPIO wired to the transceiver's CTX pin. Held high except while the host has
# opened the adapter for guarded read requests (D12, D22).
set(CAN_TX_GPIO 1 CACHE STRING "GPIO wired to the transceiver's CTX pin")

# can2040, pinned to the first commit with silent mode (gpio_tx = -1).
include(FetchContent)
FetchContent_Declare(can2040
    GIT_REPOSITORY https://github.com/KevinOConnor/can2040.git
    GIT_TAG 2988d4f11d8bff93f5a3d317fcd5e384a6aa3481
)
FetchContent_MakeAvailable(can2040)

# LVGL for the status screen, pinned to v9.2.2.
set(LV_CONF_PATH ${CMAKE_CURRENT_SOURCE_DIR}/src/lv_conf.h CACHE STRING "" FORCE)
set(LV_CONF_BUILD_DISABLE_EXAMPLES ON CACHE BOOL "" FORCE)
set(LV_CONF_BUILD_DISABLE_DEMOS ON CACHE BOOL "" FORCE)
set(LV_CONF_BUILD_DISABLE_THORVG_INTERNAL ON CACHE BOOL "" FORCE)
FetchContent_Declare(lvgl
    GIT_REPOSITORY https://github.com/lvgl/lvgl.git
    GIT_TAG 7f07a129e8d77f4984fff8e623fd5be18ff42e74
)
FetchContent_MakeAvailable(lvgl)

# Two images from the same sources (D60):
#  cardiag.uf2        the car's image: no code drives the CAN transmit pin
#                     except can2040 behind the read-only guard.
#  cardiag-bench.uf2  adds src/bench.c (CARDIAG_BENCH): the bench commands
#                     D, H and E, which drive the pin directly. Never in a car.
set(CARDIAG_SOURCES
    src/main.c
    src/display.c
    src/ui.c
    core/bus_stats.c
    core/frame_queue.c
    core/guard.c
    core/heard.c
    core/isotp.c
    core/slcan.c
    core/tester.c
)
set_source_files_properties(${CARDIAG_SOURCES} src/bench.c
    PROPERTIES COMPILE_OPTIONS "-Wall;-Wextra;-Werror")

function(cardiag_image name bench)
    add_executable(${name} ${CARDIAG_SOURCES} ${ARGN} ${can2040_SOURCE_DIR}/src/can2040.c)
    target_include_directories(${name} PRIVATE core src ${can2040_SOURCE_DIR}/src)
    target_compile_definitions(${name} PRIVATE
        CAN_RX_GPIO=${CAN_RX_GPIO}
        CAN_TX_GPIO=${CAN_TX_GPIO}
        PICO_XOSC_STARTUP_DELAY_MULTIPLIER=64
    )
    # Run from RAM: can2040 needs low interrupt latency, and flash access adds delay.
    pico_set_binary_type(${name} copy_to_ram)
    target_link_libraries(${name} pico_stdlib pico_multicore hardware_clocks hardware_irq hardware_spi lvgl)
    pico_enable_stdio_usb(${name} 1)
    pico_enable_stdio_uart(${name} 0)
    # Before the .uf2 is made: no bench code in the car's image (check_image.cmake).
    add_custom_command(TARGET ${name} POST_BUILD
        COMMAND ${CMAKE_COMMAND} -DELF=$<TARGET_FILE:${name}> -DBENCH=${bench}
                -P ${CMAKE_CURRENT_SOURCE_DIR}/check_image.cmake
        VERBATIM)
    pico_add_extra_outputs(${name})
endfunction()

cardiag_image(cardiag OFF)
cardiag_image(cardiag-bench ON src/bench.c)
target_compile_definitions(cardiag-bench PRIVATE CARDIAG_BENCH=1)
