# Configuración de Rubber Band v3.3.0 para Android
# IMPORTANTE: CMAKE_CURRENT_SOURCE_DIR (sin ECTORY al final)
set(RB_ROOT ${CMAKE_CURRENT_SOURCE_DIR}/external/rubberband/src)

set(RUBBERBAND_SOURCES
    # RubberBand Core
    ${RB_ROOT}/RubberBandStretcher.cpp

    # Common
    ${RB_ROOT}/common/Allocators.cpp
    ${RB_ROOT}/common/BQResampler.cpp
    ${RB_ROOT}/common/FFT.cpp
    ${RB_ROOT}/common/Log.cpp
    ${RB_ROOT}/common/Profiler.cpp
    ${RB_ROOT}/common/Resampler.cpp
    ${RB_ROOT}/common/StretchCalculator.cpp
    ${RB_ROOT}/common/Thread.cpp
    ${RB_ROOT}/common/VectorOpsComplex.cpp
    ${RB_ROOT}/common/mathmisc.cpp
    ${RB_ROOT}/common/sysutils.cpp

    # Faster Engine (R2)
    ${RB_ROOT}/faster/AudioCurveCalculator.cpp
    ${RB_ROOT}/faster/CompoundAudioCurve.cpp
    ${RB_ROOT}/faster/HighFrequencyAudioCurve.cpp
    ${RB_ROOT}/faster/PercussiveAudioCurve.cpp
    ${RB_ROOT}/faster/R2Stretcher.cpp
    ${RB_ROOT}/faster/SilentAudioCurve.cpp
    ${RB_ROOT}/faster/StretcherChannelData.cpp
    ${RB_ROOT}/faster/StretcherProcess.cpp

    # Finer Engine (R3)
    ${RB_ROOT}/finer/R3Stretcher.cpp
)

# Flags de compilación:
# - HAVE_FFTW3: activa el backend FFTW3 para las FFTs
# - FFTW_SINGLE_ONLY: usa solo libfftw3f (float), evita compilar la versión double
# - USE_BQRESAMPLER: activa el resampler interno de Rubber Band (sin dependencias externas)
# - HAVE_PTHREAD, USE_PTHREADS: soporte de hilos (requerido por Rubber Band)
# - NO_TIMING, NDEBUG: desactivan profiling y asserts innecesarios en producción
add_definitions(
    -DHAVE_FFTW3
    -DFFTW_SINGLE_ONLY
    -DUSE_BQRESAMPLER
    -DHAVE_PTHREAD
    -DNDEBUG
    -DUSE_PTHREADS
    -DNO_TIMING
)

include_directories(${CMAKE_CURRENT_SOURCE_DIR}/external/rubberband)
include_directories(${CMAKE_CURRENT_SOURCE_DIR}/external/fftw3/api)
# RB_ROOT = .../src. Se incluye tanto 'src/' como sus subdirectorios.
# Esto resuelve: #include "system/sysutils.h" -> busca en src/system/ (si existe)
# y también: #include "common/FFT.h", etc.
include_directories(${RB_ROOT}/..)
include_directories(${RB_ROOT})
include_directories(${RB_ROOT}/common)
include_directories(${RB_ROOT}/faster)
include_directories(${RB_ROOT}/finer)
