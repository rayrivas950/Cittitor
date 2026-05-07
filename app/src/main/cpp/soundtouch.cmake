# Configuración de SoundTouch para Android (LIMPIA)
set(ST_DIR ${CMAKE_CURRENT_SOURCE_DIRECTORY}/external/soundtouch-src/source/SoundTouch)

set(SOUNDTOUCH_SOURCES
    ${ST_DIR}/AAFilter.cpp
    ${ST_DIR}/FIFOSampleBuffer.cpp
    ${ST_DIR}/FIRFilter.cpp
    ${ST_DIR}/InterpolateCubic.cpp
    ${ST_DIR}/InterpolateLinear.cpp
    ${ST_DIR}/InterpolateShannon.cpp
    ${ST_DIR}/PeakFinder.cpp
    ${ST_DIR}/RateTransposer.cpp
    ${ST_DIR}/SoundTouch.cpp
    ${ST_DIR}/TDStretch.cpp
    ${ST_DIR}/BPMDetect.cpp
)

# NO INCLUIR cpu_detect_x86.cpp ni otros específicos de arquitectura manual

include_directories(${CMAKE_CURRENT_SOURCE_DIRECTORY}/external/soundtouch-src/include)
include_directories(${ST_DIR})

add_definitions(-DSOUNDTOUCH_FLOAT_SAMPLES)
add_definitions(-DNDK_ACTUAL_COMPILATION)
