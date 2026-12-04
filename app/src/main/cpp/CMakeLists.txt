cmake_minimum_required(VERSION 3.22.1)
project(nucleo_llama LANGUAGES C CXX)

set(CMAKE_CXX_STANDARD 20)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

option(NUCLEO_ENABLE_VULKAN "Habilitar backend Vulkan no ggml/ik_llama.cpp" OFF)
option(NUCLEO_ENABLE_MTMD "Compilar suporte multimodal (libmtmd) para imagens" ON)
option(NUCLEO_ENABLE_IQK_FA_ALL_QUANTS "Compilar FlashAttention IQK para todos os tipos de KV quantizado (aumenta muito RAM/tempo de build)" OFF)

# Limita concorrência do Ninja para evitar OOM em CI (~15 GB RAM + 6 GB swap):
# 3 jobs paralelos quando FA_ALL_QUANTS=OFF (seguro com swap) e 2 quando ON
if(NUCLEO_ENABLE_IQK_FA_ALL_QUANTS)
    set_property(GLOBAL PROPERTY JOB_POOLS compile=2 link=1)
else()
    set_property(GLOBAL PROPERTY JOB_POOLS compile=3 link=1)
endif()
set(CMAKE_JOB_POOL_COMPILE compile)
set(CMAKE_JOB_POOL_LINK link)

# Caminho do repositório ik_llama.cpp (passado pelo Gradle/CI via -DLLAMA_CPP_DIR=...)
if(NOT DEFINED LLAMA_CPP_DIR)
    if(EXISTS "${CMAKE_CURRENT_SOURCE_DIR}/../../../../../third_party/ik_llama.cpp/CMakeLists.txt")
        set(LLAMA_CPP_DIR "${CMAKE_CURRENT_SOURCE_DIR}/../../../../../third_party/ik_llama.cpp")
    else()
        set(LLAMA_CPP_DIR "${CMAKE_CURRENT_SOURCE_DIR}/../../../../../third_party/llama.cpp")
    endif()
endif()

if(NOT EXISTS "${LLAMA_CPP_DIR}/CMakeLists.txt")
    message(FATAL_ERROR "ik_llama.cpp não encontrado em: ${LLAMA_CPP_DIR}")
endif()

# ==============================================================================
# Configurações e otimizações de CPU para ik_llama.cpp no Android (arm64-v8a)
# ==============================================================================
set(CMAKE_BUILD_TYPE "Release" CACHE STRING "Build type" FORCE)

# 1. Cross-compilation obrigatória: desabilita -march=native do host x86_64
set(GGML_NATIVE OFF CACHE BOOL "" FORCE)

# 2. Threading: desabilita OpenMP para evitar dependência de libomp.so ausente
#    no sistema Android; utiliza o threadpool nativo leve do ggml.
set(GGML_OPENMP OFF CACHE BOOL "" FORCE)

# 3. Otimizações CPU exclusivas do ik_llama.cpp (IQK matmul + Flash Attention baseline; FA para todos quants é opcional)
set(GGML_IQK_MUL_MAT ON CACHE BOOL "" FORCE)
if(NUCLEO_ENABLE_IQK_FA_ALL_QUANTS)
    set(GGML_IQK_FA_ALL_QUANTS ON CACHE BOOL "" FORCE)
else()
    set(GGML_IQK_FA_ALL_QUANTS OFF CACHE BOOL "" FORCE)
endif()

# 4. ISA alvo armv8.2-a+dotprod+fp16 + KleidiAI (quando disponível no fork)
#    android.toolchain.cmake define CMAKE_*_FLAGS_* como variáveis normais (que sombreiam CACHE),
#    então atualizamos as variáveis normais, o cache, GGML_ARCH_FLAGS e add_compile_options.
if(ANDROID_ABI STREQUAL "arm64-v8a")
    set(GGML_CPU_KLEIDIAI ON CACHE BOOL "" FORCE)
    set(GGML_CPU_ARM_ARCH "armv8.2-a+dotprod+fp16" CACHE STRING "" FORCE)
    set(GGML_ARCH_FLAGS "-march=armv8.2-a+dotprod+fp16" CACHE STRING "" FORCE)
    set(GGML_ARCH_FLAGS "-march=armv8.2-a+dotprod+fp16")
    add_compile_options(-march=armv8.2-a+dotprod+fp16)

    if(NOT CMAKE_C_FLAGS MATCHES "armv8\\.2-a\\+dotprod")
        string(APPEND CMAKE_C_FLAGS " -march=armv8.2-a+dotprod+fp16")
    endif()
    if(NOT CMAKE_CXX_FLAGS MATCHES "armv8\\.2-a\\+dotprod")
        string(APPEND CMAKE_CXX_FLAGS " -march=armv8.2-a+dotprod+fp16")
    endif()
    set(CMAKE_C_FLAGS "${CMAKE_C_FLAGS}" CACHE STRING "" FORCE)
    set(CMAKE_CXX_FLAGS "${CMAKE_CXX_FLAGS}" CACHE STRING "" FORCE)

    set(CMAKE_C_FLAGS_DEBUG "-O3 -DNDEBUG -march=armv8.2-a+dotprod+fp16" CACHE STRING "" FORCE)
    set(CMAKE_CXX_FLAGS_DEBUG "-O3 -DNDEBUG -march=armv8.2-a+dotprod+fp16" CACHE STRING "" FORCE)
    set(CMAKE_C_FLAGS_RELEASE "-O3 -DNDEBUG -march=armv8.2-a+dotprod+fp16" CACHE STRING "" FORCE)
    set(CMAKE_CXX_FLAGS_RELEASE "-O3 -DNDEBUG -march=armv8.2-a+dotprod+fp16" CACHE STRING "" FORCE)
    set(CMAKE_C_FLAGS_DEBUG "-O3 -DNDEBUG -march=armv8.2-a+dotprod+fp16")
    set(CMAKE_CXX_FLAGS_DEBUG "-O3 -DNDEBUG -march=armv8.2-a+dotprod+fp16")
    set(CMAKE_C_FLAGS_RELEASE "-O3 -DNDEBUG -march=armv8.2-a+dotprod+fp16")
    set(CMAKE_CXX_FLAGS_RELEASE "-O3 -DNDEBUG -march=armv8.2-a+dotprod+fp16")
else()
    set(GGML_CPU_KLEIDIAI OFF CACHE BOOL "" FORCE)
    set(CMAKE_C_FLAGS_DEBUG "-O3 -DNDEBUG" CACHE STRING "" FORCE)
    set(CMAKE_CXX_FLAGS_DEBUG "-O3 -DNDEBUG" CACHE STRING "" FORCE)
    set(CMAKE_C_FLAGS_RELEASE "-O3 -DNDEBUG" CACHE STRING "" FORCE)
    set(CMAKE_CXX_FLAGS_RELEASE "-O3 -DNDEBUG" CACHE STRING "" FORCE)
endif()

# 5. Habilita 'common' (parser Jinja/minja em chat.h) e desativa backends/binários não usados
set(GGML_LLAMAFILE OFF CACHE BOOL "" FORCE)
set(GGML_OPENCL OFF CACHE BOOL "" FORCE)
set(GGML_HEXAGON OFF CACHE BOOL "" FORCE)
set(GGML_CUDA OFF CACHE BOOL "" FORCE)
set(GGML_BLAS OFF CACHE BOOL "" FORCE)
set(GGML_RPC OFF CACHE BOOL "" FORCE)
set(GGML_BACKEND_DL OFF CACHE BOOL "" FORCE)
set(GGML_CPU_ALL_VARIANTS OFF CACHE BOOL "" FORCE)
set(LLAMA_CURL OFF CACHE BOOL "" FORCE)
set(LLAMA_OPENSSL OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_COMMON ON CACHE BOOL "" FORCE)
if(NUCLEO_ENABLE_MTMD)
    set(LLAMA_BUILD_MTMD ON CACHE BOOL "" FORCE)
else()
    set(LLAMA_BUILD_MTMD OFF CACHE BOOL "" FORCE)
endif()
set(LLAMA_BUILD_TESTS OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_EXAMPLES OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_SERVER OFF CACHE BOOL "" FORCE)
set(LLAMA_BUILD_TOOLS OFF CACHE BOOL "" FORCE)
set(BUILD_SHARED_LIBS OFF CACHE BOOL "" FORCE)

if(NUCLEO_ENABLE_VULKAN)
    set(GGML_VULKAN ON CACHE BOOL "" FORCE)
else()
    set(GGML_VULKAN OFF CACHE BOOL "" FORCE)
endif()

add_subdirectory("${LLAMA_CPP_DIR}" ik_llama.cpp EXCLUDE_FROM_ALL)

if(NUCLEO_ENABLE_MTMD AND NOT TARGET mtmd)
    if(EXISTS "${LLAMA_CPP_DIR}/examples/mtmd/CMakeLists.txt" AND EXISTS "${LLAMA_CPP_DIR}/examples/mtmd/mtmd.h")
        add_subdirectory("${LLAMA_CPP_DIR}/examples/mtmd" ik_llama_mtmd EXCLUDE_FROM_ALL)
    elseif(EXISTS "${LLAMA_CPP_DIR}/tools/mtmd/CMakeLists.txt" AND EXISTS "${LLAMA_CPP_DIR}/tools/mtmd/mtmd.h")
        add_subdirectory("${LLAMA_CPP_DIR}/tools/mtmd" ik_llama_mtmd EXCLUDE_FROM_ALL)
    endif()
endif()

set(NUCLEO_COMMON_TARGET "")
if(TARGET common)
    set(NUCLEO_COMMON_TARGET common)
elseif(TARGET llama-common)
    set(NUCLEO_COMMON_TARGET llama-common)
endif()

set(NUCLEO_MTMD_TARGET "")
set(NUCLEO_MTMD_INCLUDE_DIR "")
if(NUCLEO_ENABLE_MTMD AND TARGET mtmd)
    if(EXISTS "${LLAMA_CPP_DIR}/tools/mtmd/mtmd.h")
        set(NUCLEO_MTMD_TARGET mtmd)
        set(NUCLEO_MTMD_INCLUDE_DIR "${LLAMA_CPP_DIR}/tools/mtmd")
    elseif(EXISTS "${LLAMA_CPP_DIR}/examples/mtmd/mtmd.h")
        set(NUCLEO_MTMD_TARGET mtmd)
        set(NUCLEO_MTMD_INCLUDE_DIR "${LLAMA_CPP_DIR}/examples/mtmd")
    endif()
endif()

# Inspeciona llama.h para adaptar automaticamente assinaturas entre ik_llama.cpp e llama.cpp
set(_NUCLEO_LLAMA_H "")
if(EXISTS "${LLAMA_CPP_DIR}/include/llama.h")
    set(_NUCLEO_LLAMA_H "${LLAMA_CPP_DIR}/include/llama.h")
elseif(EXISTS "${LLAMA_CPP_DIR}/llama.h")
    set(_NUCLEO_LLAMA_H "${LLAMA_CPP_DIR}/llama.h")
endif()

set(_NUCLEO_LLAMA_DEFS "")
if(_NUCLEO_LLAMA_H)
    file(READ "${_NUCLEO_LLAMA_H}" _LLAMA_H_CONTENT)

    string(FIND "${_LLAMA_H_CONTENT}" "llama_get_memory" _IDX_MEM)
    if(NOT _IDX_MEM EQUAL -1)
        list(APPEND _NUCLEO_LLAMA_DEFS NUCLEO_HAS_LLAMA_MEMORY_API=1)
    endif()

    string(FIND "${_LLAMA_H_CONTENT}" "llama_kv_cache_clear" _IDX_KVC)
    if(NOT _IDX_KVC EQUAL -1)
        list(APPEND _NUCLEO_LLAMA_DEFS NUCLEO_HAS_KV_CACHE_CLEAR=1)
    endif()

    string(FIND "${_LLAMA_H_CONTENT}" "llama_kv_self_clear" _IDX_KVS)
    if(NOT _IDX_KVS EQUAL -1)
        list(APPEND _NUCLEO_LLAMA_DEFS NUCLEO_HAS_KV_SELF_CLEAR=1)
    endif()

    string(FIND "${_LLAMA_H_CONTENT}" "llama_model_get_vocab" _IDX_VOCAB)
    if(NOT _IDX_VOCAB EQUAL -1)
        list(APPEND _NUCLEO_LLAMA_DEFS NUCLEO_HAS_LLAMA_VOCAB_API=1)
    endif()

    string(FIND "${_LLAMA_H_CONTENT}" "llama_model_load_from_file" _IDX_MLOAD)
    if(NOT _IDX_MLOAD EQUAL -1)
        list(APPEND _NUCLEO_LLAMA_DEFS NUCLEO_HAS_MODEL_LOAD_API=1)
    endif()

    string(FIND "${_LLAMA_H_CONTENT}" "llama_model_free" _IDX_MFREE)
    if(NOT _IDX_MFREE EQUAL -1)
        list(APPEND _NUCLEO_LLAMA_DEFS NUCLEO_HAS_MODEL_FREE_API=1)
    endif()

    string(FIND "${_LLAMA_H_CONTENT}" "llama_init_from_model" _IDX_INIT)
    if(NOT _IDX_INIT EQUAL -1)
        list(APPEND _NUCLEO_LLAMA_DEFS NUCLEO_HAS_INIT_FROM_MODEL=1)
    endif()

    string(FIND "${_LLAMA_H_CONTENT}" "llama_model_chat_template" _IDX_TMPL)
    if(NOT _IDX_TMPL EQUAL -1)
        list(APPEND _NUCLEO_LLAMA_DEFS NUCLEO_HAS_MODEL_CHAT_TEMPLATE=1)
    endif()

    string(FIND "${_LLAMA_H_CONTENT}" "llama_n_ubatch" _IDX_UBATCH)
    if(NOT _IDX_UBATCH EQUAL -1)
        list(APPEND _NUCLEO_LLAMA_DEFS NUCLEO_HAS_N_UBATCH=1)
    endif()

    string(FIND "${_LLAMA_H_CONTENT}" "LLAMA_FLASH_ATTN_TYPE_ENABLED" _IDX_FA_ENUM)
    if(NOT _IDX_FA_ENUM EQUAL -1)
        list(APPEND _NUCLEO_LLAMA_DEFS NUCLEO_HAS_FLASH_ATTN_ENUM=1)
    endif()

    string(FIND "${_LLAMA_H_CONTENT}" "llama_sampler_chain_init" _IDX_SCHAIN)
    if(NOT _IDX_SCHAIN EQUAL -1)
        list(APPEND _NUCLEO_LLAMA_DEFS NUCLEO_HAS_SAMPLER_CHAIN=1)
    endif()

    string(FIND "${_LLAMA_H_CONTENT}" "llama_get_logits_ith" _IDX_LOGITS_ITH)
    if(NOT _IDX_LOGITS_ITH EQUAL -1)
        list(APPEND _NUCLEO_LLAMA_DEFS NUCLEO_HAS_LOGITS_ITH=1)
    endif()
endif()

message(STATUS "[NucleoCMake/ik_llama] CMAKE_BUILD_TYPE=${CMAKE_BUILD_TYPE} | GGML_IQK_MUL_MAT=${GGML_IQK_MUL_MAT} | GGML_IQK_FA_ALL_QUANTS=${GGML_IQK_FA_ALL_QUANTS} | GGML_ARCH_FLAGS=${GGML_ARCH_FLAGS} | GGML_CPU_ARM_ARCH=${GGML_CPU_ARM_ARCH} | GGML_CPU_KLEIDIAI=${GGML_CPU_KLEIDIAI} | COMMON=${NUCLEO_COMMON_TARGET} | MTMD=${NUCLEO_MTMD_TARGET} | DEFS=${_NUCLEO_LLAMA_DEFS}")

add_library(nucleo_llama SHARED
    nucleo_llama_jni.cpp
)

if(EXISTS "${LLAMA_CPP_DIR}/include")
    target_include_directories(nucleo_llama PRIVATE "${LLAMA_CPP_DIR}/include")
endif()

if(_NUCLEO_LLAMA_DEFS)
    target_compile_definitions(nucleo_llama PRIVATE ${_NUCLEO_LLAMA_DEFS})
endif()

if(NUCLEO_COMMON_TARGET AND EXISTS "${LLAMA_CPP_DIR}/common/chat.h")
    file(READ "${LLAMA_CPP_DIR}/common/chat.h" _CHAT_H_CONTENT)
    string(FIND "${_CHAT_H_CONTENT}" "common_chat_templates_init" _IDX_COMMON_CHAT)
    if(NOT _IDX_COMMON_CHAT EQUAL -1)
        target_include_directories(nucleo_llama PRIVATE
            "${LLAMA_CPP_DIR}/common"
            "${LLAMA_CPP_DIR}/vendor"
        )
        target_compile_definitions(nucleo_llama PRIVATE NUCLEO_HAS_LLAMA_COMMON=1)
    endif()
endif()

if(NUCLEO_MTMD_TARGET AND NUCLEO_MTMD_INCLUDE_DIR)
    target_include_directories(nucleo_llama PRIVATE
        "${NUCLEO_MTMD_INCLUDE_DIR}"
    )
    target_compile_definitions(nucleo_llama PRIVATE NUCLEO_HAS_MTMD=1)
endif()

target_compile_options(nucleo_llama PRIVATE
    -O3
    -DNDEBUG
    -fvisibility=hidden
    -ffunction-sections
    -fdata-sections
)

# Alinhamento ELF de 16 KB obrigatório para Android 15+ (NDK r28+) + gc-sections + sem build-id
target_link_options(nucleo_llama PRIVATE
    -Wl,--gc-sections
    -Wl,--build-id=none
    -Wl,-z,max-page-size=16384
)

find_library(LOG_LIB log)
find_library(ANDROID_LIB android)

target_link_libraries(nucleo_llama PRIVATE
    ${NUCLEO_MTMD_TARGET}
    llama
    ${NUCLEO_COMMON_TARGET}
    ggml
    ${ANDROID_LIB}
    ${LOG_LIB}
)
