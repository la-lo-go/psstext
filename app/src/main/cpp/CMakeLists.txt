cmake_minimum_required(VERSION 3.22)
project(psstext_whistle C CXX)

# NEEDLE_DIR comes from Gradle: the pinned Needle engine (header and one static library for each ABI).
add_library(needle STATIC IMPORTED)
set_target_properties(needle PROPERTIES IMPORTED_LOCATION ${NEEDLE_DIR}/${ANDROID_ABI}/libneedle.a)

add_library(whistle_jni SHARED whistle_jni.c)
target_include_directories(whistle_jni PRIVATE ${NEEDLE_DIR})
# The engine is C++. Link with the C++ driver so that the static C++ runtime comes in.
set_target_properties(whistle_jni PROPERTIES LINKER_LANGUAGE CXX)
target_link_libraries(whistle_jni needle log m)
target_link_options(whistle_jni PRIVATE "-Wl,--exclude-libs,ALL")
