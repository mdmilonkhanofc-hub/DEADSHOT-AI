cmake_minimum_required(VERSION 3.31.6)
project("ai-chat" VERSION 1.0.0 LANGUAGES C CXX)
set(CMAKE_C_STANDARD 11)
set(CMAKE_C_STANDARD_REQUIRED ON)
set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

if(NOT ANDROID)
    message(FATAL_ERROR "The DEADSHOT local inference library must be cross-compiled with the Android NDK.")
endif()

if(ANDROID_ABI STREQUAL "arm64-v8a")
    set(GGML_SYSTEM_ARCH "ARM")
    set(TINYASR_TRIPLE "aarch64-linux-android")
elseif(ANDROID_ABI STREQUAL "x86_64")
    set(GGML_SYSTEM_ARCH "x86")
    set(TINYASR_TRIPLE "x86_64-linux-android")
else()
    message(FATAL_ERROR "Unsupported DEADSHOT Android ABI: ${ANDROID_ABI}.")
endif()

set(LLAMA_SRC_CANDIDATES
    "${CMAKE_CURRENT_LIST_DIR}/../../../../.ci/llama.cpp"
    "${CMAKE_CURRENT_LIST_DIR}/../../../../llama.cpp"
    "${CMAKE_CURRENT_LIST_DIR}/../../../../../../llama.cpp"
)
set(LLAMA_SRC "")
foreach(candidate IN LISTS LLAMA_SRC_CANDIDATES)
    if(EXISTS "${candidate}/CMakeLists.txt")
        get_filename_component(LLAMA_SRC "${candidate}" REALPATH)
        break()
    endif()
endforeach()
if(LLAMA_SRC STREQUAL "")
    message(FATAL_ERROR "Pinned llama.cpp source was not prepared.")
endif()

set(TINYASR_ROOT "${CMAKE_CURRENT_LIST_DIR}/../../../../.ci/tinyasr")
set(TINYASR_LIBRARY "${TINYASR_ROOT}/target/${TINYASR_TRIPLE}/release/libtinyasr.a")
if(NOT EXISTS "${TINYASR_ROOT}/include/tinyasr.h" OR NOT EXISTS "${TINYASR_LIBRARY}")
    message(FATAL_ERROR "Pinned TinyASR headers or Android static library are missing; run the TinyASR preparation step.")
endif()

set(LLAMA_BUILD_TESTS OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_EXAMPLES OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_SERVER OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_TOOLS OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_COMMON ON CACHE BOOL "" FORCE)
set(LLAMA_BUILD_MTMD OFF CACHE BOOL "" FORCE)
set(MTMD_VIDEO OFF CACHE BOOL "" FORCE)
set(LLAMA_OPENSSL OFF CACHE BOOL "" FORCE)
set(GGML_NATIVE OFF CACHE BOOL "" FORCE)
set(GGML_OPENMP OFF CACHE BOOL "" FORCE)
set(GGML_LLAMAFILE OFF CACHE BOOL "" FORCE)
set(GGML_CPU_KLEIDIAI OFF CACHE BOOL "" FORCE)
set(GGML_BACKEND_DL ON CACHE BOOL "" FORCE)
set(GGML_CPU_ALL_VARIANTS ON CACHE BOOL "" FORCE)
set(GGML_OPENMP OFF)

add_subdirectory("${LLAMA_SRC}" "${CMAKE_CURRENT_BINARY_DIR}/build-llama")
add_library(tinyasr STATIC IMPORTED GLOBAL)
set_target_properties(tinyasr PROPERTIES IMPORTED_LOCATION "${TINYASR_LIBRARY}")

add_library(ai-chat SHARED ai_chat.cpp TinyAsrBridge.cpp)
target_compile_definitions(ai-chat PRIVATE
    GGML_SYSTEM_ARCH=${GGML_SYSTEM_ARCH}
    GGML_CPU_KLEIDIAI=$<BOOL:${GGML_CPU_KLEIDIAI}>
    GGML_OPENMP=$<BOOL:${GGML_OPENMP}>
)
target_include_directories(ai-chat PRIVATE
    "${LLAMA_SRC}" "${LLAMA_SRC}/common" "${LLAMA_SRC}/include"
    "${LLAMA_SRC}/ggml/include" "${LLAMA_SRC}/ggml/src"
    "${TINYASR_ROOT}/include"
)
target_link_libraries(ai-chat PRIVATE llama llama-common tinyasr android log dl m)
