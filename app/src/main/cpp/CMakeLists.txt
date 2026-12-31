cmake_minimum_required(VERSION 3.22.1)
project(mini_tiny_asr LANGUAGES C)

add_library(tinyasr STATIC IMPORTED)
set_target_properties(tinyasr PROPERTIES
    IMPORTED_LOCATION "${CMAKE_CURRENT_SOURCE_DIR}/prebuilt/libtinyasr.a")
add_library(minitinyasr SHARED tinyasr_jni.c)
target_link_libraries(minitinyasr PRIVATE tinyasr log m dl)
target_link_options(minitinyasr PRIVATE "-Wl,-z,max-page-size=16384")

if(RIME_SDK)
    add_library(minirime SHARED rime_jni.c)
    target_include_directories(minirime PRIVATE "${RIME_SDK}/include")
    # The supplied shared objects are packaged by the jniLibs source set.
    # Resolve librime at runtime so the bridge does not package another copy.
    target_link_libraries(minirime PRIVATE dl)
    target_link_options(minirime PRIVATE "-Wl,-z,max-page-size=16384")
endif()
