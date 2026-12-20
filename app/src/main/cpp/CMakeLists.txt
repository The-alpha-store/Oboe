cmake_minimum_required(VERSION 3.22.1)

project("decklab_audio" LANGUAGES CXX)

set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

find_package(oboe REQUIRED CONFIG)

add_library(
    decklab_audio
    SHARED
    Deck.cpp
    DeckFx.cpp
    SamplePlayer.cpp
    AudioEngine.cpp
    TrackAnalyzer.cpp
    jni_bridge.cpp
)

target_include_directories(
    decklab_audio
    PRIVATE
    ${CMAKE_CURRENT_SOURCE_DIR}
)

target_compile_options(
    decklab_audio
    PRIVATE
    -O3
    -Wall
    -Wextra
    -Wno-unused-parameter
    -ffast-math
)

target_link_options(
    decklab_audio
    PRIVATE
    -Wl,-z,max-page-size=16384
)

find_library(log-lib log)

target_link_libraries(
    decklab_audio
    PRIVATE
    oboe::oboe
    ${log-lib}
)
