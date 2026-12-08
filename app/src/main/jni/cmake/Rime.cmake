# SPDX-FileCopyrightText: 2015 - 2024 Rime community
#
# SPDX-License-Identifier: GPL-3.0-or-later

# 应用 Lua 5.4 Android 兼容性补丁（修复 32 位设备上 fseeko/ftello 不可用的问题）
# 对 liolib.c 中 l_fseek 配置块做条件增强，使 32 位 Android < API 24 能编译
# 使用 CMake 原生方式修补，无需依赖 git/patch
string(ASCII 10 LUA_NL)
set(LUA_LIOLIB_SRC "${CMAKE_SOURCE_DIR}/librime-lua-deps/lua5.4/liolib.c")
if(EXISTS "${LUA_LIOLIB_SRC}")
  file(READ "${LUA_LIOLIB_SRC}" LUA_LIOLIB_CONTENT)
  # 检查补丁是否已应用
  string(FIND "${LUA_LIOLIB_CONTENT}" "ANDROID" LUA_ALREADY_PATCHED)
  if(LUA_ALREADY_PATCHED EQUAL -1)
    string(FIND "${LUA_LIOLIB_CONTENT}" "#if !defined(l_fseek)" LUA_ANCHOR_POS)
    if(LUA_ANCHOR_POS GREATER -1)
      string(SUBSTRING "${LUA_LIOLIB_CONTENT}" ${LUA_ANCHOR_POS} -1 LUA_SUB_CONTENT)
      string(FIND "${LUA_SUB_CONTENT}" "#if defined(LUA_USE_POSIX)" LUA_REL_POS)
      if(LUA_REL_POS GREATER -1)
        math(EXPR LUA_TARGET_POS "${LUA_ANCHOR_POS} + ${LUA_REL_POS}")
        string(SUBSTRING "${LUA_LIOLIB_CONTENT}" ${LUA_TARGET_POS} -1 LUA_TARGET_CONTENT)
        string(FIND "${LUA_TARGET_CONTENT}" "${LUA_NL}" LUA_REL_NL_POS)
        if(LUA_REL_NL_POS GREATER -1)
          math(EXPR LUA_NL_POS "${LUA_TARGET_POS} + ${LUA_REL_NL_POS}")
          string(SUBSTRING "${LUA_LIOLIB_CONTENT}" 0 ${LUA_TARGET_POS} LUA_HEAD)
          string(SUBSTRING "${LUA_LIOLIB_CONTENT}" ${LUA_NL_POS} -1 LUA_TAIL)
          math(EXPR LUA_SUFFIX_START "${LUA_TARGET_POS} + 26")
          math(EXPR LUA_SUFFIX_LEN "${LUA_NL_POS} - ${LUA_SUFFIX_START}")
          string(SUBSTRING "${LUA_LIOLIB_CONTENT}" ${LUA_SUFFIX_START} ${LUA_SUFFIX_LEN} LUA_SUFFIX)
          set(LUA_PATCHED_LINE
            "#if defined(LUA_USE_POSIX) && \\${LUA_NL}   (!defined(ANDROID) || (defined(__LP64__) || ANDROID_PLATFORM >= 24))${LUA_SUFFIX}")
          set(LUA_LIOLIB_CONTENT "${LUA_HEAD}${LUA_PATCHED_LINE}${LUA_TAIL}")
          file(WRITE "${LUA_LIOLIB_SRC}" "${LUA_LIOLIB_CONTENT}")
        endif()
      endif()
    endif()
  endif()
endif()

# 已集成的插件（拷贝式同步；librime-t9 单独处理，见下）
set(RIME_PLUGINS librime-octagram librime-predict)

# 将插件复制到 plugins/ 目录。
# 顶层插件目录（librime-octagram 等）是唯一权威源码，这里在每次 configure 时
# 都全量同步，确保插件编译副本与顶层一致（file(COPY) 保留源文件时间戳，
# 内容未变的文件不会触发重编译）。
foreach(plugin ${RIME_PLUGINS})
  file(COPY "${CMAKE_SOURCE_DIR}/${plugin}/"
       DESTINATION "${CMAKE_SOURCE_DIR}/librime/plugins/${plugin}")
endforeach()

# librime-t9 / librime-correction 源码在顶层 jni/<name>，这里用目录链接（而非拷贝）
# 接入 librime 插件构建，物理上只保留一份：既避免 IDE 双份索引改错文件，也
# 从根本上消除“改副本被构建静默覆盖”的隐患。幂等：已存在则先删再建。
#
# Windows 上不能用 file(CREATE_LINK ... SYMBOLIC)：它建成的是文件型 reparse point，
# plugins/CMakeLists.txt 的 file(GLOB)+IS_DIRECTORY 不会把它认成目录，插件被静默跳过
# （表现为 rime_jni 链接期 rime_require_module_t9 等符号未定义）。目录联接（junction）
# 才是真正的目录。
# 注意用 CMAKE_HOST_WIN32 而非 WIN32：交叉编译 Android 时 CMAKE_SYSTEM_NAME=Android，
# WIN32 反映的是目标系统，恒为假。
function(xime_attach_plugin plugin_name)
  set(link_path "${CMAKE_SOURCE_DIR}/librime/plugins/${plugin_name}")
  if(CMAKE_HOST_WIN32)
    # cmd 的内建命令不认正斜杠路径，统一转成原生分隔符
    file(TO_NATIVE_PATH "${link_path}" link_path_native)
    file(TO_NATIVE_PATH "${CMAKE_SOURCE_DIR}/${plugin_name}" plugin_target_native)
    # IS_SYMLINK 也判一遍：断裂的符号链接 EXISTS 为假，但同样占着路径
    if(EXISTS "${link_path}" OR IS_SYMLINK "${link_path}")
      # rmdir 对 junction / 目录符号链接只删链接本身；对非空真实目录会失败——绝不做递归删除。
      # 旧版 CMake 建的符号链接是文件型，rmdir 删不掉，回退用 del（对目录同样失败）。
      execute_process(COMMAND cmd /c rmdir "${link_path_native}"
                      RESULT_VARIABLE rm_result OUTPUT_QUIET ERROR_QUIET)
      if(NOT rm_result EQUAL 0)
        execute_process(COMMAND cmd /c del "${link_path_native}"
                        RESULT_VARIABLE del_result OUTPUT_QUIET ERROR_QUIET)
        if(NOT del_result EQUAL 0)
          message(FATAL_ERROR "无法移除 ${link_path}：疑似非空真实目录，拒绝递归删除")
        endif()
      endif()
    endif()
    execute_process(COMMAND cmd /c mklink /J "${link_path_native}" "${plugin_target_native}"
                    RESULT_VARIABLE mk_result OUTPUT_QUIET ERROR_QUIET)
    if(NOT mk_result EQUAL 0)
      message(FATAL_ERROR "创建目录联接失败：${link_path} -> ${CMAKE_SOURCE_DIR}/${plugin_name}")
    endif()
  else()
    if(IS_SYMLINK "${link_path}")
      file(REMOVE "${link_path}")
    elseif(EXISTS "${link_path}")
      file(REMOVE_RECURSE "${link_path}")
    endif()
    file(CREATE_LINK "../../${plugin_name}" "${link_path}" SYMBOLIC)
  endif()
endfunction()

xime_attach_plugin(librime-t9)
xime_attach_plugin(librime-correction)

# librime-lua 需要特殊命名 lua
file(COPY "${CMAKE_SOURCE_DIR}/librime-lua/"
     DESTINATION "${CMAKE_SOURCE_DIR}/librime/plugins/lua")

# librime-lua thirdparty 依赖（Lua 5.4 源码）
if(NOT EXISTS "${CMAKE_SOURCE_DIR}/librime/plugins/lua/thirdparty")
  file(COPY "${CMAKE_SOURCE_DIR}/librime-lua-deps/"
       DESTINATION "${CMAKE_SOURCE_DIR}/librime/plugins/lua/thirdparty")
endif()

option(BUILD_TEST "" OFF)
option(BUILD_STATIC "" ON)
add_subdirectory(librime)
target_compile_options(
  rime-static PRIVATE "-ffile-prefix-map=${CMAKE_SOURCE_DIR}=." "-Wno-error=deprecated-declarations")

target_compile_options(
  rime-lua-objs PRIVATE "-ffile-prefix-map=${CMAKE_SOURCE_DIR}=.")
