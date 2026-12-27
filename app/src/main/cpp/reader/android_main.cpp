// Android entry for SDLReader: what the pak's launch.sh does on the Brick, plus the Brick's controller.
//
// launch.sh runs the reader from the pak folder (fonts/ and res/ beside it), opens res/docs.pdf on the first run
// only, then starts the file browser (-b). ReaderActivity unpacks fonts/ and res/ to NXX_READER_DIR and sets HOME,
// SDL_READER_STATE_DIR, SDL_READER_DEFAULT_DIR and PLATFORM=tg5040 before this runs.
//
// The pad: on the Brick SDLReader sees TrimUI's controller, an Xbox-style pad whose raw buttons are B=0 A=1 Y=2 X=3
// L1=4 R1=5 SELECT=6 START=7 MENU=8 F1=9 F2=10, L2/R2 on axes 2 and 5, the D-pad on hat 0, with the Xbox mapping on
// top (so SDL's "A" is the Brick's B, and the TRIMUI_PLATFORM code expects exactly that). Here the same pad is a
// virtual joystick with that raw layout and mapping, fed by ReaderActivity from NX Extras' Pad keys, so every button
// does on the Hammer what it does on the Brick. Only this pad counts as a game controller.
#include <SDL.h>
#include <android/log.h>
#include <jni.h>
#include <sys/stat.h>
#include <unistd.h>

#include <cstdio>
#include <cstdlib>
#include <deque>
#include <mutex>
#include <string>

int reader_main(int argc, char* argv[]);   // cli/main.cpp's main, renamed (C++ linkage)
extern "C" void __real_SDL_Quit(void);

namespace {
constexpr Uint16 kVendor = 0x4e58;   // "NX"
constexpr Uint16 kProduct = 0x5242;  // "RB": the Reader's Brick pad
constexpr int kButtons = 11;
constexpr int kAxes = 6;

std::mutex g_padLock;
SDL_Joystick* g_pad = nullptr;

// A virtual joystick only keeps its current state, and SDL samples it once per pass of the reader's loop. A tap
// that goes down and up between two samples (a light press, or a slow page render) would never be seen, where the
// Brick's evdev pad queues every change. So changes queue here and each sample takes them in order, stopping before
// a second change to the same control: every press lasts at least one sample, as on the Brick.
struct PadChange { int kind, index, value; };
std::deque<PadChange> g_queue;   // guarded by g_padLock

void log(const char* m) { __android_log_print(ANDROID_LOG_INFO, "NXReader", "%s", m); }

// desc.Update: SDL calls it (joysticks locked) just before it samples the pad.
void SDLCALL padUpdate(void*)
{
    std::lock_guard<std::mutex> g(g_padLock);
    if (!g_pad) return;
    bool seen[3][16] = {};
    while (!g_queue.empty())
    {
        PadChange c = g_queue.front();
        if (c.kind < 0 || c.kind > 2 || c.index < 0 || c.index >= 16) { g_queue.pop_front(); continue; }
        if (seen[c.kind][c.index]) break;
        seen[c.kind][c.index] = true;
        g_queue.pop_front();
        if (c.kind == 0) SDL_JoystickSetVirtualButton(g_pad, c.index, c.value ? SDL_PRESSED : SDL_RELEASED);
        else if (c.kind == 1) SDL_JoystickSetVirtualAxis(g_pad, c.index, static_cast<Sint16>(c.value));
        else SDL_JoystickSetVirtualHat(g_pad, 0, static_cast<Uint8>(c.value));
    }
}

// After SDL's joystick subsystem is up. SDL's joystick lock is taken here without g_padLock held, so the two locks
// are only ever nested one way (SDL's, then ours, in padUpdate).
void attachPad()
{
    SDL_VirtualJoystickDesc d;
    SDL_zero(d);
    d.version = SDL_VIRTUAL_JOYSTICK_DESC_VERSION;
    d.type = SDL_JOYSTICK_TYPE_GAMECONTROLLER;
    d.naxes = kAxes;
    d.nbuttons = kButtons;
    d.nhats = 1;
    d.vendor_id = kVendor;
    d.product_id = kProduct;
    d.name = "TRIMUI Player1";
    d.Update = padUpdate;
    int index = SDL_JoystickAttachVirtualEx(&d);
    if (index < 0) { log(SDL_GetError()); return; }
    char guid[64];
    SDL_JoystickGetGUIDString(SDL_JoystickGetDeviceGUID(index), guid, sizeof guid);
    std::string map = std::string(guid) + ",TRIMUI Player1,a:b0,b:b1,x:b2,y:b3,back:b6,guide:b8,start:b7,"
        "leftstick:b9,rightstick:b10,leftshoulder:b4,rightshoulder:b5,dpup:h0.1,dpdown:h0.4,dpleft:h0.8,dpright:h0.2,"
        "leftx:a0,lefty:a1,rightx:a3,righty:a4,lefttrigger:a2,righttrigger:a5,";
    SDL_GameControllerAddMapping(map.c_str());
    SDL_Joystick* pad = SDL_JoystickOpen(index);
    // Triggers rest at the bottom of their range, as a real trigger does.
    if (pad) { SDL_JoystickSetVirtualAxis(pad, 2, -32768); SDL_JoystickSetVirtualAxis(pad, 5, -32768); }
    std::lock_guard<std::mutex> g(g_padLock);
    g_queue.clear();
    g_pad = pad;
}

// NXX_READER_TRACE=1: log the first events to SDLReader.txt (input debugging).
bool g_trace = false;
int traceEvent(void*, SDL_Event* e)
{
    static int n = 0;
    if (e->type == SDL_POLLSENTINEL || n++ > 400) return 0;
    switch (e->type)
    {
    case SDL_CONTROLLERBUTTONDOWN: case SDL_CONTROLLERBUTTONUP:
        std::printf("[nxx] cbutton %s %d which=%d\n", e->type == SDL_CONTROLLERBUTTONDOWN ? "down" : "up", e->cbutton.button, e->cbutton.which); break;
    case SDL_CONTROLLERAXISMOTION: std::printf("[nxx] caxis %d=%d\n", e->caxis.axis, e->caxis.value); break;
    case SDL_JOYBUTTONDOWN: case SDL_JOYBUTTONUP:
        std::printf("[nxx] jbutton %s %d\n", e->type == SDL_JOYBUTTONDOWN ? "down" : "up", e->jbutton.button); break;
    case SDL_JOYAXISMOTION: case SDL_JOYHATMOTION: break;
    case SDL_WINDOWEVENT: std::printf("[nxx] window %d\n", e->window.event); break;
    default: std::printf("[nxx] event 0x%x\n", e->type);
    }
    return 0;
}

// Everything reader_main needs from SDL before its own SDL_Init: hints, then the pad.
void prepareSdl()
{
    SDL_SetHint(SDL_HINT_ORIENTATIONS, "LandscapeLeft LandscapeRight");
    SDL_SetHint(SDL_HINT_JOYSTICK_HIDAPI, "0");
    SDL_SetHint(SDL_HINT_ACCELEROMETER_AS_JOYSTICK, "0");
    char only[32];
    std::snprintf(only, sizeof only, "0x%04x/0x%04x", kVendor, kProduct);
    SDL_SetHint(SDL_HINT_GAMECONTROLLER_IGNORE_DEVICES_EXCEPT, only);
    SDL_InitSubSystem(SDL_INIT_GAMECONTROLLER);
    if (const char* t = std::getenv("NXX_READER_TRACE"); t && *t == '1') { g_trace = true; SDL_AddEventWatch(traceEvent, nullptr); }
    attachPad();
}

int run(std::initializer_list<const char*> args)
{
    prepareSdl();
    char* argv[8];
    int argc = 0;
    for (const char* a : args) argv[argc++] = const_cast<char*>(a);
    argv[argc] = nullptr;
    return reader_main(argc, argv);
}
} // namespace

// reader_main ends with SDL_Quit(); drop the pad first so a key pressed meanwhile can't touch a freed joystick.
extern "C" void __wrap_SDL_Quit(void)
{
    {
        std::lock_guard<std::mutex> g(g_padLock);
        g_pad = nullptr;
    }
    __real_SDL_Quit();
}

// kind 0: button (index = raw button, value 0/1); 1: axis (index, value -32768..32767); 2: hat bits (value).
extern "C" JNIEXPORT void JNICALL Java_com_nxextras_reader_ReaderActivity_nativePad(JNIEnv*, jclass, jint kind,
                                                                                     jint index, jint value)
{
    std::lock_guard<std::mutex> g(g_padLock);
    if (g_trace) __android_log_print(ANDROID_LOG_INFO, "NXReader", "pad kind=%d index=%d value=%d open=%d", kind, index, value, g_pad != nullptr);
    if (!g_pad || g_queue.size() > 256) return;
    g_queue.push_back({kind, index, value});
}

extern "C" int SDL_main(int argc, char* argv[])
{
    (void)argc;
    (void)argv;
    const char* dir = std::getenv("NXX_READER_DIR");
    if (!dir || chdir(dir) != 0) { log("NXX_READER_DIR missing"); return 1; }
    const char* home = std::getenv("HOME");
    // As launch.sh: stdout and stderr go to a fresh SDLReader.txt each launch.
    std::string logFile = std::string(home ? home : dir) + "/SDLReader.txt";
    // One shared append-mode descriptor, like the shell's "> file 2>&1", so stderr lines never overwrite stdout's.
    std::freopen(logFile.c_str(), "w", stdout);
    std::freopen(logFile.c_str(), "a", stdout);
    dup2(fileno(stdout), fileno(stderr));
    std::setvbuf(stdout, nullptr, _IOLBF, 0);
    std::setvbuf(stderr, nullptr, _IONBF, 0);
    std::string flag = std::string(home ? home : dir) + "/.first_run_done";
    struct stat st;
    // First run: the pak opens its own manual, then the browser.
    if (stat(flag.c_str(), &st) != 0 && stat("res/docs.pdf", &st) == 0)
    {
        log("first run: opening res/docs.pdf");
        if (run({"sdl_reader_cli", "res/docs.pdf"}) == 0)
        {
            if (FILE* f = std::fopen(flag.c_str(), "w")) std::fclose(f);
        }
    }
    return run({"sdl_reader_cli", "-b"});
}
