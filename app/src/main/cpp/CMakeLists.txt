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
elseif(ANDROID_ABI STREQUAL "x86_64")
    set(GGML_SYSTEM_ARCH "x86")
else()
    message(FATAL_ERROR "Unsupported DEADSHOT local inference ABI: ${ANDROID_ABI}. Supported ABIs are arm64-v8a and x86_64.")
endif()

# The active reconstructed app builds from the repository root, while the
# legacy recovery path builds from .ci/incoming/<project>. The pinned source is
# prepared once at repository-root/.ci/llama.cpp; resolve it from either layout.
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
    message(FATAL_ERROR
        "Pinned llama.cpp source was not prepared. Searched repository-root .ci/llama.cpp, repository-root llama.cpp, and the legacy project-relative fallback."
    )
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

add_library(ai-chat SHARED ai_chat.cpp)

target_compile_definitions(ai-chat PRIVATE
    GGML_SYSTEM_ARCH=${GGML_SYSTEM_ARCH}
    GGML_CPU_KLEIDIAI=$<BOOL:${GGML_CPU_KLEIDIAI}>
    GGML_OPENMP=$<BOOL:${GGML_OPENMP}>
)

target_include_directories(ai-chat PRIVATE
    "${LLAMA_SRC}"
    "${LLAMA_SRC}/common"
    "${LLAMA_SRC}/include"
    "${LLAMA_SRC}/ggml/include"
    "${LLAMA_SRC}/ggml/src"
)

target_link_libraries(ai-chat PRIVATE
    llama
    llama-common
    android
    log
)

 
# GPL-3.0-or-later eSpeak NG native phonemizer. CI fetches the exact source revision
# and its license/corresponding-source notice before the Android build.
set(ESPEAK_SRC_CANDIDATES "${CMAKE_CURRENT_LIST_DIR}/../../../../.ci/espeak-ng")
set(ESPEAK_SRC "")
foreach(candidate IN LISTS ESPEAK_SRC_CANDIDATES)
    if(EXISTS "${candidate}/CMakeLists.txt")
        get_filename_component(ESPEAK_SRC "${candidate}" REALPATH)
        break()
    endif()
endforeach()
if(ESPEAK_SRC STREQUAL "")
    message(FATAL_ERROR "Pinned eSpeak NG source is missing; CI must prepare .ci/espeak-ng.")
endif()

set(BUILD_SHARED_LIBS OFF CACHE BOOL "" FORCE)
set(ENABLE_TESTS OFF CACHE BOOL "" FORCE)
set(COMPILE_INTONATIONS OFF CACHE BOOL "" FORCE)
set(USE_ASYNC OFF CACHE BOOL "" FORCE)
set(USE_MBROLA OFF CACHE BOOL "" FORCE)
set(USE_LIBSONIC OFF CACHE BOOL "" FORCE)
set(USE_LIBPCAUDIO OFF CACHE BOOL "" FORCE)
set(USE_SPEECHPLAYER OFF CACHE BOOL "" FORCE)
set(BUILD_NVDA_ADDON OFF CACHE BOOL "" FORCE)

# eSpeak NG generates phoneme data by executing its CLI during CMake build.
# Android executables cannot run on the Linux CI host, so CI builds this same
# pinned source revision as a host-native tool and supplies it as NATIVEBUILD.
set(NATIVEBUILD "${CMAKE_CURRENT_LIST_DIR}/../../../../.ci/espeak-ng-host/src/espeak-ng"
    CACHE FILEPATH "Host-native eSpeak NG data compiler" FORCE)
if(CMAKE_CROSSCOMPILING AND NOT EXISTS "${NATIVEBUILD}")
    message(FATAL_ERROR "Pinned host-native eSpeak NG compiler is missing: ${NATIVEBUILD}")
endif()

add_subdirectory("${ESPEAK_SRC}" "${CMAKE_CURRENT_BINARY_DIR}/build-espeak-ng" EXCLUDE_FROM_ALL)

add_library(deadshot_espeak SHARED deadshot_espeak.c)
target_include_directories(deadshot_espeak PRIVATE "${ESPEAK_SRC}/src/include")
target_link_libraries(deadshot_espeak PRIVATE espeak-ng log)
