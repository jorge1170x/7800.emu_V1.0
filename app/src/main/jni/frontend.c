/* Minimal libretro frontend for the ProSystem core. GPL-2.0-or-later. */
#include <jni.h>
#include <android/bitmap.h>
#include <dlfcn.h>
#include <stdbool.h>
#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>

struct game_info { const char *path; const void *data; size_t size; const char *meta; };
struct geometry { unsigned base_w, base_h, max_w, max_h; float aspect; };
struct av_info { struct geometry geo; struct { double fps, rate; } timing; };

static void *core;
static void (*r_init)(void), (*r_run)(void), (*r_reset)(void), (*r_unload)(void), (*r_deinit)(void);
static bool (*r_load)(const struct game_info *);
static void (*r_av)(struct av_info *);
static size_t (*r_size)(void);
static bool (*r_save)(void *, size_t), (*r_restore)(const void *, size_t);

static int fmt, fw = 320, fh = 240, nsamp, buttons, loaded;
static uint32_t pixels[1024 * 512];
static int16_t samples[16384];
static char sysdir[512];
static void *rom;

static bool env_cb(unsigned cmd, void *data) {
    switch (cmd) {
    case 3:  *(bool *)data = true; return true;            /* can dupe frames */
    case 9:
    case 31: *(const char **)data = sysdir; return true;   /* system/save dir */
    case 10: fmt = *(const int *)data; return true;        /* pixel format */
    default: return false;
    }
}
static void video_cb(const void *d, unsigned w, unsigned h, size_t pitch) {
    if (!d || w > 1024 || h > 512) return;
    fw = w; fh = h;
    for (unsigned y = 0; y < h; y++) {
        const uint8_t *row = (const uint8_t *)d + y * pitch;
        for (unsigned x = 0; x < w; x++) {
            unsigned r, g, b;
            if (fmt == 1) {
                uint32_t p = ((const uint32_t *)row)[x];
                r = (p >> 16) & 255; g = (p >> 8) & 255; b = p & 255;
            } else {
                uint16_t p = ((const uint16_t *)row)[x];
                if (fmt == 2) { r = p >> 11; g = (p >> 5) & 63; g = (g << 2) | (g >> 4); }
                else { r = (p >> 10) & 31; g = (p >> 5) & 31; g = (g << 3) | (g >> 2); }
                b = p & 31; r = (r << 3) | (r >> 2); b = (b << 3) | (b >> 2);
            }
            pixels[y * w + x] = 0xff000000u | (b << 16) | (g << 8) | r; /* RGBA in memory */
        }
    }
}
static size_t batch_cb(const int16_t *d, size_t frames) {
    size_t n = frames * 2;
    if (nsamp + n > 16384) n = 16384 - nsamp;
    memcpy(samples + nsamp, d, n * 2);
    nsamp += n;
    return frames;
}
static void sample_cb(int16_t l, int16_t r) { int16_t s[2] = { l, r }; batch_cb(s, 1); }
static void poll_cb(void) {}
static int16_t input_cb(unsigned port, unsigned dev, unsigned idx, unsigned id) {
    return port == 0 && dev == 1 && id < 16 ? (buttons >> id) & 1 : 0;
}

#define FN(name) Java_com_homebrew_seventyeight_Core_##name
#define SYM(v, n) if (!(*(void **)&v = dlsym(core, n))) return 0

static void unload(void) {
    if (loaded) { r_unload(); r_deinit(); loaded = 0; }
    free(rom); rom = NULL;
}

/* Returns {fps*1000, sample rate}, or null on failure. */
JNIEXPORT jintArray JNICALL FN(load)(JNIEnv *e, jclass c, jstring jpath, jstring jdir) {
    void (*set_env)(bool (*)(unsigned, void *)), (*set_video)(void *), (*set_sample)(void *),
         (*set_batch)(void *), (*set_poll)(void *), (*set_input)(void *);
    if (!core && !(core = dlopen("libretro.so", RTLD_NOW | RTLD_LOCAL))) return 0;
    SYM(r_init, "retro_init"); SYM(r_run, "retro_run"); SYM(r_reset, "retro_reset");
    SYM(r_unload, "retro_unload_game"); SYM(r_deinit, "retro_deinit");
    SYM(r_load, "retro_load_game"); SYM(r_av, "retro_get_system_av_info");
    SYM(r_size, "retro_serialize_size"); SYM(r_save, "retro_serialize");
    SYM(r_restore, "retro_unserialize");
    SYM(set_env, "retro_set_environment"); SYM(set_video, "retro_set_video_refresh");
    SYM(set_sample, "retro_set_audio_sample"); SYM(set_batch, "retro_set_audio_sample_batch");
    SYM(set_poll, "retro_set_input_poll"); SYM(set_input, "retro_set_input_state");
    unload();

    const char *dir = (*e)->GetStringUTFChars(e, jdir, 0);
    snprintf(sysdir, sizeof sysdir, "%s", dir);
    (*e)->ReleaseStringUTFChars(e, jdir, dir);
    const char *path = (*e)->GetStringUTFChars(e, jpath, 0);
    FILE *f = fopen(path, "rb");
    long len = 0;
    if (f) { fseek(f, 0, SEEK_END); len = ftell(f); rewind(f); }
    bool ok = f && len > 0 && (rom = malloc(len)) && fread(rom, 1, len, f) == (size_t)len;
    if (f) fclose(f);
    if (ok) {
        set_env(env_cb); set_video(video_cb); set_sample(sample_cb);
        set_batch(batch_cb); set_poll(poll_cb); set_input(input_cb);
        r_init();
        struct game_info info = { path, rom, (size_t)len, NULL };
        ok = r_load(&info);
        if (!ok) r_deinit();
    }
    (*e)->ReleaseStringUTFChars(e, jpath, path);
    if (!ok) return 0;
    loaded = 1; nsamp = 0;
    struct av_info av; memset(&av, 0, sizeof av); r_av(&av);
    jint v[2] = { (jint)(av.timing.fps * 1000), (jint)av.timing.rate };
    jintArray out = (*e)->NewIntArray(e, 2);
    (*e)->SetIntArrayRegion(e, out, 0, 2, v);
    return out;
}

/* Runs one frame; returns number of audio shorts written. */
JNIEXPORT jint JNICALL FN(run)(JNIEnv *e, jclass c, jint pad, jshortArray audio) {
    if (!loaded) return 0;
    buttons = pad; nsamp = 0;
    r_run();
    int n = (*e)->GetArrayLength(e, audio);
    if (nsamp < n) n = nsamp;
    (*e)->SetShortArrayRegion(e, audio, 0, n, samples);
    return n;
}

/* Copies the frame into the bitmap; returns width<<16 | height. */
JNIEXPORT jint JNICALL FN(frame)(JNIEnv *e, jclass c, jobject bmp) {
    AndroidBitmapInfo i; void *dst;
    if (AndroidBitmap_getInfo(e, bmp, &i) || AndroidBitmap_lockPixels(e, bmp, &dst)) return 0;
    int w = fw < (int)i.width ? fw : (int)i.width, h = fh < (int)i.height ? fh : (int)i.height;
    for (int y = 0; y < h; y++)
        memcpy((uint8_t *)dst + y * i.stride, pixels + y * fw, w * 4);
    AndroidBitmap_unlockPixels(e, bmp);
    return (w << 16) | h;
}

JNIEXPORT jboolean JNICALL FN(state)(JNIEnv *e, jclass c, jstring jpath, jboolean save) {
    if (!loaded) return 0;
    size_t n = r_size();
    void *buf = n ? malloc(n) : NULL;
    const char *path = (*e)->GetStringUTFChars(e, jpath, 0);
    FILE *f = buf ? fopen(path, save ? "wb" : "rb") : NULL;
    bool ok = false;
    if (f) {
        if (save) ok = r_save(buf, n) && fwrite(buf, 1, n, f) == n;
        else ok = fread(buf, 1, n, f) == n && r_restore(buf, n);
        if (fclose(f)) ok = false;
    }
    (*e)->ReleaseStringUTFChars(e, jpath, path);
    free(buf);
    return ok;
}

JNIEXPORT void JNICALL FN(close)(JNIEnv *e, jclass c) { unload(); }
