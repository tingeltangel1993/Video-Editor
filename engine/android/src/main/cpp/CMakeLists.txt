cmake_minimum_required(VERSION 3.22.1)
project(videoeditor_native C CXX)

# Drei Bibliotheken:
#  - vemp3:    MP3-Kodierung (LAME 3.100, LGPL)
#  - vespeech: Spracherkennung (whisper.cpp v1.9.6 + ggml, MIT), nur CPU
#  - vevfi:    Bildinterpolation für Zeitlupe (RIFE v4.6 aus rife-ncnn-vulkan, MIT; ncnn 20240820, BSD-3),
#              Vulkan-GPU oder CPU

set(CMAKE_C_STANDARD 11)
set(CMAKE_CXX_STANDARD 17)
set(CMAKE_POSITION_INDEPENDENT_CODE ON)

if (NOT CMAKE_BUILD_TYPE OR CMAKE_BUILD_TYPE STREQUAL "Debug")
    # Auch im Debug-Build optimiert: sonst ist die Spracherkennung um ein Vielfaches langsamer
    set(OPT_FLAGS -O2)
else()
    set(OPT_FLAGS -O3)
endif()

# region MP3 (LAME)
set(LAME_DIR ${CMAKE_CURRENT_SOURCE_DIR}/third_party/lame)
file(GLOB LAME_SOURCES ${LAME_DIR}/libmp3lame/*.c)
add_library(vemp3 SHARED mp3/mp3_encoder.c ${LAME_SOURCES})
target_include_directories(vemp3 PRIVATE ${LAME_DIR}/config ${LAME_DIR}/include ${LAME_DIR}/libmp3lame mp3)
target_compile_definitions(vemp3 PRIVATE HAVE_CONFIG_H)
target_compile_options(vemp3 PRIVATE ${OPT_FLAGS} -w -ffunction-sections -fdata-sections)
target_link_options(vemp3 PRIVATE -Wl,--gc-sections)
target_link_libraries(vemp3 m)
# endregion

# region Spracherkennung (whisper.cpp)
set(WHISPER_DIR ${CMAKE_CURRENT_SOURCE_DIR}/third_party/whisper)
set(BUILD_SHARED_LIBS OFF CACHE BOOL "" FORCE)
set(GGML_OPENMP OFF CACHE BOOL "" FORCE)
set(GGML_NATIVE OFF CACHE BOOL "" FORCE)
set(GGML_BACKEND_DL OFF CACHE BOOL "" FORCE)
set(GGML_CPU_ALL_VARIANTS OFF CACHE BOOL "" FORCE)
set(GGML_BUILD_TESTS OFF CACHE BOOL "" FORCE)
set(GGML_BUILD_EXAMPLES OFF CACHE BOOL "" FORCE)
set(GGML_CPU_KLEIDIAI OFF CACHE BOOL "" FORCE)
if (ANDROID_ABI STREQUAL "arm64-v8a")
    # Snapdragon 845 und neuer (ARMv8.2 mit Dot-Product und FP16) – vor dem Laden geprüft (WhisperNative.kt)
    set(GGML_CPU_ARM_ARCH "armv8.2-a+dotprod+fp16" CACHE STRING "" FORCE)
elseif (ANDROID_ABI STREQUAL "x86_64")
    # Android-x86_64 garantiert SSE 4.2
    set(GGML_SSE42 ON CACHE BOOL "" FORCE)
endif()
add_subdirectory(${WHISPER_DIR}/ggml ggml EXCLUDE_FROM_ALL)
foreach (t ggml ggml-base ggml-cpu)
    if (TARGET ${t})
        target_compile_options(${t} PRIVATE ${OPT_FLAGS} -w)
    endif()
endforeach()

add_library(vespeech SHARED speech/speech.cpp ${WHISPER_DIR}/src/whisper.cpp ${WHISPER_DIR}/src/aneforge/whisper-aneforge.cpp)
target_include_directories(vespeech PRIVATE ${WHISPER_DIR}/include ${WHISPER_DIR}/src ${WHISPER_DIR}/ggml/include speech)
target_compile_definitions(vespeech PRIVATE WHISPER_VERSION="1.9.6" GGML_USE_CPU)
target_compile_options(vespeech PRIVATE ${OPT_FLAGS} -w -fvisibility=hidden -ffunction-sections -fdata-sections)
target_link_options(vespeech PRIVATE -Wl,--gc-sections -Wl,--exclude-libs,ALL)
target_link_libraries(vespeech PRIVATE ggml)
if (ANDROID)
    find_library(LOG_LIB log)
    target_link_libraries(vespeech PRIVATE ${LOG_LIB})
    target_link_libraries(vemp3 ${LOG_LIB})
endif()
# endregion

# region Bildinterpolation (RIFE über ncnn)
# ncnn wird als fertig gebaute Android-Bibliothek (offizielles Release, Prüfsumme fest) einmalig
# heruntergeladen und in engine/android/.ncnn zwischengespeichert.
set(NCNN_VERSION 20240820)
set(NCNN_PACKAGE ncnn-${NCNN_VERSION}-android-vulkan)
set(NCNN_SHA256 c1a3d9128139237ae1a7d3019a10e8eba5af8fda514b69544f85102244d90613)
get_filename_component(NCNN_CACHE ${CMAKE_CURRENT_SOURCE_DIR}/../../../.ncnn ABSOLUTE)
file(MAKE_DIRECTORY ${NCNN_CACHE})
file(LOCK ${NCNN_CACHE}/download.lock GUARD PROCESS TIMEOUT 900)
if (NOT EXISTS ${NCNN_CACHE}/${NCNN_PACKAGE}/${ANDROID_ABI}/lib/cmake/ncnn/ncnnConfig.cmake)
    message(STATUS "Lade ${NCNN_PACKAGE}.zip")
    file(DOWNLOAD https://github.com/Tencent/ncnn/releases/download/${NCNN_VERSION}/${NCNN_PACKAGE}.zip
        ${NCNN_CACHE}/${NCNN_PACKAGE}.zip EXPECTED_HASH SHA256=${NCNN_SHA256} TLS_VERIFY ON SHOW_PROGRESS)
    file(ARCHIVE_EXTRACT INPUT ${NCNN_CACHE}/${NCNN_PACKAGE}.zip DESTINATION ${NCNN_CACHE})
    file(REMOVE ${NCNN_CACHE}/${NCNN_PACKAGE}.zip)
endif()
file(LOCK ${NCNN_CACHE}/download.lock RELEASE)
set(ncnn_DIR ${NCNN_CACHE}/${NCNN_PACKAGE}/${ANDROID_ABI}/lib/cmake/ncnn)
find_package(ncnn REQUIRED)

# Rechenkerne (GLSL) als Text einbetten; ncnn übersetzt sie zur Laufzeit nach SPIR-V
set(RIFE_DIR ${CMAKE_CURRENT_SOURCE_DIR}/third_party/rife)
set(RIFE_HEX_DIR ${CMAKE_CURRENT_BINARY_DIR}/rife_shaders)
file(MAKE_DIRECTORY ${RIFE_HEX_DIR})
set(RIFE_HEX)
foreach (shader rife_preproc rife_postproc rife_preproc_tta rife_postproc_tta rife_flow_tta_avg rife_v2_flow_tta_avg
        rife_v4_flow_tta_avg rife_flow_tta_temporal_avg rife_v2_flow_tta_temporal_avg rife_v4_flow_tta_temporal_avg
        rife_out_tta_temporal_avg rife_v4_timestep rife_v4_timestep_tta warp warp_pack4 warp_pack8)
    set(out ${RIFE_HEX_DIR}/${shader}.comp.hex.h)
    add_custom_command(OUTPUT ${out}
        COMMAND ${CMAKE_COMMAND} -DSHADER_SRC=${RIFE_DIR}/${shader}.comp -DSHADER_COMP_HEADER=${out} -P ${RIFE_DIR}/generate_shader_comp_header.cmake
        DEPENDS ${RIFE_DIR}/${shader}.comp ${RIFE_DIR}/generate_shader_comp_header.cmake
        VERBATIM)
    list(APPEND RIFE_HEX ${out})
endforeach()

add_library(vevfi SHARED vfi/vfi_jni.cpp vfi/vfi_core.cpp ${RIFE_DIR}/rife.cpp ${RIFE_DIR}/warp.cpp ${RIFE_HEX})
target_include_directories(vevfi PRIVATE ${RIFE_HEX_DIR} ${RIFE_DIR} vfi)
target_compile_options(vevfi PRIVATE ${OPT_FLAGS} -w -fvisibility=hidden -ffunction-sections -fdata-sections)
# OpenMP auch in vfi_core.cpp (Laufzeit dauerhaft halten, siehe keepOpenMpAlive)
set_source_files_properties(vfi/vfi_core.cpp PROPERTIES COMPILE_OPTIONS -fopenmp)
target_link_options(vevfi PRIVATE -Wl,--gc-sections -Wl,--exclude-libs,ALL)
target_link_libraries(vevfi PRIVATE ncnn)
if (ANDROID)
    target_link_libraries(vevfi PRIVATE jnigraphics ${LOG_LIB})
endif()
# endregion
