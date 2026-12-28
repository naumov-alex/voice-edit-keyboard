cmake_minimum_required(VERSION 3.22.1)
project(parakeetype_tinyasr LANGUAGES CXX)

find_program(CARGO cargo REQUIRED)
set(TINYASR_VERSION 0.1.0)
set(TINYASR_SHA256 535bb570b41437c9e33f180bcd2a36182c0c6a312b115cfb6cdaa7f48ab85a22)
set(CRATE_NAME "tinyasr-${TINYASR_VERSION}")
set(TINYASR_ARCHIVE "" CACHE FILEPATH "Local copy of the pinned TinyASR source archive")
set(CRATE_SOURCE "${CMAKE_CURRENT_BINARY_DIR}/${CRATE_NAME}")
set(CRATE_ARCHIVE "${TINYASR_ARCHIVE}")
if(NOT CRATE_ARCHIVE)
    set(CRATE_ARCHIVE "${CMAKE_CURRENT_BINARY_DIR}/${CRATE_NAME}.crate")
    if(NOT EXISTS "${CRATE_ARCHIVE}")
        file(DOWNLOAD "https://static.crates.io/crates/tinyasr/${CRATE_NAME}.crate"
             "${CRATE_ARCHIVE}.tmp" TLS_VERIFY ON TIMEOUT 120 STATUS DOWNLOAD_STATUS)
        list(GET DOWNLOAD_STATUS 0 DOWNLOAD_CODE)
        if(NOT DOWNLOAD_CODE EQUAL 0)
            message(FATAL_ERROR "TinyASR source download failed: ${DOWNLOAD_STATUS}")
        endif()
        file(SHA256 "${CRATE_ARCHIVE}.tmp" DOWNLOADED_HASH)
        if(NOT DOWNLOADED_HASH STREQUAL TINYASR_SHA256)
            message(FATAL_ERROR "Downloaded TinyASR source archive checksum mismatch")
        endif()
        file(RENAME "${CRATE_ARCHIVE}.tmp" "${CRATE_ARCHIVE}")
    endif()
endif()
file(SHA256 "${CRATE_ARCHIVE}" CRATE_HASH)
if(NOT CRATE_HASH STREQUAL TINYASR_SHA256)
    message(FATAL_ERROR "TinyASR source archive checksum mismatch: ${CRATE_ARCHIVE}")
endif()
if(NOT EXISTS "${CRATE_SOURCE}/include/tinyasr.h")
    file(ARCHIVE_EXTRACT INPUT "${CRATE_ARCHIVE}" DESTINATION "${CMAKE_CURRENT_BINARY_DIR}")
endif()

set(RUST_TARGET_arm64-v8a aarch64-linux-android)
set(RUST_TARGET_armeabi-v7a armv7-linux-androideabi)
set(RUST_TARGET_x86 i686-linux-android)
set(RUST_TARGET_x86_64 x86_64-linux-android)
set(RUST_TARGET "${RUST_TARGET_${ANDROID_ABI}}")
set(TINYASR_RUST_FLAGS)
if(ANDROID_ABI STREQUAL "armeabi-v7a")
    # TinyASR's ARMv7 assembly uses NEON even when Rust's target defaults omit it.
    set(TINYASR_RUST_FLAGS -C target-feature=+neon)
endif()
set(CARGO_OUTPUT "${CMAKE_CURRENT_BINARY_DIR}/cargo")
set(TINYASR_LIBRARY "${CARGO_OUTPUT}/${RUST_TARGET}/release/libtinyasr.a")
add_custom_command(
    OUTPUT "${TINYASR_LIBRARY}"
    COMMAND "${CARGO}" rustc --manifest-path "${CRATE_SOURCE}/Cargo.toml"
            --target "${RUST_TARGET}" --target-dir "${CARGO_OUTPUT}"
            --release --features c-api --locked --offline -- ${TINYASR_RUST_FLAGS}
    DEPENDS "${CRATE_ARCHIVE}"
    VERBATIM
)
add_custom_target(tinyasr_rust DEPENDS "${TINYASR_LIBRARY}")

add_library(parakeetype_tinyasr SHARED TinyAsrJni.cpp)
add_dependencies(parakeetype_tinyasr tinyasr_rust)
target_compile_features(parakeetype_tinyasr PRIVATE cxx_std_17)
target_include_directories(parakeetype_tinyasr PRIVATE "${CRATE_SOURCE}/include")
target_link_libraries(parakeetype_tinyasr PRIVATE "${TINYASR_LIBRARY}" dl log m)
target_link_options(parakeetype_tinyasr PRIVATE "-Wl,--exclude-libs,ALL")
