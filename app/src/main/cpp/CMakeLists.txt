# Native part of the on-device AI: whisper.cpp (tiny model) used only for spoken/sung language detection.
# whisper.cpp itself is not committed: CI (or scripts/get-ai.sh) clones it into ./whisper.cpp.
cmake_minimum_required(VERSION 3.18)
project(soundai C CXX)

set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

set(BUILD_SHARED_LIBS OFF CACHE BOOL "" FORCE)
set(WHISPER_BUILD_TESTS OFF CACHE BOOL "" FORCE)
set(WHISPER_BUILD_EXAMPLES OFF CACHE BOOL "" FORCE)
set(WHISPER_BUILD_SERVER OFF CACHE BOOL "" FORCE)
set(GGML_NATIVE OFF CACHE BOOL "" FORCE)
set(GGML_OPENMP OFF CACHE BOOL "" FORCE)
set(GGML_BUILD_TESTS OFF CACHE BOOL "" FORCE)
set(GGML_BUILD_EXAMPLES OFF CACHE BOOL "" FORCE)
set(CMAKE_POSITION_INDEPENDENT_CODE ON)

add_subdirectory(${CMAKE_CURRENT_SOURCE_DIR}/whisper.cpp whisper EXCLUDE_FROM_ALL)

add_library(soundai_core STATIC soundai_core.cpp)
target_link_libraries(soundai_core PUBLIC whisper)

if (ANDROID)
    add_library(soundai SHARED soundai_jni.cpp)
    target_link_libraries(soundai PRIVATE soundai_core android log)
    target_compile_options(soundai PRIVATE -O3 -fvisibility=hidden)
    target_link_options(soundai PRIVATE -Wl,--gc-sections -Wl,--exclude-libs,ALL -Wl,-z,max-page-size=16384)
else ()
    # Host self-test used by CI to check the model and the fixtures quickly.
    add_executable(soundai_selftest selftest.cpp)
    target_link_libraries(soundai_selftest PRIVATE soundai_core)
endif ()
