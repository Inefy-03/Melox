cmake_minimum_required(VERSION 3.22.1)
project(MeloxBeatNet LANGUAGES CXX ASM)

add_library(beatnet_native SHARED beatnet_native.cpp beatnet_weights.S jni_bridge.cpp)
target_compile_features(beatnet_native PRIVATE cxx_std_17)
target_compile_options(beatnet_native PRIVATE $<$<COMPILE_LANGUAGE:CXX>:-O3>)
target_include_directories(beatnet_native PRIVATE ${CMAKE_CURRENT_SOURCE_DIR})
set_property(SOURCE beatnet_weights.S PROPERTY OBJECT_DEPENDS ${CMAKE_CURRENT_SOURCE_DIR}/beatnet_weights.bin)
