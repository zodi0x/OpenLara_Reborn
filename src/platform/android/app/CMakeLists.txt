cmake_minimum_required(VERSION 3.22.1)
project(OpenLaraReborn LANGUAGES C CXX)

set(CMAKE_C_FLAGS "${CMAKE_C_FLAGS} -Wall")
set(CMAKE_CXX_FLAGS "${CMAKE_CXX_FLAGS} -DANDROID -std=c++11 -fno-rtti -fno-exceptions -fvisibility=hidden -Wall -Wno-invalid-source-encoding")

add_library( game SHARED
             src/main/cpp/main.cpp
             ../../../libs/stb_vorbis/stb_vorbis.c
             ../../../libs/minimp3/minimp3.cpp
             ../../../libs/tinf/tinflate.c
             )

target_include_directories(game PRIVATE ../../../)

target_link_options(game PRIVATE "-Wl,-z,max-page-size=16384")

target_link_libraries(game GLESv3 OpenSLES log)