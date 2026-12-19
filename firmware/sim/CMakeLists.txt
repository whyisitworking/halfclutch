# Desktop preview of the status screen. Built for this computer, not the board.
# See README.md ("Preview the screen on the desktop").
cmake_minimum_required(VERSION 3.13)
project(cardiag_ui_preview C)
set(CMAKE_C_STANDARD 11)

# Same LVGL version and settings as the board firmware.
set(LV_CONF_PATH ${CMAKE_CURRENT_SOURCE_DIR}/../src/lv_conf.h CACHE STRING "" FORCE)
set(LV_CONF_BUILD_DISABLE_EXAMPLES ON CACHE BOOL "" FORCE)
set(LV_CONF_BUILD_DISABLE_DEMOS ON CACHE BOOL "" FORCE)
set(LV_CONF_BUILD_DISABLE_THORVG_INTERNAL ON CACHE BOOL "" FORCE)
include(FetchContent)
FetchContent_Declare(lvgl
    GIT_REPOSITORY https://github.com/lvgl/lvgl.git
    GIT_TAG 7f07a129e8d77f4984fff8e623fd5be18ff42e74
)
FetchContent_MakeAvailable(lvgl)

add_executable(ui_preview
    preview.c
    ../src/ui.c
    ../core/bus_stats.c
)
target_include_directories(ui_preview PRIVATE ../src ../core)
target_compile_options(ui_preview PRIVATE -Wall -Wextra)
target_link_libraries(ui_preview lvgl)

# Live window (needs SDL2; on macOS: brew install sdl2).
find_package(SDL2 QUIET)
if(SDL2_FOUND)
    # LVGL's SDL driver is compiled only for this desktop build.
    target_compile_definitions(lvgl PUBLIC LV_USE_SDL=1)
    target_link_libraries(lvgl PUBLIC SDL2::SDL2)
    add_executable(ui_live
        live.c
        ../src/ui.c
        ../core/bus_stats.c
    )
    target_include_directories(ui_live PRIVATE ../src ../core)
    target_compile_options(ui_live PRIVATE -Wall -Wextra)
    target_link_libraries(ui_live lvgl SDL2::SDL2)
else()
    message(STATUS "SDL2 not found: building the still-image preview only")
endif()
