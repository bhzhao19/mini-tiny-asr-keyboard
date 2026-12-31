// JNI bridge to TinyASR (https://github.com/dkaraush/tinyasr, Apache-2.0).
// All native objects are used from a single Java engine thread (see AsrEngine.java),
// which matches TinyASR's "not thread-safe per object" contract.
#define _GNU_SOURCE
#include <jni.h>
#include <stdint.h>
#include <string.h>
#include <time.h>
#include <stdio.h>
#include <sched.h>

#include "tinyasr.h"
#include "utf8.h"

static char g_last_error[1024] = "";

static double monotonic_clock(void) {
    struct timespec ts;
    clock_gettime(CLOCK_MONOTONIC, &ts);
    return (double)ts.tv_sec + (double)ts.tv_nsec / 1e9;
}

// Pin the calling thread to the big-core cluster, as recommended by tinyasr.h
// for Snapdragon cores. Returns the number of big cores found (0 = unknown).
static jint pin_to_big_cores(void) {
    int cap[CPU_SETSIZE] = {0}, max = 0, big = 0;
    for (int n = 0; n < CPU_SETSIZE; n++) {
        char path[64];
        snprintf(path, sizeof path, "/sys/devices/system/cpu/cpu%d/cpu_capacity", n);
        FILE *f = fopen(path, "r");
        if (f == NULL) continue;
        int v = 0;
        if (fscanf(f, "%d", &v) == 1) {
            cap[n] = v;
            if (v > max) max = v;
        }
        fclose(f);
    }
    if (max <= 0) return 0;
    cpu_set_t set;
    CPU_ZERO(&set);
    for (int i = 0; i < CPU_SETSIZE; i++) {
        if (cap[i] * 10 >= max * 9) {
            CPU_SET(i, &set);
            big++;
        }
    }
    return big > 0 && sched_setaffinity(0, sizeof set, &set) == 0 ? big : 0;
}

static const char *jstring_to_utf(JNIEnv *env, jstring s) {
    return (*env)->GetStringUTFChars(env, s, NULL);
}

JNIEXPORT jint JNICALL
Java_io_github_bhzhao19_minitinyasr_AsrEngine_nativePinBigCores(JNIEnv *env, jclass clazz) {
    (void)env; (void)clazz;
    return pin_to_big_cores();
}

JNIEXPORT jlong JNICALL
Java_io_github_bhzhao19_minitinyasr_AsrEngine_nativeLoad(JNIEnv *env, jclass clazz,
                                               jstring asrPath, jstring vadPath) {
    (void)clazz;
    const char *asr = jstring_to_utf(env, asrPath);
    const char *vad = jstring_to_utf(env, vadPath);
    char err[512] = "";
    tinyasr_models *m = tinyasr_load_file(asr != NULL ? asr : "", vad != NULL ? vad : "", err, sizeof err);
    if (asr != NULL) (*env)->ReleaseStringUTFChars(env, asrPath, asr);
    if (vad != NULL) (*env)->ReleaseStringUTFChars(env, vadPath, vad);
    if (m == NULL) {
        snprintf(g_last_error, sizeof g_last_error, "%s", err);
        return 0;
    }
    // Snapdragon 8 Elite: 2 threads on the big cores measured ~1.5x (tinyasr.h).
    tinyasr_set_threads(m, 2);
    return (jlong)(intptr_t)m;
}

JNIEXPORT jlong JNICALL
Java_io_github_bhzhao19_minitinyasr_AsrEngine_nativeSessionNew(JNIEnv *env, jclass clazz,
                                                    jlong modelsPtr, jstring lang) {
    (void)clazz;
    const char *l = jstring_to_utf(env, lang);
    char err[512] = "";
    tinyasr_session *s = tinyasr_session_new((const tinyasr_models *)(intptr_t)modelsPtr,
                                             l != NULL ? l : "", monotonic_clock, 4, 0, err, sizeof err);
    if (l != NULL) (*env)->ReleaseStringUTFChars(env, lang, l);
    if (s == NULL) {
        snprintf(g_last_error, sizeof g_last_error, "%s", err);
        return 0;
    }
    return (jlong)(intptr_t)s;
}

JNIEXPORT jstring JNICALL
Java_io_github_bhzhao19_minitinyasr_AsrEngine_nativeSessionPush(JNIEnv *env, jclass clazz,
                                                     jlong sessionPtr, jfloatArray chunk) {
    (void)clazz;
    tinyasr_session *s = (tinyasr_session *)(intptr_t)sessionPtr;
    if (s == NULL || chunk == NULL) return NULL;
    jsize n = (*env)->GetArrayLength(env, chunk);
    jfloat *data = (*env)->GetFloatArrayElements(env, chunk, NULL);
    if (data == NULL) return NULL;
    const char *json = tinyasr_session_push(s, (const float *)data, (size_t)n);
    (*env)->ReleaseFloatArrayElements(env, chunk, data, JNI_ABORT);
    if (json == NULL) return NULL;
    return utf8_string(env, json);
}

JNIEXPORT jstring JNICALL
Java_io_github_bhzhao19_minitinyasr_AsrEngine_nativeSessionFinish(JNIEnv *env, jclass clazz, jlong sessionPtr) {
    (void)clazz;
    tinyasr_session *s = (tinyasr_session *)(intptr_t)sessionPtr;
    if (s == NULL) return NULL;
    const char *json = tinyasr_session_finish(s);
    if (json == NULL) return NULL;
    return utf8_string(env, json);
}

JNIEXPORT void JNICALL
Java_io_github_bhzhao19_minitinyasr_AsrEngine_nativeSessionFree(JNIEnv *env, jclass clazz, jlong sessionPtr) {
    (void)env; (void)clazz;
    tinyasr_session_free((tinyasr_session *)(intptr_t)sessionPtr);
}

JNIEXPORT void JNICALL
Java_io_github_bhzhao19_minitinyasr_AsrEngine_nativeModelsFree(JNIEnv *env, jclass clazz, jlong modelsPtr) {
    (void)env; (void)clazz;
    tinyasr_free((tinyasr_models *)(intptr_t)modelsPtr);
}

JNIEXPORT jstring JNICALL
Java_io_github_bhzhao19_minitinyasr_AsrEngine_nativeLastError(JNIEnv *env, jclass clazz) {
    (void)clazz;
    return (*env)->NewStringUTF(env, g_last_error);
}
