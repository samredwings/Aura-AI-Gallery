cmake_minimum_required(VERSION 3.22.1)

project(aura_ncnn LANGUAGES CXX)

if(NOT DEFINED NCNN_ROOT OR NCNN_ROOT STREQUAL "")
    message(FATAL_ERROR "NCNN_ROOT must point to the extracted official NCNN Android package.")
endif()

if(NOT DEFINED AURA_NCNN_VERSION OR AURA_NCNN_VERSION STREQUAL "")
    message(FATAL_ERROR "AURA_NCNN_VERSION must be pinned by the Android Gradle build.")
endif()

set(ncnn_DIR "${NCNN_ROOT}/${ANDROID_ABI}/lib/cmake/ncnn" CACHE PATH "ABI-specific NCNN CMake package")
if(NOT EXISTS "${ncnn_DIR}/ncnnConfig.cmake")
    message(FATAL_ERROR "Missing NCNN CMake package for ABI ${ANDROID_ABI}: ${ncnn_DIR}")
endif()

find_package(ncnn CONFIG REQUIRED)

add_library(aura_ncnn SHARED ncnn_jni.cpp)
target_compile_features(aura_ncnn PRIVATE cxx_std_17)
target_compile_definitions(aura_ncnn PRIVATE "AURA_NCNN_VERSION=\\\"${AURA_NCNN_VERSION}\\\"")

# The exported NCNN target carries the Vulkan/glslang link dependencies and order.
target_link_libraries(aura_ncnn PRIVATE ncnn)
