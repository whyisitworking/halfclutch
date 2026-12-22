# Run after linking each image (CMakeLists.txt, D60): fails the build unless
# the bench marker and bench functions are in the bench image and nowhere in
# the car's image. Usage: cmake -DELF=<file> -DBENCH=<ON|OFF> -P check_image.cmake
file(STRINGS "${ELF}" found REGEX "CARDIAG-BENCH-IMAGE|bench_command|bench_on_tx_fault")
if(BENCH AND NOT found)
    message(FATAL_ERROR "${ELF}: the bench image has no bench marker; the car image's check would prove nothing")
elseif(NOT BENCH AND found)
    file(REMOVE "${ELF}")
    message(FATAL_ERROR "${ELF}: bench code is in the car's image (found: ${found}); removed it")
endif()
