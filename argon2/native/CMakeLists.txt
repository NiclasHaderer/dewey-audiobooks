cmake_minimum_required(VERSION 3.20)

project(dewey_argon2 C)

set(ARGON2_SOURCE_DIR ${CMAKE_CURRENT_SOURCE_DIR}/argon2)
if(NOT EXISTS ${ARGON2_SOURCE_DIR}/include/argon2.h)
  message(FATAL_ERROR
    "Argon2 submodule missing at ${ARGON2_SOURCE_DIR}.\n"
    "Run: git submodule update --init argon2/native/argon2")
endif()

# The static CRT makes the shipped dll self-contained, like tag_c.
set(CMAKE_MSVC_RUNTIME_LIBRARY MultiThreaded$<$<CONFIG:Debug>:Debug>)

# ref.c instead of opt.c: opt.c needs SSE2 and has no arm64 variant.
add_library(argon2 SHARED
  ${ARGON2_SOURCE_DIR}/src/argon2.c
  ${ARGON2_SOURCE_DIR}/src/core.c
  ${ARGON2_SOURCE_DIR}/src/encoding.c
  ${ARGON2_SOURCE_DIR}/src/ref.c
  ${ARGON2_SOURCE_DIR}/src/thread.c
  ${ARGON2_SOURCE_DIR}/src/blake2/blake2b.c
)
target_include_directories(argon2 PRIVATE ${ARGON2_SOURCE_DIR}/include ${ARGON2_SOURCE_DIR}/src)
# Hashes use a single lane, so threads would only add a pthread dependency. Multi-lane hashes still verify, with the
# lanes filled one after another.
target_compile_definitions(argon2 PRIVATE ARGON2_NO_THREADS)
# A2_VISCTL makes argon2.h mark its API visible, so everything else can stay hidden. MSVC exports through the
# __declspec(dllexport) the header uses there instead.
if(NOT MSVC)
  target_compile_definitions(argon2 PRIVATE A2_VISCTL)
  set_target_properties(argon2 PROPERTIES C_VISIBILITY_PRESET hidden)
endif()
