cmake_minimum_required(VERSION 3.22.1)
project(droidwing_eb C)

set(CMAKE_C_STANDARD 11)

# EB Library is not vendored; the unmodified upstream release is downloaded
# from https://github.com/mistydemeo/eb at configure time. For an offline
# build, pass -DFETCHCONTENT_SOURCE_DIR_LIBEB=/path/to/eb-4.4.1.
include(FetchContent)
FetchContent_Declare(libeb
    URL https://github.com/mistydemeo/eb/archive/refs/tags/v4.4.1.tar.gz
    URL_HASH SHA256=58a0f5866b0cb8462fa176cf9be3bb73fa44ec5406d315adef4bf4b281dbf4f4
    DOWNLOAD_EXTRACT_TIMESTAMP TRUE
    # The release has no CMakeLists.txt; only fetch the sources.
    SOURCE_SUBDIR no-cmake)
FetchContent_MakeAvailable(libeb)
set(LIBEB_DIR ${libeb_SOURCE_DIR})

# Headers that `configure` would generate, written for Android/Linux/macOS.
set(LIBEB_CONFIG_DIR ${CMAKE_CURRENT_SOURCE_DIR}/libeb-config)

set(LIBEB_SOURCES
    appendix.c appsub.c bcd.c binary.c bitmap.c book.c copyright.c
    cross.c eb.c endword.c error.c exactword.c filename.c font.c hook.c jacode.c
    keyword.c lock.c log.c match.c menu.c multi.c narwalt.c narwfont.c readtext.c
    search.c setword.c stopcode.c strcasecmp.c subbook.c text.c widealt.c
    widefont.c word.c zio.c)
list(TRANSFORM LIBEB_SOURCES PREPEND ${LIBEB_DIR}/eb/)

add_library(ebjni SHARED
    ${LIBEB_SOURCES}
    eb_jni.c
    x208.c
    x208n.c
    gb2312.c)

target_include_directories(ebjni PRIVATE
    ${CMAKE_CURRENT_SOURCE_DIR}
    ${LIBEB_CONFIG_DIR}
    ${LIBEB_CONFIG_DIR}/eb
    ${LIBEB_DIR}
    ${LIBEB_DIR}/eb)

target_compile_definitions(ebjni PRIVATE HAVE_CONFIG_H EB_BUILD_LIBRARY _FILE_OFFSET_BITS=64)

# libeb is third-party C from 2007; keep its warnings out of our build log.
set_source_files_properties(${LIBEB_SOURCES} PROPERTIES COMPILE_OPTIONS
    "-w")
target_compile_options(ebjni PRIVATE -Wall)

find_package(ZLIB REQUIRED)
target_link_libraries(ebjni PRIVATE ZLIB::ZLIB)

if(ANDROID)
    find_library(log-lib log)
    target_link_libraries(ebjni PRIVATE ${log-lib})
else()
    # Host build used by JVM unit tests.
    find_package(JNI REQUIRED)
    target_include_directories(ebjni PRIVATE ${JNI_INCLUDE_DIRS})
endif()
