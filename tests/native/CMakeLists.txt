cmake_minimum_required(VERSION 3.22.1)
project(aurora_native_decoder_validation LANGUAGES C CXX)

find_package(Python3 REQUIRED COMPONENTS Interpreter)
set(BUILD_CXXLIBS OFF CACHE BOOL "" FORCE)
set(BUILD_PROGRAMS OFF CACHE BOOL "" FORCE)
set(BUILD_EXAMPLES OFF CACHE BOOL "" FORCE)
set(BUILD_TESTING OFF CACHE BOOL "" FORCE)
set(BUILD_MICROBENCH OFF CACHE BOOL "" FORCE)
set(BUILD_DOCS OFF CACHE BOOL "" FORCE)
set(WITH_OGG OFF CACHE BOOL "" FORCE)
set(WITH_ASM OFF CACHE BOOL "" FORCE)
set(INSTALL_MANPAGES OFF CACHE BOOL "" FORCE)
set(INSTALL_PKGCONFIG_MODULES OFF CACHE BOOL "" FORCE)
set(INSTALL_CMAKE_CONFIG_MODULE OFF CACHE BOOL "" FORCE)
add_subdirectory(${CMAKE_CURRENT_LIST_DIR}/../../app/src/main/cpp/third_party/libflac libflac)

add_executable(native_flac_validation native_flac_validation.cpp ../../app/src/main/cpp/flac_decoder_core.cpp)
target_include_directories(native_flac_validation PRIVATE ../../app/src/main/cpp)
target_link_libraries(native_flac_validation PRIVATE FLAC)

set(VECTOR_DIR ${CMAKE_CURRENT_BINARY_DIR}/vectors)
add_custom_command(OUTPUT ${VECTOR_DIR}/manifest.json
    COMMAND ${Python3_EXECUTABLE} ${CMAKE_CURRENT_LIST_DIR}/../../tools/generate_flac_vectors.py ${VECTOR_DIR}
    DEPENDS ${CMAKE_CURRENT_LIST_DIR}/../../tools/generate_flac_vectors.py
    VERBATIM)
add_custom_target(generate_vectors DEPENDS ${VECTOR_DIR}/manifest.json)
add_dependencies(native_flac_validation generate_vectors)
enable_testing()
add_test(NAME native_flac_validation COMMAND native_flac_validation ${VECTOR_DIR})
