cmake_minimum_required(VERSION 3.22)
project(folia LANGUAGES C CXX)

# ---------------------------------------------------------------------------
# 双形态构建：
#   Android  —— Gradle externalNativeBuild 驱动，产出 libfolia.so（8F.2/8F.3）
#   Host     —— 桌面编译引擎核心 + 单测，CI 与本地不必装 NDK 即可验证 DSP/解码
# 目标切分只按"依赖方向"划，不按功能堆砌：
#   rt/model  ← dsp ← core ← bridge        （箭头只能单向，反向引用视为架构错误）
#   decode/   ← core（只经由 decode/audio_source.h 这一个接口）
# ---------------------------------------------------------------------------

set(CMAKE_CXX_STANDARD 20)
set(CMAKE_CXX_STANDARD_REQUIRED ON)
set(CMAKE_CXX_EXTENSIONS OFF)
set(CMAKE_POSITION_INDEPENDENT_CODE ON)

if(NOT CMAKE_BUILD_TYPE AND NOT CMAKE_CONFIGURATION_TYPES)
  set(CMAKE_BUILD_TYPE Release CACHE STRING "" FORCE)
endif()

if(ANDROID)
  set(FOLIA_IS_HOST OFF)
else()
  set(FOLIA_IS_HOST ON)
endif()
option(FOLIA_BUILD_TESTS "Build host-side unit tests" ${FOLIA_IS_HOST})
option(FOLIA_ENABLE_DR_LIBS "WAV/FLAC/MP3 via dr_libs (zero-dependency)" ON)
option(FOLIA_ENABLE_FFMPEG "Extra formats via system FFmpeg (aac/m4a/ogg/opus...)" ON)

add_library(folia_warnings INTERFACE)
if(MSVC)
  target_compile_options(folia_warnings INTERFACE /W4)
else()
  target_compile_options(folia_warnings INTERFACE -Wall -Wextra -Wpedantic -Wshadow)
endif()

# --- 第三方：单文件解码库 ----------------------------------------------------
set(FOLIA_DR_LIBS_DIR ${CMAKE_CURRENT_SOURCE_DIR}/third_party/dr_libs)
add_library(folia_dr_libs STATIC src/main/cpp/third_party/dr_libs_impl.cc)
target_include_directories(folia_dr_libs PUBLIC ${FOLIA_DR_LIBS_DIR})
# 第三方代码不参与我们的警告策略：出问题要能一眼看见自己的代码
if(NOT MSVC)
  target_compile_options(folia_dr_libs PRIVATE -w)
endif()

# --- FFmpeg（可选，宿主/桌面用；Android 需自行提供预编译产物）-----------------
set(FOLIA_HAVE_FFMPEG OFF)
if(FOLIA_ENABLE_FFMPEG AND NOT ANDROID)
  find_package(PkgConfig QUIET)
  if(PkgConfig_FOUND)
    pkg_check_modules(FFMPEG QUIET IMPORTED_TARGET libavformat libavcodec libswresample libavutil)
    if(FFMPEG_FOUND)
      set(FOLIA_HAVE_FFMPEG ON)
    endif()
  endif()
endif()
if(FOLIA_HAVE_FFMPEG)
  message(STATUS "folia: FFmpeg found, enabling fallback decoder")
elseif(FOLIA_ENABLE_FFMPEG)
  message(STATUS "folia: FFmpeg not found, only WAV/FLAC/MP3 enabled")
endif()

# --- 引擎核心：纯标准库 + 解码库，零 Android 依赖，可被单测直接链接 -----------
set(FOLIA_CORE_SOURCES
  src/main/cpp/diag/log.cc
  src/main/cpp/model/prescription.cc
  src/main/cpp/model/prescription_codec.cc
  src/main/cpp/dsp/registry.cc
  src/main/cpp/dsp/biquad.cc
  src/main/cpp/dsp/chain.cc
  src/main/cpp/dsp/modules/gain.cc
  src/main/cpp/dsp/modules/peq.cc
  src/main/cpp/dsp/modules/width.cc
  src/main/cpp/dsp/modules/tone.cc
  src/main/cpp/dsp/modules/crossfeed.cc
  src/main/cpp/dsp/modules/loudness.cc
  src/main/cpp/dsp/modules/matrix.cc
  src/main/cpp/dsp/modules/limiter.cc
  src/main/cpp/dsp/modules/dither.cc
  src/main/cpp/core/audio_pump.cc
  src/main/cpp/core/player_core.cc
  src/main/cpp/lyric/lrc.cc
  src/main/cpp/bridge/engine_facade.cc
  src/main/cpp/decode/file_source.cc
)
if(FOLIA_ENABLE_DR_LIBS)
  list(APPEND FOLIA_CORE_SOURCES src/main/cpp/decode/decoders/dr_libs_decoders.cc)
endif()
if(FOLIA_HAVE_FFMPEG)
  list(APPEND FOLIA_CORE_SOURCES src/main/cpp/decode/decoders/ffmpeg_decoder.cc)
endif()
# Android 平台解码器：MediaExtractor + MediaCodec（系统库，由 NDK 提供）
if(ANDROID)
  list(APPEND FOLIA_CORE_SOURCES src/main/cpp/decode/decoders/mediacodec_decoder.cc)
endif()
# 注册表永远参与编译：它自己用宏决定表里有哪些项，上层永远只调 open_decoder()
list(APPEND FOLIA_CORE_SOURCES src/main/cpp/decode/decoder_registry.cc)

add_library(folia_core STATIC ${FOLIA_CORE_SOURCES})
target_include_directories(folia_core PUBLIC src/main/cpp)
target_link_libraries(folia_core PUBLIC folia_warnings)
target_compile_definitions(folia_core PUBLIC FOLIA_ENGINE_VERSION="0.1.0")
if(FOLIA_ENABLE_DR_LIBS)
  target_compile_definitions(folia_core PUBLIC FOLIA_WITH_DR_LIBS=1)
  target_link_libraries(folia_core PRIVATE folia_dr_libs)
endif()
if(FOLIA_HAVE_FFMPEG)
  target_compile_definitions(folia_core PUBLIC FOLIA_WITH_FFMPEG=1)
  target_link_libraries(folia_core PRIVATE PkgConfig::FFMPEG)
endif()
if(ANDROID)
  target_compile_definitions(folia_core PUBLIC FOLIA_WITH_MEDIACODEC=1)
  # mediandk 自 API 21 起可用；NDK 直接提供，无需额外依赖
  target_link_libraries(folia_core PRIVATE mediandk)
endif()

# --- Android 专属：JNI 入口 + Oboe 输出 -------------------------------------
# Oboe 走 Maven 的 prefab 包（com.google.oboe:oboe），不引 vcpkg、不手搓预编译。
if(ANDROID)
  find_package(oboe REQUIRED CONFIG)
  find_library(LOG_LIB log REQUIRED)
  add_library(folia SHARED
    src/main/cpp/sink/oboe_sink.cc
    src/main/cpp/bridge/jni_entry.cc
  )
  target_compile_definitions(folia PRIVATE FOLIA_WITH_OBOE=1)
  # 关键：平台 sink 的装配点在 bridge/engine_facade.cc，而它属于 folia_core。
  # 定义必须 PUBLIC 传过去，否则 core 里看不到这个宏，会静默装配 NullSink ——
  # 表现就是"编译链接全通过、播放中却没有声音"。
  target_compile_definitions(folia_core PUBLIC FOLIA_WITH_OBOE=1)
  target_link_libraries(folia PRIVATE folia_core oboe::oboe ${LOG_LIB} android)
endif()

if(FOLIA_BUILD_TESTS)
  enable_testing()
  add_subdirectory(tests)
endif()
