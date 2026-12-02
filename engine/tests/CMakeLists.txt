add_executable(folia_tests
  test_main.cc
  test_rt.cc
  test_dsp.cc
  test_lyric.cc
  test_core.cc
  test_decode.cc
  test_prescription_codec.cc
)

target_link_libraries(folia_tests PRIVATE folia_core)
target_include_directories(folia_tests PRIVATE ${CMAKE_CURRENT_SOURCE_DIR})

find_package(Threads REQUIRED)
target_link_libraries(folia_tests PRIVATE Threads::Threads)

# 解码素材：构建时用 ffmpeg 生成（不把二进制塞进仓库）。没有 ffmpeg 时只用自造 WAV。
find_program(FOLIA_FFMPEG_CLI ffmpeg)
if(FOLIA_FFMPEG_CLI)
  set(FOLIA_ASSET_DIR ${CMAKE_CURRENT_BINARY_DIR}/assets)
  file(MAKE_DIRECTORY ${FOLIA_ASSET_DIR})
  set(FOLIA_TONE "sine=frequency=440:sample_rate=48000:duration=0.5")
  foreach(spec "flac|-c:a flac|tone.flac" "mp3|-c:a libmp3lame -b:a 192k|tone.mp3" "m4a|-c:a aac -b:a 192k|tone.m4a")
    string(REPLACE "|" ";" parts "${spec}")
    list(GET parts 0 label)
    list(GET parts 1 codec_args)
    list(GET parts 2 filename)
    separate_arguments(codec_args_list UNIX_COMMAND "${codec_args}")
    execute_process(
      COMMAND ${FOLIA_FFMPEG_CLI} -y -loglevel error -f lavfi -i ${FOLIA_TONE} -ac 2
              ${codec_args_list} ${FOLIA_ASSET_DIR}/${filename}
      RESULT_VARIABLE generated)
    if(NOT generated EQUAL 0)
      message(STATUS "folia tests: 生成 ${filename} 失败（该格式用例将跳过）")
    endif()
  endforeach()
  target_compile_definitions(folia_tests PRIVATE FOLIA_TEST_ASSET_DIR="${FOLIA_ASSET_DIR}")
endif()

add_test(NAME folia_tests COMMAND folia_tests)
