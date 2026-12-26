cmake_minimum_required(VERSION 3.18)
project(vstfx CXX)

set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

set(DSP_CORE_DIR "${CMAKE_CURRENT_SOURCE_DIR}/../dsp_core")
set(THIRD_PARTY_DIR "${CMAKE_CURRENT_SOURCE_DIR}/../third_party")

# Include Directories
include_directories(
    ${CMAKE_CURRENT_SOURCE_DIR}
    ${DSP_CORE_DIR}/include
    ${THIRD_PARTY_DIR}
)

# Flags: hidden visibility, no exceptions, no RTTI
add_compile_options(
    -fvisibility=hidden
    -fvisibility-inlines-hidden
    -fno-exceptions
    -fno-rtti
)

# Source Files
set(VSTFX_SOURCES
    vstfx_effect.cpp
    ${DSP_CORE_DIR}/src/DspChain.cpp
)

# 1. libvstfx.so Shared Library Target
add_library(vstfx SHARED ${VSTFX_SOURCES})

target_link_options(vstfx PRIVATE
    -Wl,--version-script=${CMAKE_CURRENT_SOURCE_DIR}/vstfx.map
)

target_link_libraries(vstfx
    PRIVATE
    log
)

# 2. vstfx_sim Host Simulator Executable Target
add_executable(vstfx_sim sim/main_sim.cpp)
target_link_libraries(vstfx_sim PRIVATE ${CMAKE_DL_LIBS})
