cmake_minimum_required(VERSION 3.22.1)
project(explayer_taglib_bridge CXX C)

set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)
set(CMAKE_POSITION_INDEPENDENT_CODE ON)

# TagLib is built as a static library and linked into our own JNI bridge. Only the
# read path is used; no TagLib source file is modified.
set(BUILD_SHARED_LIBS OFF CACHE BOOL "" FORCE)
set(BUILD_TESTING OFF CACHE BOOL "" FORCE)
set(BUILD_EXAMPLES OFF CACHE BOOL "" FORCE)
set(BUILD_BINDINGS OFF CACHE BOOL "" FORCE)
set(BUILD_FRAMEWORK OFF CACHE BOOL "" FORCE)
set(ENABLE_CCACHE OFF CACHE BOOL "" FORCE)
set(WITH_ZLIB ON CACHE BOOL "" FORCE)

add_subdirectory(third_party/taglib EXCLUDE_FROM_ALL)

add_library(taglib_bridge SHARED taglib_bridge.cpp)
target_include_directories(taglib_bridge PRIVATE
    third_party/taglib
    third_party/taglib/taglib
    third_party/taglib/taglib/toolkit
    third_party/taglib/taglib/mpeg
    third_party/taglib/taglib/mpeg/id3v2
    third_party/taglib/taglib/mpeg/id3v2/frames
    third_party/taglib/taglib/mpeg/id3v1
    third_party/taglib/taglib/ape
    third_party/taglib/taglib/asf
    third_party/taglib/taglib/dsdiff
    third_party/taglib/taglib/dsf
    third_party/taglib/taglib/flac
    third_party/taglib/taglib/it
    third_party/taglib/taglib/matroska
    third_party/taglib/taglib/matroska/ebml
    third_party/taglib/taglib/mod
    third_party/taglib/taglib/mpc
    third_party/taglib/taglib/mp4
    third_party/taglib/taglib/ogg
    third_party/taglib/taglib/ogg/flac
    third_party/taglib/taglib/ogg/opus
    third_party/taglib/taglib/ogg/speex
    third_party/taglib/taglib/ogg/vorbis
    third_party/taglib/taglib/riff
    third_party/taglib/taglib/riff/aiff
    third_party/taglib/taglib/riff/wav
    third_party/taglib/taglib/s3m
    third_party/taglib/taglib/shorten
    third_party/taglib/taglib/trueaudio
    third_party/taglib/taglib/wavpack
    third_party/taglib/taglib/xm
    ${CMAKE_CURRENT_BINARY_DIR}/third_party/taglib
)
target_link_libraries(taglib_bridge PRIVATE tag android log)
target_link_options(taglib_bridge PRIVATE "-Wl,-z,max-page-size=16384")