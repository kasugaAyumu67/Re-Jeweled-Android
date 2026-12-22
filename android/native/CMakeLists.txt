# Re-Jeweled, Android build on ReXGlue v0.10.0 (upstream + android/native/sdk-patches). Not used by the desktop build
# (the root CMakeLists.txt). Built by .github/workflows/android.yml.
#
# Inputs from CI:
#   -Drexglue_DIR=<sdk prefix>/lib/cmake/rexglue   -DCMAKE_FIND_ROOT_PATH=<sdk prefix>
#   -DMSPACK_INCLUDE_DIR=<dir with lzx.h, system.h>  (libmspack headers from the SDK source tree)
# Codegen is NOT run here: the translated game is committed in generated/default.
cmake_minimum_required(VERSION 3.25)
project(rejeweled_android LANGUAGES C CXX)

set(CMAKE_CXX_STANDARD 23)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

if(NOT ANDROID)
    message(FATAL_ERROR "android/native is the Android build only. The desktop build is the root CMakeLists.txt.")
endif()

set(RJ_ROOT "${CMAKE_CURRENT_SOURCE_DIR}/../..")
set(RJ_GEN_DIR "${RJ_ROOT}/generated/default")

include("${RJ_ROOT}/generated/rexglue.cmake")

if(NOT EXISTS "${RJ_GEN_DIR}/sources.cmake")
    message(FATAL_ERROR "No generated sources in ${RJ_GEN_DIR}: the translated game is missing from the repository.")
endif()
include("${RJ_GEN_DIR}/sources.cmake")  # defines GENERATED_SOURCES

# Diagnostic build: every guest function records its name, and the volume-up key dumps them to the app log.
# Slower, so it is off in normal builds (the workflow sets it with the guest_trace input).
option(RJ_GUEST_TRACE "Record guest function entries for the diagnostic dump" OFF)
if(RJ_GUEST_TRACE)
    message(STATUS "Guest function trace ON (diagnostic build)")
    add_compile_definitions(REX_GUEST_TRACE)
    include_directories(${CMAKE_CURRENT_SOURCE_DIR})
endif()

# Translated game code (the recompiled Xbox 360 functions) and the import stubs of the base project.
add_library(bejeweled_recomp OBJECT ${GENERATED_SOURCES})
target_include_directories(bejeweled_recomp PRIVATE ${RJ_ROOT} ${RJ_GEN_DIR})
target_link_libraries(bejeweled_recomp PRIVATE rex::runtime)
rexglue_apply_target_settings(bejeweled_recomp)
rexglue_apply_recomp_settings(bejeweled_recomp "${RJ_GEN_DIR}/bejeweled_pch.h")

# libmain.so: SDLActivity loads it and calls SDL_main, which the SDK's windowed app main provides.
add_library(rejeweled SHARED
    main_android.cpp
    ${RJ_ROOT}/src/stubs.cpp
    ${RJ_ROOT}/src/perf_hooks.cpp
)
set_target_properties(rejeweled PROPERTIES OUTPUT_NAME main)
target_include_directories(rejeweled PRIVATE ${RJ_ROOT} ${RJ_GEN_DIR})
target_link_libraries(rejeweled PRIVATE bejeweled_recomp rex::runtime)
# Adds the SDK's SDL entry point, the Xenos GPU plugin staging and the runtime libraries.
rexglue_configure_target(rejeweled GPU_PLUGINS xenos)
target_link_libraries(rejeweled PRIVATE log android)

# librejeweled_xctd.so: the offline XCTD decoder, loaded by the import screen (NativeBridge.kt).
# It needs only the libmspack headers, not the runtime, so the launcher never loads the game library.
set(MSPACK_INCLUDE_DIR "" CACHE PATH "Directory with libmspack's lzx.h and system.h (SDK thirdparty/libmspack)")
if(NOT MSPACK_INCLUDE_DIR)
    message(FATAL_ERROR "Set -DMSPACK_INCLUDE_DIR to the libmspack headers (see the workflow's SDK job).")
endif()
add_library(rejeweled_xctd SHARED
    xctd/xctd_jni.cpp
    xctd/lzxd_xmem.c
)
set_target_properties(rejeweled_xctd PROPERTIES OUTPUT_NAME rejeweled_xctd)
target_include_directories(rejeweled_xctd PRIVATE ${MSPACK_INCLUDE_DIR} ${CMAKE_CURRENT_SOURCE_DIR}/xctd)
target_compile_options(rejeweled_xctd PRIVATE -w)
target_link_libraries(rejeweled_xctd PRIVATE log)
