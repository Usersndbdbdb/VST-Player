cmake_minimum_required(VERSION 3.18)
project(dsp_core CXX)

set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

# Include Directories
include_directories(
    include
    cli
)

# Source Files
set(DSP_CORE_SOURCES
    src/DspChain.cpp
)

# 1. dsp_core Static Library Target
add_library(dsp_core STATIC ${DSP_CORE_SOURCES})

# 2. Desktop CLI Executable Target
add_executable(dsp_cli cli/main_cli.cpp)
target_link_libraries(dsp_cli PRIVATE dsp_core)

# 3. Desktop Unit Tests Executable Target
add_executable(dsp_tests tests/main_tests.cpp)
target_link_libraries(dsp_tests PRIVATE dsp_core)
