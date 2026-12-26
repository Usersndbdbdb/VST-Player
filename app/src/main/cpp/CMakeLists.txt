cmake_minimum_required(VERSION 3.22.1)
project("vstplayer")

find_package(oboe REQUIRED CONFIG)

set(DSP_CORE_DIR "${CMAKE_CURRENT_SOURCE_DIR}/../../../../dsp_core")

add_subdirectory("${DSP_CORE_DIR}" "${CMAKE_CURRENT_BINARY_DIR}/dsp_core_build")

add_library(vstplayer SHARED
    AudioEngine.cpp
    NativeBridge.cpp
)

target_include_directories(vstplayer PRIVATE
    ${CMAKE_CURRENT_SOURCE_DIR}
    ${DSP_CORE_DIR}/include
)

target_link_libraries(vstplayer
    PRIVATE
    dsp_core
    oboe::oboe
    android
    log
)
