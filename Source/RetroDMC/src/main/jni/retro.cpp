// RetroDMC-Laufzeit: laedt Emulator-Kerne mit libretro-Schnittstelle und zeigt Bild, Ton und Spielstaende.
// Ein Prozess fuehrt genau ein Spiel aus. Alle Aufrufe des Kerns passieren auf dem Emulator-Thread.
#include <jni.h>
#include <android/log.h>
#include <android/native_window_jni.h>
#include <aaudio/AAudio.h>
#include <EGL/egl.h>
#include <EGL/eglext.h>
#include <GLES3/gl31.h>
#include <vulkan/vulkan.h>
#include <vulkan/vulkan_android.h>
#include <dlfcn.h>
#include <stdarg.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <time.h>
#include <unistd.h>
#include <sys/stat.h>
#include <sys/system_properties.h>
#include <atomic>
#include <cmath>
#include <condition_variable>
#include <functional>
#include <map>
#include <mutex>
#include <string>
#include <vector>
#include "libretro_vulkan.h"

#define TAG "RetroDMC"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, TAG, __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, TAG, __VA_ARGS__)

namespace {
constexpr int PORTS = 8;

JavaVM* vm = nullptr; jclass cls = nullptr; jmethodID onMessage, onRumble, onReady;

// ---- Kern --------------------------------------------------------------------------------------------------
struct CoreApi {
    void* so = nullptr;
#define F(n) decltype(&::n) n = nullptr;
    F(retro_set_environment) F(retro_set_video_refresh) F(retro_set_audio_sample) F(retro_set_audio_sample_batch) F(retro_set_input_poll) F(retro_set_input_state)
    F(retro_init) F(retro_deinit) F(retro_api_version) F(retro_get_system_info) F(retro_get_system_av_info) F(retro_set_controller_port_device) F(retro_reset) F(retro_run)
    F(retro_serialize_size) F(retro_serialize) F(retro_unserialize) F(retro_cheat_reset) F(retro_cheat_set) F(retro_load_game) F(retro_unload_game) F(retro_get_memory_data) F(retro_get_memory_size)
#undef F
    bool open(const char* p, std::string& err) {
        so = dlopen(p, RTLD_NOW | RTLD_LOCAL);
        if (!so) { err = dlerror(); return false; }
        // Play! haengt seine Threads an Java an, setzt die Java-Umgebung als libretro-Kern aber nie selbst.
        if (auto set = reinterpret_cast<void (*)(JavaVM*)>(dlsym(so, "_ZN9Framework7CJavaVM9SetJavaVMEP7_JavaVM"))) set(vm);
        bool ok = true;
#define F(n) n = reinterpret_cast<decltype(n)>(dlsym(so, #n)); if (!n) { ok = false; err = "Funktion fehlt: " #n; }
        F(retro_set_environment) F(retro_set_video_refresh) F(retro_set_audio_sample) F(retro_set_audio_sample_batch) F(retro_set_input_poll) F(retro_set_input_state)
        F(retro_init) F(retro_deinit) F(retro_api_version) F(retro_get_system_info) F(retro_get_system_av_info) F(retro_set_controller_port_device) F(retro_reset) F(retro_run)
        F(retro_serialize_size) F(retro_serialize) F(retro_unserialize) F(retro_cheat_reset) F(retro_cheat_set) F(retro_load_game) F(retro_unload_game) F(retro_get_memory_data) F(retro_get_memory_size)
#undef F
        return ok;
    }
} core;

std::string sysDir, saveDir, assetDir, gamePath, corePath;

struct Option { std::string label, group, info, value, def; std::vector<std::pair<std::string, std::string>> values; bool visible = true; };
std::mutex optLock; std::map<std::string, Option> options; std::vector<std::string> optOrder; std::map<std::string, std::string> wanted; std::atomic<bool> optDirty{false};

retro_system_av_info av{}; std::atomic<int> pixfmt{RETRO_PIXEL_FORMAT_0RGB1555}; int rotation = 0; bool avChanged = false;
retro_hw_render_callback hw{}; bool hwOn = false;
retro_frame_time_callback frameTime{}; retro_audio_callback audioCb{}; retro_audio_buffer_status_callback_t bufferStatus = nullptr;
retro_disk_control_ext_callback disk{}; bool diskOn = false; retro_core_options_update_display_callback_t optDisplay = nullptr;

// Einstellungen der Anzeige, von der Oberflaeche jederzeit aenderbar.
std::atomic<int> vShader{1}, vAspect{0}, vVsync{1}, vSpeed{1}, vSkip{0}, vVolume{100}, vLimit{1}; std::atomic<bool> paused{false}, quitting{false}, shutdownAsked{false};
std::atomic<bool> vInteger{false}; double displayHz = 60;

struct PadState { std::atomic<uint32_t> buttons{0}; std::atomic<int16_t> axis[4]{}; std::atomic<int16_t> trig[2]{}; };
PadState pad[PORTS]; std::atomic<int> ptrX{0}, ptrY{0}; std::atomic<bool> ptrDown{false}; std::atomic<int> rumbleS[PORTS]{}, rumbleW[PORTS]{};
std::atomic<int> viewX{0}, viewY{0}, viewW{1}, viewH{1};

std::atomic<double> sFps{0}, sRun{0}; std::atomic<long> sFrames{0}, sLate{0}, sUnder{0};

double now() { timespec t; clock_gettime(CLOCK_MONOTONIC, &t); return t.tv_sec + t.tv_nsec / 1e9; }
void sleepUntil(double t) { timespec s; s.tv_sec = time_t(t); s.tv_nsec = long((t - double(s.tv_sec)) * 1e9); clock_nanosleep(CLOCK_MONOTONIC, TIMER_ABSTIME, &s, nullptr); }

JNIEnv* env() { JNIEnv* e = nullptr; if (vm->GetEnv(reinterpret_cast<void**>(&e), JNI_VERSION_1_6) != JNI_OK) vm->AttachCurrentThread(&e, nullptr); return e; }
void message(const char* s, int ms) {
    if (!s) return; JNIEnv* e = env();
    // Kerne liefern nicht immer gueltiges UTF-8, NewStringUTF bricht sonst ab.
    jbyteArray b = e->NewByteArray(jsize(strlen(s))); e->SetByteArrayRegion(b, 0, jsize(strlen(s)), reinterpret_cast<const jbyte*>(s));
    e->CallStaticVoidMethod(cls, onMessage, b, ms); if (e->ExceptionCheck()) e->ExceptionClear(); e->DeleteLocalRef(b);
}

// ---- Ton ---------------------------------------------------------------------------------------------------
struct Audio {
    static constexpr uint32_t N = 1 << 15; // Stereo-Bilder
    std::vector<int16_t> ring = std::vector<int16_t>(N * 2); std::atomic<uint32_t> w{0}, r{0};
    AAudioStream* st = nullptr; double rate = 44100, pos = 0, hist = .5; int out = 48000; uint32_t target = 2048; bool primed = false; std::atomic<bool> broken{false};
    static aaudio_data_callback_result_t cb(AAudioStream*, void* u, void* d, int32_t n) { static_cast<Audio*>(u)->fill(static_cast<int16_t*>(d), n); return AAUDIO_CALLBACK_RESULT_CONTINUE; }
    static void err(AAudioStream*, void* u, aaudio_result_t) { static_cast<Audio*>(u)->broken = true; }
    void fill(int16_t* d, int n) {
        uint32_t rd = r.load(std::memory_order_relaxed), av = w.load(std::memory_order_acquire) - rd;
        if (!primed) { if (av < target) { memset(d, 0, size_t(n) * 4); return; } primed = true; }
        // Haelt den Puffer auf halber Zielhoehe: hoechstens ein Prozent schneller oder langsamer, das ist nicht hoerbar.
        hist += (double(av) / (target * 2) - hist) * .02; double step = rate / out * (1 + std::max(-.01, std::min(.01, (hist - .5) * .04)));
        float vol = float(vVolume.load()) / 100.f; int i = 0;
        for (; i < n; i++) {
            uint32_t k = uint32_t(pos); if (k + 1 >= av) break;
            float f = float(pos - k); const int16_t *a = &ring[((rd + k) % N) * 2], *b = &ring[((rd + k + 1) % N) * 2];
            for (int c = 0; c < 2; c++) d[i * 2 + c] = int16_t((float(a[c]) + float(b[c] - a[c]) * f) * vol);
            pos += step;
        }
        uint32_t used = std::min(uint32_t(pos), av); pos -= used; r.store(rd + used, std::memory_order_release);
        if (i < n) { memset(d + i * 2, 0, size_t(n - i) * 4); primed = false; if (!paused && vSpeed == 1) sUnder++; }
    }
    void push(const int16_t* d, size_t n) {
        if (vSpeed > 1) return;
        uint32_t wr = w.load(std::memory_order_relaxed), room = N - (wr - r.load(std::memory_order_acquire)); if (n > room) n = room;
        for (size_t i = 0; i < n; i++) { ring[((wr + i) % N) * 2] = d[i * 2]; ring[((wr + i) % N) * 2 + 1] = d[i * 2 + 1]; }
        w.store(wr + uint32_t(n), std::memory_order_release);
    }
    void start(double sr) {
        stop(); rate = sr > 1000 ? sr : 44100; broken = false;
        AAudioStreamBuilder* b; if (AAudio_createStreamBuilder(&b) != AAUDIO_OK) return;
        AAudioStreamBuilder_setFormat(b, AAUDIO_FORMAT_PCM_I16); AAudioStreamBuilder_setChannelCount(b, 2); AAudioStreamBuilder_setPerformanceMode(b, AAUDIO_PERFORMANCE_MODE_LOW_LATENCY);
        AAudioStreamBuilder_setUsage(b, AAUDIO_USAGE_GAME); AAudioStreamBuilder_setDataCallback(b, cb, this); AAudioStreamBuilder_setErrorCallback(b, err, this);
        if (AAudioStreamBuilder_openStream(b, &st) == AAUDIO_OK) {
            out = AAudioStream_getSampleRate(st); target = uint32_t(rate * .045); AAudioStream_setBufferSizeInFrames(st, AAudioStream_getFramesPerBurst(st) * 3); AAudioStream_requestStart(st);
        } else { st = nullptr; LOGE("Kein Ton"); }
        AAudioStreamBuilder_delete(b);
    }
    void stop() { if (st) { AAudioStream_requestStop(st); AAudioStream_close(st); st = nullptr; } r = w.load(); primed = false; pos = 0; }
    void pause(bool p) { if (!st) return; if (p) AAudioStream_requestPause(st); else { AAudioStream_requestStart(st); } }
    double fill01() { return double(w.load() - r.load()) / (target * 2.0); }
} audio;

// ---- Bild --------------------------------------------------------------------------------------------------
#include "vk.hpp"
Vk vk; bool vkOn = false;
bool needGl = false;
struct Video {
    int version = 30;
    EGLDisplay dpy = EGL_NO_DISPLAY; EGLConfig cfg{}; EGLContext ctx = EGL_NO_CONTEXT, hwCtx = EGL_NO_CONTEXT; EGLSurface pb = EGL_NO_SURFACE, hwPb = EGL_NO_SURFACE, win = EGL_NO_SURFACE;
    ANativeWindow* nw = nullptr; GLuint prog[6]{}, tex = 0, fbo = 0, hwTex = 0, hwDepth = 0, vao = 0; int texW = 0, texH = 0, hwW = 0, hwH = 0;
    int w = 0, h = 0; bool fromHw = false, has = false; std::vector<uint16_t> conv; int interval = -1;

    static GLuint shader(GLenum t, const std::string& s) {
        GLuint o = glCreateShader(t); const char* p = s.c_str(); glShaderSource(o, 1, &p, nullptr); glCompileShader(o); GLint ok; glGetShaderiv(o, GL_COMPILE_STATUS, &ok);
        if (!ok) { char b[900]; glGetShaderInfoLog(o, sizeof b, nullptr, b); LOGE("Shader: %s", b); } return o;
    }
    void programs() {
        const std::string vs = "#version 300 es\nuniform vec4 u_uv;uniform int u_rot;out vec2 v;void main(){vec2 p=vec2(float(gl_VertexID&1),float(gl_VertexID>>1));gl_Position=vec4(p*2.-1.,0.,1.);"
            "vec2 q=vec2(p.x,1.-p.y);if(u_rot==1)q=vec2(1.-q.y,q.x);else if(u_rot==2)q=1.-q;else if(u_rot==3)q=vec2(q.y,1.-q.x);v=mix(u_uv.xy,u_uv.zw,q);}";
        const std::string head = "#version 300 es\nprecision highp float;in vec2 v;out vec4 o;uniform sampler2D t;uniform vec4 u_uv;uniform vec2 u_src,u_tex,u_out;\n";
        const std::string sharp = "vec3 sharp(vec2 uv){vec2 p=uv*u_tex;vec2 i=floor(p)+.5;vec2 f=p-i;vec2 k=max(floor(u_out/u_src),vec2(1.));f=clamp(f*k,-.5,.5)+sign(f)*0.;vec2 e=p-i;f=(clamp(abs(e)-(.5-.5/k),0.,1.)*k)*sign(e);return texture(t,(i+f)/u_tex).rgb;}\n";
        // Eigene Filter: 0 Pixel, 1 weich, 2 scharf geglaettet, 3 Scanlines, 4 Roehrenmonitor, 5 LCD-Raster
        const char* fs[6] = {
            "void main(){o=vec4(texture(t,v).rgb,1.);}", "void main(){o=vec4(texture(t,v).rgb,1.);}", "void main(){o=vec4(sharp(v),1.);}",
            "void main(){vec3 c=sharp(v);float y=v.y*u_tex.y;float l=.5+.5*cos(6.28318*(fract(y)-.5));c*=mix(.62,1.12,l);o=vec4(c,1.);}",
            "void main(){vec2 a=(v-u_uv.xy)/(u_uv.zw-u_uv.xy);vec2 c=a*2.-1.;c*=1.+vec2(.028,.040)*c.yx*c.yx;a=c*.5+.5;if(a.x<0.||a.y<0.||a.x>1.||a.y>1.){o=vec4(0,0,0,1);return;}"
            "vec2 uv=mix(u_uv.xy,u_uv.zw,a);vec3 x=sharp(uv);vec3 g=texture(t,uv).rgb;x=mix(x,g,.45);float lum=dot(x,vec3(.3,.6,.1));float l=.5+.5*cos(6.28318*(fract(uv.y*u_tex.y)-.5));x*=mix(mix(.55,.85,lum),1.18,l);"
            "float m=mod(gl_FragCoord.x,3.);vec3 k=m<1.?vec3(1.12,.9,.9):m<2.?vec3(.9,1.12,.9):vec3(.9,.9,1.12);x*=k;vec2 e=a*(1.-a);x*=clamp(pow(e.x*e.y*22.,.18),0.,1.);o=vec4(x,1.);}",
            "void main(){vec3 c=sharp(v);vec2 p=fract(v*u_tex);vec2 g=smoothstep(vec2(0.),vec2(.16),p)*smoothstep(vec2(0.),vec2(.16),1.-p);o=vec4(c*mix(.72,1.05,g.x*g.y),1.);}" };
        GLuint v = shader(GL_VERTEX_SHADER, vs);
        for (int i = 0; i < 6; i++) { GLuint f = shader(GL_FRAGMENT_SHADER, head + (i >= 2 ? sharp : "") + fs[i]); prog[i] = glCreateProgram(); glAttachShader(prog[i], v); glAttachShader(prog[i], f); glLinkProgram(prog[i]); glDeleteShader(f); }
        glDeleteShader(v); glGenVertexArrays(1, &vao);
    }
    EGLContext make(EGLContext share, int maj, int min) {
        const EGLint a[] = {EGL_CONTEXT_MAJOR_VERSION, maj, EGL_CONTEXT_MINOR_VERSION, min, EGL_NONE}; return eglCreateContext(dpy, cfg, share, a);
    }
    bool init() {
        dpy = eglGetDisplay(EGL_DEFAULT_DISPLAY); if (!eglInitialize(dpy, nullptr, nullptr)) return false;
        const EGLint c[] = {EGL_RENDERABLE_TYPE, EGL_OPENGL_ES3_BIT, EGL_SURFACE_TYPE, EGL_WINDOW_BIT | EGL_PBUFFER_BIT, EGL_RED_SIZE, 8, EGL_GREEN_SIZE, 8, EGL_BLUE_SIZE, 8, EGL_ALPHA_SIZE, 0, EGL_DEPTH_SIZE, 0, EGL_NONE};
        EGLint n = 0; if (!eglChooseConfig(dpy, c, &cfg, 1, &n) || n < 1) return false;
        const int vers[][2] = {{3, 2}, {3, 1}, {3, 0}}; for (auto& v : vers) if ((ctx = make(EGL_NO_CONTEXT, v[0], v[1])) != EGL_NO_CONTEXT) break;
        const EGLint p[] = {EGL_WIDTH, 16, EGL_HEIGHT, 16, EGL_NONE}; pb = eglCreatePbufferSurface(dpy, cfg, p); hwPb = eglCreatePbufferSurface(dpy, cfg, p);
        if (ctx == EGL_NO_CONTEXT || !front()) return false;
        LOGI("GL: %s | %s", glGetString(GL_RENDERER), glGetString(GL_VERSION)); GLint a = 3, b = 0; glGetIntegerv(GL_MAJOR_VERSION, &a); glGetIntegerv(GL_MINOR_VERSION, &b); version = a * 10 + b; programs(); glGenTextures(1, &tex); return true;
    }
    bool front() { return eglMakeCurrent(dpy, win != EGL_NO_SURFACE ? win : pb, win != EGL_NO_SURFACE ? win : pb, ctx); }
    void back() { if (hwOn && !vkOn) eglMakeCurrent(dpy, hwPb, hwPb, hwCtx); }
    bool visible() const { return vkOn ? vk.surf != VK_NULL_HANDLE : win != EGL_NO_SURFACE; }
    void window(ANativeWindow* n) {
        if (vkOn && vk.inst) { vk.window(n); if (nw) ANativeWindow_release(nw); nw = n; return; }
        eglMakeCurrent(dpy, pb, pb, ctx); if (win != EGL_NO_SURFACE) eglDestroySurface(dpy, win); win = EGL_NO_SURFACE; if (nw) ANativeWindow_release(nw); nw = n; interval = -1;
        if (n) { win = eglCreateWindowSurface(dpy, cfg, n, nullptr); if (win == EGL_NO_SURFACE) LOGE("Fenster: %x", eglGetError()); front(); }
        back();
    }
    /** Eigener GL-Kontext fuer den Kern: So kann er den Zustand der Anzeige nicht durcheinanderbringen. */
    bool startHw() {
        if (vkOn) { // Ein Fenster kann nur einer Schnittstelle gehoeren: erst EGL loesen, dann Vulkan verbinden.
            eglMakeCurrent(dpy, pb, pb, ctx); if (win != EGL_NO_SURFACE) eglDestroySurface(dpy, win); win = EGL_NO_SURFACE; eglMakeCurrent(dpy, EGL_NO_SURFACE, EGL_NO_SURFACE, EGL_NO_CONTEXT);
            if (!vk.start(nw)) return false; hw.context_reset(); return true; }
        int maj = 3, min = hw.context_type == RETRO_HW_CONTEXT_OPENGLES_VERSION ? int(hw.version_minor) : 0; const int vers[][2] = {{3, 2}, {3, 1}, {3, 0}};
        for (auto& v : vers) if (v[1] >= min && (hwCtx = make(ctx, maj, v[1])) != EGL_NO_CONTEXT) break;
        if (hwCtx == EGL_NO_CONTEXT) return false; back(); size(std::max(640, int(av.geometry.base_width)), std::max(480, int(av.geometry.base_height))); hw.context_reset(); return true;
    }
    void size(int nw_, int nh) {
        GLint mx = 0; glGetIntegerv(GL_MAX_TEXTURE_SIZE, &mx); nw_ = std::min(std::max(nw_, 64), int(mx)); nh = std::min(std::max(nh, 64), int(mx)); if (nw_ <= hwW && nh <= hwH) return; hwW = std::max(hwW, nw_); hwH = std::max(hwH, nh); GLint old = 0; glGetIntegerv(GL_FRAMEBUFFER_BINDING, &old);
        if (!fbo) { glGenFramebuffers(1, &fbo); glGenTextures(1, &hwTex); glGenRenderbuffers(1, &hwDepth); }
        glBindTexture(GL_TEXTURE_2D, hwTex); glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA8, hwW, hwH, 0, GL_RGBA, GL_UNSIGNED_BYTE, nullptr);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_LINEAR); glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_LINEAR); glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE); glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE);
        glBindFramebuffer(GL_FRAMEBUFFER, fbo); glFramebufferTexture2D(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, hwTex, 0);
        if (hw.depth) { glBindRenderbuffer(GL_RENDERBUFFER, hwDepth); glRenderbufferStorage(GL_RENDERBUFFER, GL_DEPTH24_STENCIL8, hwW, hwH); glFramebufferRenderbuffer(GL_FRAMEBUFFER, GL_DEPTH_STENCIL_ATTACHMENT, GL_RENDERBUFFER, hwDepth); }
        if (glCheckFramebufferStatus(GL_FRAMEBUFFER) != GL_FRAMEBUFFER_COMPLETE) LOGE("Framebuffer unvollstaendig %dx%d", hwW, hwH); GLfloat cc[4]; glGetFloatv(GL_COLOR_CLEAR_VALUE, cc); GLboolean sc = glIsEnabled(GL_SCISSOR_TEST); glDisable(GL_SCISSOR_TEST);
        glClearColor(0, 0, 0, 1); glClear(GL_COLOR_BUFFER_BIT); glBindTexture(GL_TEXTURE_2D, 0); glBindRenderbuffer(GL_RENDERBUFFER, 0); glBindFramebuffer(GL_FRAMEBUFFER, GLuint(old)); glClearColor(cc[0], cc[1], cc[2], cc[3]); if (sc) glEnable(GL_SCISSOR_TEST); LOGI("Render-Ziel %dx%d", hwW, hwH);
    }
    void refresh(const void* d, unsigned nW, unsigned nH, size_t pitch) {
        if (!nW || !nH) return;
        // Das Renderziel waechst erst, wenn der Kern wirklich groesser zeichnet. Sein Hoechstmass waere oft unnoetig viel Speicher.
        if (d == RETRO_HW_FRAME_BUFFER_VALID) { if (!vkOn) size(int(nW), int(nH)); w = int(nW); h = int(nH); fromHw = has = true; return; }
        if (!d) return; // Bild unveraendert
        bool cur = hwOn; if (cur) front();
        w = int(nW); h = int(nH); fromHw = false; has = true; int bpp = pixfmt == RETRO_PIXEL_FORMAT_XRGB8888 ? 4 : 2; const void* src = d; int row = int(pitch) / bpp;
        if (pixfmt == RETRO_PIXEL_FORMAT_0RGB1555) { conv.resize(size_t(w) * size_t(h)); for (int y = 0; y < h; y++) { auto* s = reinterpret_cast<const uint16_t*>(static_cast<const char*>(d) + size_t(y) * pitch); auto* o = &conv[size_t(y) * size_t(w)]; for (int x = 0; x < w; x++) o[x] = uint16_t((s[x] & 0x7fe0) << 1 | (s[x] & 0x1f)); } src = conv.data(); row = w; }
        glBindTexture(GL_TEXTURE_2D, tex); glPixelStorei(GL_UNPACK_ALIGNMENT, bpp); glPixelStorei(GL_UNPACK_ROW_LENGTH, row);
        GLenum f = bpp == 4 ? GL_RGBA : GL_RGB, t = bpp == 4 ? GL_UNSIGNED_BYTE : GL_UNSIGNED_SHORT_5_6_5;
        static int lastB = 0;
        if (texW != w || texH != h || lastB != bpp) {
            texW = w; texH = h; lastB = bpp; glTexImage2D(GL_TEXTURE_2D, 0, bpp == 4 ? GL_RGBA8 : GL_RGB565, w, h, 0, f, t, src);
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE); glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE); glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_SWIZZLE_R, bpp == 4 ? GL_BLUE : GL_RED); glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_SWIZZLE_B, bpp == 4 ? GL_RED : GL_BLUE);
        } else glTexSubImage2D(GL_TEXTURE_2D, 0, 0, 0, w, h, f, t, src);
        glPixelStorei(GL_UNPACK_ROW_LENGTH, 0); if (cur) back();
    }
    float aspect() {
        float a = av.geometry.aspect_ratio > 0 ? av.geometry.aspect_ratio : float(av.geometry.base_width) / float(std::max(1u, av.geometry.base_height)); if (rotation & 1) a = 1 / a;
        switch (vAspect) { case 1: return 4.f / 3; case 2: return 16.f / 9; case 3: return 0; case 4: return (rotation & 1) ? float(h) / float(w) : float(w) / float(h); default: return a; }
    }
    void quad(int mode, int ow, int oh) {
        bool bl = fromHw && hw.bottom_left_origin; float tw = fromHw ? float(hwW) : float(w), th = fromHw ? float(hwH) : float(h), u = float(w) / tw, vv = float(h) / th; GLuint p = prog[mode];
        glUseProgram(p); glActiveTexture(GL_TEXTURE0); glBindTexture(GL_TEXTURE_2D, fromHw ? hwTex : tex); GLint f = mode == 0 ? GL_NEAREST : GL_LINEAR; glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, f); glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, f);
        glUniform1i(glGetUniformLocation(p, "t"), 0); if (bl) glUniform4f(glGetUniformLocation(p, "u_uv"), 0, vv, u, 0); else glUniform4f(glGetUniformLocation(p, "u_uv"), 0, 0, u, vv);
        glUniform1i(glGetUniformLocation(p, "u_rot"), rotation); glUniform2f(glGetUniformLocation(p, "u_src"), float(w), float(h)); glUniform2f(glGetUniformLocation(p, "u_tex"), tw, th); glUniform2f(glGetUniformLocation(p, "u_out"), float(ow), float(oh));
        glBindVertexArray(vao); glDrawArrays(GL_TRIANGLE_STRIP, 0, 4);
    }
    void toFront() { if (hwOn) { GLsync s = glFenceSync(GL_SYNC_GPU_COMMANDS_COMPLETE, 0); glFlush(); front(); glWaitSync(s, 0, GL_TIMEOUT_IGNORED); glDeleteSync(s); } }
    /** Lage des Bildes im Fenster nach Seitenverhaeltnis. */
    void place(int W, int H, int& x, int& y, int& vw, int& vh) {
        float a = aspect(); vw = W; vh = H; if (a > 0) { if (float(W) / float(H) > a) vw = int(float(H) * a + .5f); else vh = int(float(W) / a + .5f); }
        int sh = (rotation & 1) ? w : h; if (vInteger && a > 0 && sh > 0 && H >= sh) { vh = H / sh * sh; vw = std::min(W, int(float(vh) * a + .5f)); }
        x = (W - vw) / 2; y = (H - vh) / 2; viewX = x; viewY = y; viewW = vw; viewH = vh;
    }
    void present(int swap) {
        if (vkOn) { int x = 0, y = 0, vw = 1, vh = 1; if (vk.surf && has) place(int(vk.ext.width), int(vk.ext.height), x, y, vw, vh); vk.present(w, h, x, y, vw, vh, swap > 0); return; }
        if (win == EGL_NO_SURFACE) return; toFront(); EGLint W = 0, H = 0; eglQuerySurface(dpy, win, EGL_WIDTH, &W); eglQuerySurface(dpy, win, EGL_HEIGHT, &H);
        glBindFramebuffer(GL_FRAMEBUFFER, 0); glDisable(GL_BLEND); glDisable(GL_SCISSOR_TEST); glViewport(0, 0, W, H); glClearColor(0, 0, 0, 1); glClear(GL_COLOR_BUFFER_BIT);
        if (has) {
            int x, y, vw, vh; place(W, H, x, y, vw, vh); glViewport(x, y, vw, vh); quad(std::min(5, std::max(0, vShader.load())), vw, vh);
        }
        if (interval != swap) { eglSwapInterval(dpy, swap); interval = swap; }
        if (!eglSwapBuffers(dpy, win)) LOGE("Swap: %x", eglGetError()); back();
    }
    /** Aktuelles Bild ohne Filter, hoechstens 960 Punkte breit. */
    std::vector<uint8_t> shot(int& ow, int& oh) {
        std::vector<uint8_t> o; if (!has) return o; if (!vkOn) toFront(); float a = aspect(); if (a <= 0) a = 16.f / 9; oh = std::min(720, std::max(240, (rotation & 1) ? w : h)); ow = int(float(oh) * a + .5f); if (ow > 1280) { ow = 1280; oh = int(1280 / a); }
        if (vkOn) return vk.shot(w, h, ow, oh);
        GLuint f, t; glGenFramebuffers(1, &f); glGenTextures(1, &t); glBindTexture(GL_TEXTURE_2D, t); glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA8, ow, oh, 0, GL_RGBA, GL_UNSIGNED_BYTE, nullptr); glBindFramebuffer(GL_FRAMEBUFFER, f);
        glFramebufferTexture2D(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, t, 0); glDisable(GL_BLEND); glDisable(GL_SCISSOR_TEST); glViewport(0, 0, ow, oh); quad(h * 2 > oh ? 1 : 0, ow, oh);
        o.resize(size_t(ow) * size_t(oh) * 4); glPixelStorei(GL_PACK_ALIGNMENT, 4); glReadPixels(0, 0, ow, oh, GL_RGBA, GL_UNSIGNED_BYTE, o.data()); glBindFramebuffer(GL_FRAMEBUFFER, 0); glDeleteFramebuffers(1, &f); glDeleteTextures(1, &t); back(); return o;
    }
} video;

// ---- Rueckrufe des Kerns -----------------------------------------------------------------------------------
void logCb(retro_log_level l, const char* f, ...) { va_list a; va_start(a, f); __android_log_vprint(l >= RETRO_LOG_ERROR ? ANDROID_LOG_ERROR : l == RETRO_LOG_WARN ? ANDROID_LOG_WARN : ANDROID_LOG_INFO, "RetroCore", f, a); va_end(a); }
retro_time_t perfTime() { return retro_time_t(now() * 1e6); }
retro_perf_tick_t perfTick() { return retro_perf_tick_t(now() * 1e9); }
uint64_t perfCpu() {
#if defined(__aarch64__)
    return RETRO_SIMD_NEON | RETRO_SIMD_ASIMD;
#else
    return RETRO_SIMD_SSE | RETRO_SIMD_SSE2 | RETRO_SIMD_SSE3 | RETRO_SIMD_SSSE3;
#endif
}
void perfNop(retro_perf_counter*) {}
void perfLog() {}
bool rumbleCb(unsigned p, retro_rumble_effect e, uint16_t s) { if (p >= PORTS) return false; (e == RETRO_RUMBLE_STRONG ? rumbleS : rumbleW)[p] = s; return true; }
uintptr_t hwFbo() { return video.fbo; }
retro_proc_address_t hwProc(const char* s) { auto p = eglGetProcAddress(s); return p ? p : reinterpret_cast<retro_proc_address_t>(dlsym(RTLD_DEFAULT, s)); }

void addOption(const char* key, Option o) {
    if (o.values.empty()) return; bool ok = false; if (o.def.empty()) o.def = o.values[0].first; auto w = wanted.find(key); o.value = w != wanted.end() ? w->second : o.def;
    for (auto& v : o.values) if (v.first == o.value) ok = true;
    if (!ok) o.value = o.def;
    if (!options.count(key)) optOrder.push_back(key); options[key] = std::move(o);
}
void optionsV0(const retro_variable* v) { std::lock_guard<std::mutex> g(optLock); options.clear(); optOrder.clear(); for (; v && v->key; v++) { if (!v->value) continue; Option o; std::string s = v->value; size_t p = s.find("; "); o.label = s.substr(0, p); if (p == std::string::npos) continue; s = s.substr(p + 2); while (true) { size_t q = s.find('|'); std::string x = s.substr(0, q); o.values.push_back({x, x}); if (q == std::string::npos) break; s = s.substr(q + 1); } addOption(v->key, o); } }
void optionsV1(const retro_core_option_definition* d) { std::lock_guard<std::mutex> g(optLock); options.clear(); optOrder.clear(); for (; d && d->key; d++) { Option o; o.label = d->desc ? d->desc : d->key; o.info = d->info ? d->info : ""; o.def = d->default_value ? d->default_value : ""; for (int i = 0; i < RETRO_NUM_CORE_OPTION_VALUES_MAX && d->values[i].value; i++) o.values.push_back({d->values[i].value, d->values[i].label ? d->values[i].label : d->values[i].value}); addOption(d->key, o); } }
void optionsV2(const retro_core_options_v2* p) {
    std::lock_guard<std::mutex> g(optLock); options.clear(); optOrder.clear(); if (!p) return; std::map<std::string, std::string> cat; for (auto* c = p->categories; c && c->key; c++) cat[c->key] = c->desc ? c->desc : c->key;
    for (auto* d = p->definitions; d && d->key; d++) { Option o; o.label = d->desc_categorized && *d->desc_categorized ? d->desc_categorized : d->desc ? d->desc : d->key; o.group = d->category_key ? cat[d->category_key] : ""; o.info = d->info_categorized && *d->info_categorized ? d->info_categorized : d->info ? d->info : ""; o.def = d->default_value ? d->default_value : "";
        for (int i = 0; i < RETRO_NUM_CORE_OPTION_VALUES_MAX && d->values[i].value; i++) o.values.push_back({d->values[i].value, d->values[i].label ? d->values[i].label : d->values[i].value}); addOption(d->key, o); }
}

bool environment(unsigned cmd, void* d) {
    switch (cmd) {
        case RETRO_ENVIRONMENT_SET_ROTATION: rotation = int(*static_cast<unsigned*>(d) & 3); rotation = (4 - rotation) & 3; return true;
        case RETRO_ENVIRONMENT_GET_OVERSCAN: *static_cast<bool*>(d) = false; return true;
        case RETRO_ENVIRONMENT_GET_CAN_DUPE: *static_cast<bool*>(d) = true; return true;
        case RETRO_ENVIRONMENT_SET_MESSAGE: { auto* m = static_cast<retro_message*>(d); message(m->msg, int(m->frames) * 16); return true; }
        case RETRO_ENVIRONMENT_GET_MESSAGE_INTERFACE_VERSION: *static_cast<unsigned*>(d) = 1; return true;
        case RETRO_ENVIRONMENT_SET_MESSAGE_EXT: { auto* m = static_cast<retro_message_ext*>(d); if (m->target != RETRO_MESSAGE_TARGET_LOG && m->type != RETRO_MESSAGE_TYPE_PROGRESS) message(m->msg, int(m->duration)); return true; }
        case RETRO_ENVIRONMENT_SHUTDOWN: shutdownAsked = true; return true;
        case RETRO_ENVIRONMENT_SET_PERFORMANCE_LEVEL: return true;
        case RETRO_ENVIRONMENT_GET_SYSTEM_DIRECTORY: *static_cast<const char**>(d) = sysDir.c_str(); return true;
        case RETRO_ENVIRONMENT_GET_SAVE_DIRECTORY: *static_cast<const char**>(d) = saveDir.c_str(); return true;
        case RETRO_ENVIRONMENT_GET_CORE_ASSETS_DIRECTORY: *static_cast<const char**>(d) = assetDir.c_str(); return true;
        case RETRO_ENVIRONMENT_GET_LIBRETRO_PATH: *static_cast<const char**>(d) = corePath.c_str(); return true;
        case RETRO_ENVIRONMENT_SET_PIXEL_FORMAT: pixfmt = *static_cast<int*>(d); return pixfmt >= 0 && pixfmt <= 2;
        case RETRO_ENVIRONMENT_SET_INPUT_DESCRIPTORS: case RETRO_ENVIRONMENT_SET_CONTROLLER_INFO: case RETRO_ENVIRONMENT_SET_SUPPORT_NO_GAME: case RETRO_ENVIRONMENT_SET_KEYBOARD_CALLBACK: return true;
        case RETRO_ENVIRONMENT_SET_DISK_CONTROL_INTERFACE: if (!d) { diskOn = false; return true; } memset(&disk, 0, sizeof disk); memcpy(&disk, d, sizeof(retro_disk_control_callback)); diskOn = true; return true;
        case RETRO_ENVIRONMENT_GET_DISK_CONTROL_INTERFACE_VERSION: *static_cast<unsigned*>(d) = 1; return true;
        case RETRO_ENVIRONMENT_SET_DISK_CONTROL_EXT_INTERFACE: if (!d) { diskOn = false; return true; } memcpy(&disk, d, sizeof disk); diskOn = true; return true;
        case RETRO_ENVIRONMENT_GET_PREFERRED_HW_RENDER: *static_cast<unsigned*>(d) = corePath.find("cemu") != std::string::npos ? RETRO_HW_CONTEXT_VULKAN : RETRO_HW_CONTEXT_OPENGLES3; return true;
        case RETRO_ENVIRONMENT_SET_HW_RENDER_CONTEXT_NEGOTIATION_INTERFACE: { auto* i = static_cast<const retro_hw_render_context_negotiation_interface*>(d); if (!i || i->interface_type != RETRO_HW_RENDER_CONTEXT_NEGOTIATION_INTERFACE_VULKAN) return false; vk.nego = static_cast<const retro_hw_render_context_negotiation_interface_vulkan*>(d); return true; }
        case RETRO_ENVIRONMENT_GET_HW_RENDER_CONTEXT_NEGOTIATION_INTERFACE_SUPPORT: { auto* i = static_cast<retro_hw_render_context_negotiation_interface*>(d); i->interface_version = i->interface_type == RETRO_HW_RENDER_CONTEXT_NEGOTIATION_INTERFACE_VULKAN ? 2 : 0; return true; }
        case RETRO_ENVIRONMENT_GET_HW_RENDER_INTERFACE: if (!vkOn || !vk.c.device) return false; *static_cast<const retro_hw_render_interface**>(d) = reinterpret_cast<const retro_hw_render_interface*>(&vk.iface); return true;
        case RETRO_ENVIRONMENT_SET_HW_RENDER: { auto* h = static_cast<retro_hw_render_callback*>(d); LOGI("Grafik-Schnittstelle %d %u.%u", h->context_type, h->version_major, h->version_minor);
            if (h->context_type == RETRO_HW_CONTEXT_NONE) { hwOn = false; return true; }
            if (h->context_type == RETRO_HW_CONTEXT_VULKAN) { hw = *h; hwOn = vkOn = true; return true; }
            if (h->context_type != RETRO_HW_CONTEXT_OPENGLES2 && h->context_type != RETRO_HW_CONTEXT_OPENGLES3 && h->context_type != RETRO_HW_CONTEXT_OPENGLES_VERSION) return false;
            if (h->context_type == RETRO_HW_CONTEXT_OPENGLES_VERSION && int(h->version_major * 10 + h->version_minor) > video.version) { LOGE("Kern braucht OpenGL ES %u.%u", h->version_major, h->version_minor); needGl = true; return false; }
            h->get_current_framebuffer = hwFbo; h->get_proc_address = hwProc; hw = *h; hwOn = true; return true; }
        case RETRO_ENVIRONMENT_SET_HW_SHARED_CONTEXT: return true;
        case RETRO_ENVIRONMENT_GET_VARIABLE: { auto* v = static_cast<retro_variable*>(d); std::lock_guard<std::mutex> g(optLock); auto i = v->key ? options.find(v->key) : options.end(); if (i == options.end()) { v->value = nullptr; return false; }
            static std::map<std::string, std::string> hold; std::string& s = hold[std::string(v->key) + "=" + i->second.value]; s = i->second.value; v->value = s.c_str(); return true; }
        case RETRO_ENVIRONMENT_GET_VARIABLE_UPDATE: *static_cast<bool*>(d) = optDirty.exchange(false); return true;
        case RETRO_ENVIRONMENT_SET_VARIABLE: { if (!d) return true; auto* v = static_cast<retro_variable*>(d); std::lock_guard<std::mutex> g(optLock); auto i = options.find(v->key); if (i == options.end() || !v->value) return false; i->second.value = v->value; optDirty = true; return true; }
        case RETRO_ENVIRONMENT_SET_VARIABLES: optionsV0(static_cast<retro_variable*>(d)); return true;
        case RETRO_ENVIRONMENT_GET_CORE_OPTIONS_VERSION: *static_cast<unsigned*>(d) = 2; return true;
        case RETRO_ENVIRONMENT_SET_CORE_OPTIONS: optionsV1(static_cast<retro_core_option_definition*>(d)); return true;
        case RETRO_ENVIRONMENT_SET_CORE_OPTIONS_INTL: optionsV1(static_cast<retro_core_options_intl*>(d)->us); return true;
        case RETRO_ENVIRONMENT_SET_CORE_OPTIONS_V2: optionsV2(static_cast<retro_core_options_v2*>(d)); return true;
        case RETRO_ENVIRONMENT_SET_CORE_OPTIONS_V2_INTL: optionsV2(static_cast<retro_core_options_v2_intl*>(d)->us); return true;
        case RETRO_ENVIRONMENT_SET_CORE_OPTIONS_DISPLAY: { auto* o = static_cast<retro_core_option_display*>(d); std::unique_lock<std::mutex> g(optLock, std::try_to_lock); auto i = options.find(o->key); if (i != options.end()) i->second.visible = o->visible; return true; }
        case RETRO_ENVIRONMENT_SET_CORE_OPTIONS_UPDATE_DISPLAY_CALLBACK: optDisplay = d ? static_cast<retro_core_options_update_display_callback*>(d)->callback : nullptr; return true;
        case RETRO_ENVIRONMENT_GET_LOG_INTERFACE: static_cast<retro_log_callback*>(d)->log = logCb; return true;
        case RETRO_ENVIRONMENT_GET_PERF_INTERFACE: { auto* p = static_cast<retro_perf_callback*>(d); p->get_time_usec = perfTime; p->get_perf_counter = perfTick; p->get_cpu_features = perfCpu; p->perf_log = perfLog; p->perf_register = p->perf_start = p->perf_stop = perfNop; return true; }
        case RETRO_ENVIRONMENT_GET_RUMBLE_INTERFACE: static_cast<retro_rumble_interface*>(d)->set_rumble_state = rumbleCb; return true;
        case RETRO_ENVIRONMENT_GET_INPUT_DEVICE_CAPABILITIES: *static_cast<uint64_t*>(d) = 1 << RETRO_DEVICE_JOYPAD | 1 << RETRO_DEVICE_ANALOG | 1 << RETRO_DEVICE_POINTER; return true;
        case RETRO_ENVIRONMENT_GET_INPUT_BITMASKS: return true;
        case RETRO_ENVIRONMENT_GET_INPUT_MAX_USERS: *static_cast<unsigned*>(d) = PORTS; return true;
        case RETRO_ENVIRONMENT_GET_USERNAME: *static_cast<const char**>(d) = "RetroDMC"; return true;
        case RETRO_ENVIRONMENT_GET_LANGUAGE: *static_cast<unsigned*>(d) = RETRO_LANGUAGE_GERMAN; return true;
        case RETRO_ENVIRONMENT_SET_FRAME_TIME_CALLBACK: frameTime = *static_cast<retro_frame_time_callback*>(d); return true;
        case RETRO_ENVIRONMENT_SET_AUDIO_CALLBACK: audioCb = *static_cast<retro_audio_callback*>(d); return true;
        case RETRO_ENVIRONMENT_SET_AUDIO_BUFFER_STATUS_CALLBACK: bufferStatus = d ? static_cast<retro_audio_buffer_status_callback*>(d)->callback : nullptr; return true;
        case RETRO_ENVIRONMENT_SET_MINIMUM_AUDIO_LATENCY: return true;
        case RETRO_ENVIRONMENT_SET_SYSTEM_AV_INFO: { auto n = *static_cast<retro_system_av_info*>(d); avChanged = n.timing.fps != av.timing.fps || n.timing.sample_rate != av.timing.sample_rate; av = n; return true; }
        case RETRO_ENVIRONMENT_SET_GEOMETRY: { auto* g = static_cast<retro_game_geometry*>(d); av.geometry.base_width = g->base_width; av.geometry.base_height = g->base_height; av.geometry.aspect_ratio = g->aspect_ratio; return true; }
        case RETRO_ENVIRONMENT_GET_AUDIO_VIDEO_ENABLE: { static int n = 0; int skip = vSkip; *static_cast<int*>(d) = (skip > 0 && n++ % (skip + 1) != 0 ? 0 : 1) | 2; return true; }
        case RETRO_ENVIRONMENT_GET_FASTFORWARDING: *static_cast<bool*>(d) = vSpeed > 1; return true;
        case RETRO_ENVIRONMENT_GET_TARGET_REFRESH_RATE: *static_cast<float*>(d) = 60.f; return true;
        case RETRO_ENVIRONMENT_GET_JIT_CAPABLE: *static_cast<bool*>(d) = true; return true;
        case RETRO_ENVIRONMENT_SET_SERIALIZATION_QUIRKS: return true;
        case RETRO_ENVIRONMENT_SET_MEMORY_MAPS: case RETRO_ENVIRONMENT_SET_SUPPORT_ACHIEVEMENTS: return true;
        default: return false;
    }
}
void videoCb(const void* d, unsigned w, unsigned h, size_t p) { video.refresh(d, w, h, p); }
void sampleCb(int16_t l, int16_t r) { int16_t b[2] = {l, r}; audio.push(b, 1); }
size_t batchCb(const int16_t* d, size_t n) { audio.push(d, n); return n; }
void pollCb() {}
int16_t inputCb(unsigned port, unsigned dev, unsigned idx, unsigned id) {
    dev &= RETRO_DEVICE_MASK;
    if (dev == RETRO_DEVICE_POINTER) { if (port || idx) return 0; switch (id) { case RETRO_DEVICE_ID_POINTER_X: return int16_t(ptrX.load()); case RETRO_DEVICE_ID_POINTER_Y: return int16_t(ptrY.load()); case RETRO_DEVICE_ID_POINTER_PRESSED: return ptrDown; case RETRO_DEVICE_ID_POINTER_COUNT: return ptrDown; default: return 0; } }
    if (port >= PORTS) return 0; PadState& p = pad[port];
    if (dev == RETRO_DEVICE_JOYPAD) return id == RETRO_DEVICE_ID_JOYPAD_MASK ? int16_t(p.buttons.load()) : id < 16 ? int16_t(p.buttons.load() >> id & 1) : int16_t(0);
    if (dev == RETRO_DEVICE_ANALOG) {
        if (idx == RETRO_DEVICE_INDEX_ANALOG_BUTTON) { if (id == RETRO_DEVICE_ID_JOYPAD_L2) return p.trig[0]; if (id == RETRO_DEVICE_ID_JOYPAD_R2) return p.trig[1]; return id < 16 && (p.buttons.load() >> id & 1) ? 0x7fff : 0; }
        if (idx < 2 && id < 2) return p.axis[idx * 2 + id];
    }
    return 0;
}

// ---- Auftraege an den Emulator-Thread ------------------------------------------------------------------------
std::mutex jobLock; std::condition_variable jobCv, doneCv; struct Job { std::function<int()> f; int result = 0; bool done = false; }; std::vector<Job*> jobs; bool alive = false;
int submit(std::function<int()> f) {
    std::unique_lock<std::mutex> g(jobLock); if (!alive) return -1; Job j; j.f = std::move(f); jobs.push_back(&j); jobCv.notify_all(); doneCv.wait(g, [&] { return j.done; }); return j.result;
}
void runJobs() {
    std::unique_lock<std::mutex> g(jobLock);
    while (!jobs.empty()) { Job* j = jobs.front(); jobs.erase(jobs.begin()); g.unlock(); int r = j->f(); g.lock(); j->result = r; j->done = true; doneCv.notify_all(); }
}

bool writeFile(const std::string& path, const void* d, size_t n) {
    std::string t = path + ".tmp"; FILE* f = fopen(t.c_str(), "wb"); if (!f) return false; bool ok = fwrite(d, 1, n, f) == n; ok = fflush(f) == 0 && ok; fsync(fileno(f)); ok = fclose(f) == 0 && ok; if (!ok) { remove(t.c_str()); return false; } return rename(t.c_str(), path.c_str()) == 0;
}
bool readFile(const std::string& path, std::vector<uint8_t>& o) { FILE* f = fopen(path.c_str(), "rb"); if (!f) return false; fseek(f, 0, SEEK_END); long n = ftell(f); fseek(f, 0, SEEK_SET); if (n < 0) { fclose(f); return false; } o.resize(size_t(n)); bool ok = fread(o.data(), 1, o.size(), f) == o.size(); fclose(f); return ok; }

std::string sramPath; std::vector<uint8_t> sramLast;
void loadSram() {
    size_t n = core.retro_get_memory_size(RETRO_MEMORY_SAVE_RAM); void* m = core.retro_get_memory_data(RETRO_MEMORY_SAVE_RAM); if (!n || !m) return; std::vector<uint8_t> b;
    if (readFile(sramPath, b) && !b.empty()) { memcpy(m, b.data(), std::min(n, b.size())); LOGI("Spielstand geladen: %zu Bytes", b.size()); } sramLast.assign(static_cast<uint8_t*>(m), static_cast<uint8_t*>(m) + n);
}
bool saveSram() {
    size_t n = core.retro_get_memory_size(RETRO_MEMORY_SAVE_RAM); void* m = core.retro_get_memory_data(RETRO_MEMORY_SAVE_RAM); if (!n || !m || (sramLast.size() == n && !memcmp(sramLast.data(), m, n))) return true;
    if (!writeFile(sramPath, m, n)) { LOGE("Spielstand nicht geschrieben: %s", sramPath.c_str()); return false; } sramLast.assign(static_cast<uint8_t*>(m), static_cast<uint8_t*>(m) + n); return true;
}
int saveState(const std::string& p) { size_t n = core.retro_serialize_size(); if (!n) return 0; std::vector<uint8_t> b(n); if (!core.retro_serialize(b.data(), n)) return 0; return writeFile(p, b.data(), n); }
int loadState(const std::string& p) { std::vector<uint8_t> b; if (!readFile(p, b) || b.empty()) return 0; return core.retro_unserialize(b.data(), b.size()); }

std::string str(JNIEnv* e, jstring s) { if (!s) return ""; const char* c = e->GetStringUTFChars(s, nullptr); std::string r = c; e->ReleaseStringUTFChars(s, c); return r; }
} // namespace

#define J(r, n) extern "C" JNIEXPORT r JNICALL Java_de_dmc_retro_Core_##n

J(jstring, run)(JNIEnv* e, jclass, jstring jcore, jstring jgame, jboolean intoMemory, jstring jsys, jstring jsave, jstring jassets, jstring jsram, jobjectArray opts, jstring jstate) {
    auto fail = [&](const std::string& s) { LOGE("%s", s.c_str()); return e->NewStringUTF(s.c_str()); };
    corePath = str(e, jcore); gamePath = str(e, jgame); sysDir = str(e, jsys); saveDir = str(e, jsave); assetDir = str(e, jassets); sramPath = str(e, jsram); std::string state = str(e, jstate), err;
    for (jsize i = 0; i + 1 < e->GetArrayLength(opts); i += 2) { auto k = static_cast<jstring>(e->GetObjectArrayElement(opts, i)), v = static_cast<jstring>(e->GetObjectArrayElement(opts, i + 1)); wanted[str(e, k)] = str(e, v); e->DeleteLocalRef(k); e->DeleteLocalRef(v); }
    if (!core.open(corePath.c_str(), err)) return fail("Emulator nicht ladbar: " + err);
    if (!video.init()) return fail("Grafik nicht verfuegbar");
    { std::lock_guard<std::mutex> g(jobLock); alive = true; } runJobs();
    auto stop = [&] { std::unique_lock<std::mutex> g(jobLock); alive = false; for (Job* j : jobs) { j->result = -1; j->done = true; } jobs.clear(); doneCv.notify_all(); };
    core.retro_set_environment(environment); core.retro_init(); core.retro_set_video_refresh(videoCb); core.retro_set_audio_sample(sampleCb); core.retro_set_audio_sample_batch(batchCb); core.retro_set_input_poll(pollCb); core.retro_set_input_state(inputCb);
    retro_system_info si{}; core.retro_get_system_info(&si); LOGI("Kern: %s %s, Dateien %s", si.library_name, si.library_version, si.valid_extensions);
    retro_game_info gi{}; gi.path = gamePath.c_str(); std::vector<uint8_t> data; if (intoMemory && !si.need_fullpath) { if (!readFile(gamePath, data)) { stop(); return fail("Spieldatei nicht lesbar"); } gi.data = data.data(); gi.size = data.size(); }
    if (!core.retro_load_game(&gi)) { stop(); return fail(needGl ? "GL" : "LOAD"); }
    core.retro_get_system_av_info(&av); LOGI("Bild %ux%u, %.3f fps, Ton %.0f Hz", av.geometry.base_width, av.geometry.base_height, av.timing.fps, av.timing.sample_rate);
    if (hwOn && !video.startHw()) { stop(); return fail("Der Emulator braucht eine Grafikfunktion, die hier fehlt"); }
    for (unsigned i = 0; i < 4; i++) core.retro_set_controller_port_device(i, RETRO_DEVICE_JOYPAD);
    loadSram(); audio.start(av.timing.sample_rate); if (audioCb.set_state) audioCb.set_state(true);
    if (optDisplay) optDisplay();
    // Fehlersuche: adb shell setprop debug.retrodmc 1
    char dbg[PROP_VALUE_MAX] = ""; if (__system_property_get("debug.retrodmc", dbg) > 0 && dbg[0] == '1') for (auto& k : optOrder) { std::string v; for (auto& x : options[k].values) v += x.first + "|"; LOGI("OPT %s = %s [%s]", k.c_str(), options[k].value.c_str(), v.substr(0, 300).c_str()); }
    e->CallStaticVoidMethod(cls, onReady, jboolean(core.retro_serialize_size() > 0), jint(diskOn && disk.get_num_images ? disk.get_num_images() : 0));

    double next = now(), mark = next, busy = 0, sramAt = next + 5; long frames = 0, total = 0; bool wasPaused = false; int rs[PORTS]{}, rw[PORTS]{};
    while (!quitting && !shutdownAsked) {
        runJobs();
        if (paused || !video.visible()) {
            if (!wasPaused) { audio.pause(true); saveSram(); wasPaused = true; }
            std::unique_lock<std::mutex> g(jobLock); jobCv.wait_for(g, std::chrono::milliseconds(50), [] { return !jobs.empty() || quitting; }); next = mark = now(); frames = 0; busy = 0; continue;
        }
        if (wasPaused) { audio.pause(false); wasPaused = false; }
        if (audio.broken) audio.start(av.timing.sample_rate); // z. B. beim Wechsel ins Dock
        if (avChanged) { avChanged = false; audio.start(av.timing.sample_rate); }
        double fps = av.timing.fps > 10 && av.timing.fps < 250 ? av.timing.fps : 60; int speed = vSpeed; double a = now();
        for (int i = 0; i < speed; i++) {
            if (frameTime.callback) frameTime.callback(speed > 1 ? frameTime.reference : retro_usec_t(1e6 / fps)); if (audioCb.callback) audioCb.callback();
            if (bufferStatus) { double f = audio.fill01(); bufferStatus(true, unsigned(std::min(100.0, f * 100)), f < .1); }
            if (vkOn) vk.next();
            core.retro_run(); total++; if (vkOn && i + 1 < speed) video.present(0);
        }
        double b = now(); busy += b - a;
        // Automatisches Fortsetzen: manche Kerne nehmen einen Spielstand erst nach den ersten Bildern an.
        if (!state.empty() && (total == 2 || total == 45 || total == 150)) { if (loadState(state)) { LOGI("Fortgesetzt aus %s", state.c_str()); state.clear(); message("\x01", 0); } else if (total == 150) { state.clear(); message("\x02", 0); } }
        for (int i = 0; i < PORTS; i++) if (rs[i] != rumbleS[i] || rw[i] != rumbleW[i]) { rs[i] = rumbleS[i]; rw[i] = rumbleW[i]; e->CallStaticVoidMethod(cls, onRumble, i, rs[i], rw[i]); if (e->ExceptionCheck()) e->ExceptionClear(); }
        bool match = std::fabs(displayHz - fps) < fps * .012; bool vs = vVsync && match; int skip = vSkip;
        if (vkOn || skip == 0 || total % (skip + 1) == 0) video.present(vs || (vVsync && fps < displayHz * .99) ? 1 : 0);
        double c = now();
        if (vLimit) { next += 1 / fps; if (next < c - .1 || next > c + .1) { if (next < c) sLate += long((c - next) * fps); next = c; } else if (!vs) sleepUntil(next); else next = std::max(next, c - .02); }
        else next = c;
        frames++; sFrames++;
        if (c - mark >= 1) { sFps = frames * speed / (c - mark); sRun = busy / double(frames) * 1000; mark = c; frames = 0; busy = 0; }
        if (c > sramAt) { sramAt = c + 5; saveSram(); }
    }
    runJobs(); saveSram(); stop(); audio.stop();
    if (vkOn && vk.c.device) { std::lock_guard<std::recursive_mutex> g(vk.q); vkDeviceWaitIdle(vk.c.device); }
    core.retro_unload_game(); if (hwOn && hw.context_destroy) hw.context_destroy(); core.retro_deinit(); LOGI("Spiel beendet");
    return nullptr;
}


J(void, init)(JNIEnv* e, jclass c) { e->GetJavaVM(&vm); cls = static_cast<jclass>(e->NewGlobalRef(c)); onMessage = e->GetStaticMethodID(c, "onMessage", "([BI)V"); onRumble = e->GetStaticMethodID(c, "onRumble", "(III)V"); onReady = e->GetStaticMethodID(c, "onReady", "(ZI)V"); }
J(void, surface)(JNIEnv* e, jclass, jobject s, jfloat hz) {
    displayHz = hz > 20 ? hz : 60; ANativeWindow* n = s ? ANativeWindow_fromSurface(e, s) : nullptr;
    std::unique_lock<std::mutex> g(jobLock); if (alive) { g.unlock(); submit([n] { video.window(n); return 1; }); }
    else { static Job late; late.done = false; late.f = [n] { video.window(n); return 1; }; if (n) { for (auto i = jobs.begin(); i != jobs.end(); ++i) if (*i == &late) { jobs.erase(i); break; } jobs.push_back(&late); } }
}
J(void, input)(JNIEnv*, jclass, jint p, jint b, jint lx, jint ly, jint rx, jint ry, jint l2, jint r2) { if (p < 0 || p >= PORTS) return; pad[p].buttons = uint32_t(b); const int a[] = {lx, ly, rx, ry}; for (int i = 0; i < 4; i++) pad[p].axis[i] = int16_t(a[i]); pad[p].trig[0] = int16_t(l2); pad[p].trig[1] = int16_t(r2); }
J(void, touch)(JNIEnv*, jclass, jfloat x, jfloat y, jboolean d) { auto f = [](float v, int o, int s) { return int(std::max(-1.f, std::min(1.f, (v - float(o)) / float(s) * 2 - 1)) * 32767); }; ptrX = f(x, viewX, viewW); ptrY = f(y, viewY, viewH); ptrDown = d; }
J(void, pause)(JNIEnv*, jclass, jboolean p) { paused = p; }
J(void, quit)(JNIEnv*, jclass) { quitting = true; jobCv.notify_all(); }
J(void, video)(JNIEnv*, jclass, jint shader, jint aspect, jboolean integer, jint vsync, jint speed, jint skip, jint volume, jint limit) { vShader = shader; vAspect = aspect; vInteger = integer; vVsync = vsync; vSpeed = std::max(1, speed); vSkip = skip; vVolume = volume; vLimit = limit; }
J(jint, save)(JNIEnv* e, jclass, jstring p) { std::string s = str(e, p); return submit([s] { return saveState(s); }); }
J(jint, load)(JNIEnv* e, jclass, jstring p) { std::string s = str(e, p); return submit([s] { return loadState(s); }); }
J(jint, reset)(JNIEnv*, jclass) { return submit([] { core.retro_reset(); return 1; }); }
J(jint, flush)(JNIEnv*, jclass) { return submit([] { return int(saveSram()); }); }
J(jint, redraw)(JNIEnv*, jclass) { return submit([] { video.present(0); return 1; }); }
J(jint, diskSet)(JNIEnv*, jclass, jint i) { return submit([i] { if (!diskOn || i < 0 || unsigned(i) >= disk.get_num_images()) return 0; return int(disk.set_eject_state(true) && disk.set_image_index(unsigned(i)) && disk.set_eject_state(false)); }); }
J(jint, diskGet)(JNIEnv*, jclass) { return submit([] { return diskOn && disk.get_image_index ? int(disk.get_image_index()) : 0; }); }
J(jintArray, shot)(JNIEnv* e, jclass) {
    std::vector<uint8_t> o; int w = 0, h = 0; submit([&] { o = video.shot(w, h); return 1; }); if (o.empty()) return nullptr;
    std::vector<jint> p(size_t(w) * size_t(h) + 2); p[0] = w; p[1] = h; for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) { auto* q = &o[size_t(((h - 1 - y) * w + x) * 4)]; p[size_t(y * w + x + 2)] = jint(0xff000000u | uint32_t(q[0]) << 16 | uint32_t(q[1]) << 8 | q[2]); }
    jintArray a = e->NewIntArray(jsize(p.size())); e->SetIntArrayRegion(a, 0, jsize(p.size()), p.data()); return a;
}
J(jdoubleArray, stats)(JNIEnv* e, jclass) { double d[] = {sFps, sRun, double(sFrames), double(sLate), double(sUnder), av.timing.fps, double(av.geometry.base_width), double(av.geometry.base_height), double(video.w), double(video.h)}; jdoubleArray a = e->NewDoubleArray(10); e->SetDoubleArrayRegion(a, 0, 10, d); return a; }
/** Je Option eine Zeile: Schluessel, Gruppe, Name, Erklaerung, Wert, Standard, dann Wert=Beschriftung. Getrennt durch das Zeichen 31. */
J(jobjectArray, options)(JNIEnv* e, jclass) {
    std::lock_guard<std::mutex> g(optLock); std::vector<std::string> l; for (auto& k : optOrder) { auto& o = options[k]; if (!o.visible) continue; std::string s = k + "\x1f" + o.group + "\x1f" + o.label + "\x1f" + o.info + "\x1f" + o.value + "\x1f" + o.def; for (auto& v : o.values) s += "\x1f" + v.first + "\x1f" + v.second; l.push_back(s); }
    jobjectArray a = e->NewObjectArray(jsize(l.size()), e->FindClass("[B"), nullptr); for (size_t i = 0; i < l.size(); i++) { jbyteArray b = e->NewByteArray(jsize(l[i].size())); e->SetByteArrayRegion(b, 0, jsize(l[i].size()), reinterpret_cast<const jbyte*>(l[i].data())); e->SetObjectArrayElement(a, jsize(i), b); e->DeleteLocalRef(b); } return a;
}
J(void, option)(JNIEnv* e, jclass, jstring k, jstring v) { std::string a = str(e, k), b = str(e, v); { std::lock_guard<std::mutex> g(optLock); auto i = options.find(a); if (i == options.end()) return; i->second.value = b; } optDirty = true; submit([] { if (optDisplay) optDisplay(); return 1; }); }
