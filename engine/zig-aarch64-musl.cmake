# CMake toolchain: cross-compile for 64-bit ARM phones with Zig's bundled clang and musl.
# The result is a fully static Linux program, which Android runs fine.
set(CMAKE_SYSTEM_NAME Linux)
set(CMAKE_SYSTEM_PROCESSOR aarch64)
set(CMAKE_C_COMPILER   ${CMAKE_CURRENT_LIST_DIR}/tools/zcc)
set(CMAKE_CXX_COMPILER ${CMAKE_CURRENT_LIST_DIR}/tools/zcxx)
set(CMAKE_AR           ${CMAKE_CURRENT_LIST_DIR}/tools/zar)
set(CMAKE_RANLIB       ${CMAKE_CURRENT_LIST_DIR}/tools/zranlib)
set(SAHAYAK_STATIC ON)
