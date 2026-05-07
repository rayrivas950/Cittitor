cmake_minimum_required(VERSION 3.22.1)

project("audio-engine")

# --- Oboe (via Prefab) ---
find_package(oboe REQUIRED CONFIG)

# --- FFTW3 (single precision / float) ---
# El tarball oficial de fftw.org SÍ contiene el código C generado, a diferencia del repo de GitHub.
# Compilamos solo la versión float porque es suficiente para procesamiento de audio.
set(BUILD_SHARED_LIBS   OFF CACHE BOOL "" FORCE)  # Librería estática, no .so
set(BUILD_TESTS         OFF CACHE BOOL "" FORCE)  # Sin tests
set(ENABLE_FLOAT        ON  CACHE BOOL "" FORCE)  # Precisión simple (fftw3f)
set(DISABLE_FORTRAN     ON  CACHE BOOL "" FORCE)  # Sin wrappers Fortran
set(ENABLE_THREADS      OFF CACHE BOOL "" FORCE)  # Sin pthreads dentro de FFTW
set(ENABLE_OPENMP       OFF CACHE BOOL "" FORCE)  # Sin OpenMP

add_subdirectory(external/fftw3)

# --- Rubber Band (incluye sus fuentes y flags via rubberband.cmake) ---
include(rubberband.cmake)

# --- Librería principal del motor de audio ---
add_library(
        audio-engine
        SHARED
        audio-engine.cpp
        ${RUBBERBAND_SOURCES}
)

find_library(log-lib log)

target_link_libraries(
        audio-engine
        oboe::oboe
        fftw3f          # Librería float de FFTW3 (producida por ENABLE_FLOAT=ON)
        ${log-lib}
)
