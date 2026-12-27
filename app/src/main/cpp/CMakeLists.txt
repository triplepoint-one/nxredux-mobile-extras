# Reader tool: SDLReader (Helaas/SDLReader-brick bf4f0f7, AGPL-3.0) built for Android as the Brick build is built
# (ports/tg5040/makefile): TRIMUI_PLATFORM, the same MuPDF 1.26.7 switches, libarchive and WebP. SDL2 and SDL2_ttf
# come from source as shared libraries, the way SDL's android-project does it. tools/reader-deps.sh prepares
# READER_DEPS (third_party/reader-deps) first.
cmake_minimum_required(VERSION 3.22.1)
project(nxreader C CXX)

set(D ${READER_DEPS})
if(NOT EXISTS ${D}/prefix/lib/libarchive.a OR NOT EXISTS ${D}/mupdf-1.26.7-source/build/android-release/libmupdf.a)
  message(FATAL_ERROR "Reader dependencies missing in ${D}: run tools/reader-deps.sh first")
endif()

# Asserts carry the path of their source file. Without this, the folders of whoever builds the app end up inside it.
add_compile_options(-ffile-prefix-map=${D}/= -ffile-prefix-map=${CMAKE_CURRENT_SOURCE_DIR}/=)

# --- SDL2 2.32.10 (libSDL2.so) ---
set(SDL_SHARED ON CACHE BOOL "" FORCE)
set(SDL_STATIC OFF CACHE BOOL "" FORCE)
set(SDL_TEST OFF CACHE BOOL "" FORCE)
add_subdirectory(${D}/SDL2-2.32.10 sdl2)

# --- SDL2_ttf 2.24.0 (libSDL2_ttf.so, its own FreeType inside) ---
set(BUILD_SHARED_LIBS ON)
set(SDL2TTF_VENDORED ON CACHE BOOL "" FORCE)
set(SDL2TTF_SAMPLES OFF CACHE BOOL "" FORCE)
set(SDL2TTF_INSTALL OFF CACHE BOOL "" FORCE)
add_subdirectory(${D}/SDL2_ttf-2.24.0 sdl2ttf)

# --- SDLReader (libmain.so) ---
set(R ${D}/SDLReader-brick)
set(NK ${D}/Nuklear-4.12.8)
set(MU ${D}/mupdf-1.26.7-source)
file(GLOB READER_SRC CONFIGURE_DEPENDS ${R}/src/*.cpp)
add_library(main SHARED
  ${READER_SRC}
  ${R}/cli/main.cpp
  reader/android_main.cpp
  reader/power_handler_android.cpp)
set_target_properties(main PROPERTIES CXX_STANDARD 17 CXX_STANDARD_REQUIRED ON)
target_compile_definitions(main PRIVATE TRIMUI_PLATFORM PLATFORM_TG5040 NDEBUG _REENTRANT)
# cli/main.cpp's main() becomes reader_main(); android_main.cpp holds SDL_main and calls it.
set_source_files_properties(${R}/cli/main.cpp PROPERTIES COMPILE_DEFINITIONS "SDL_MAIN_HANDLED;main=reader_main")
target_compile_options(main PRIVATE -Os -ffunction-sections -fdata-sections -Wno-unused-parameter)
target_include_directories(main PRIVATE
  ${R}/src ${R}/include ${R}/ports/tg5040/include
  ${MU}/include ${NK} ${NK}/demo/sdl_renderer
  ${D}/prefix/include)
target_link_libraries(main PRIVATE
  SDL2::SDL2 SDL2_ttf::SDL2_ttf
  ${MU}/build/android-release/libmupdf.a
  ${MU}/build/android-release/libmupdf-third.a
  ${D}/prefix/lib/libwebpdemux.a ${D}/prefix/lib/libwebp.a ${D}/prefix/lib/libsharpyuv.a ${D}/prefix/lib/libcpufeatures-webp.a
  ${D}/prefix/lib/libarchive.a
  z m log android
  # SDL_Quit is wrapped so the virtual pad is dropped before SDL frees it (see android_main.cpp)
  -Wl,--wrap=SDL_Quit
  -Wl,--gc-sections)
