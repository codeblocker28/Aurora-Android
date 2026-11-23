cmake_minimum_required(VERSION 3.22.1)
project(aurora_audio)

add_library(aurora_audio SHARED pcm_integrity.cpp)
find_library(log-lib log)
target_link_libraries(aurora_audio ${log-lib})

# To enable the libFLAC decoder bridge, vendor a compatible libFLAC source/build under
# app/src/main/cpp/third_party/libflac and add its target here. It is intentionally not
# fetched during builds: releases must pin and review the source, license, and checksums.
