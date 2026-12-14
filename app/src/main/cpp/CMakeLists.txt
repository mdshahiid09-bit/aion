cmake_minimum_required(VERSION 3.22.1)
project(aion_llama LANGUAGES C CXX)

set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

add_subdirectory(llama.cpp llama_build EXCLUDE_FROM_ALL)

add_library(aion_llama SHARED llama_jni.cpp)

target_include_directories(aion_llama PRIVATE
    ${CMAKE_CURRENT_SOURCE_DIR}/llama.cpp/include
    ${CMAKE_CURRENT_SOURCE_DIR}/llama.cpp/ggml/include
)

target_link_libraries(aion_llama PRIVATE
    llama
    ggml
    android
    log
)
