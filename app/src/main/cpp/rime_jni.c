#include <dlfcn.h>
#include <jni.h>
#include <stdio.h>
#include <string.h>
#include <rime_api.h>
#include "utf8.h"

static RimeApi *rime;
static int initialized;

JNIEXPORT jlong JNICALL
Java_io_github_bhzhao19_minitinyasr_Pinyin_nativeOpen(JNIEnv *env, jclass cls,
                                                    jstring shared, jstring user) {
    (void) cls;
    if (!rime) {
        void *library = dlopen("librime.so", RTLD_NOW | RTLD_LOCAL);
        if (!library) return 0;
        RimeApi *(*get_api)(void) = (RimeApi *(*)(void)) dlsym(library, "rime_get_api");
        RimeApi *api = get_api ? get_api() : NULL;
        if (!api || !RIME_API_AVAILABLE(api, candidate_list_from_index) ||
            !RIME_API_AVAILABLE(api, get_version) || strcmp(api->get_version(), "1.10.0") != 0) {
            dlclose(library);
            return 0;
        }
        rime = api;
    }
    if (!initialized) {
        const char *shared_dir = (*env)->GetStringUTFChars(env, shared, NULL);
        if (!shared_dir) return 0;
        const char *user_dir = (*env)->GetStringUTFChars(env, user, NULL);
        if (!user_dir) {
            (*env)->ReleaseStringUTFChars(env, shared, shared_dir);
            return 0;
        }
        RIME_STRUCT(RimeTraits, traits);
        traits.shared_data_dir = shared_dir;
        traits.user_data_dir = user_dir;
        traits.app_name = "rime.minitinyasr";
        traits.distribution_name = "Mini TinyASR Keyboard";
        traits.distribution_code_name = "minitinyasr";
        traits.distribution_version = "1";
        traits.min_log_level = 2;
        traits.log_dir = "";
        rime->setup(&traits);
        rime->deployer_initialize(&traits);
        Bool deployed = rime->deploy();
        if (deployed) rime->initialize(&traits);
        (*env)->ReleaseStringUTFChars(env, user, user_dir);
        (*env)->ReleaseStringUTFChars(env, shared, shared_dir);
        if (!deployed) return 0;
        initialized = 1;
    }
    RimeSessionId session = rime->create_session();
    if (session && !rime->select_schema(session, "luna_pinyin_simp")) {
        rime->destroy_session(session);
        return 0;
    }
    if (session) rime->set_option(session, "zh_simp", True);
    return (jlong) session;
}

JNIEXPORT void JNICALL
Java_io_github_bhzhao19_minitinyasr_Pinyin_nativeKey(JNIEnv *env, jclass cls, jlong session, jint key) {
    (void) env;
    (void) cls;
    rime->process_key((RimeSessionId) session, key, 0);
}

JNIEXPORT jstring JNICALL
Java_io_github_bhzhao19_minitinyasr_Pinyin_nativeInput(JNIEnv *env, jclass cls, jlong session) {
    (void) cls;
    return utf8_string(env, rime->get_input((RimeSessionId) session));
}

JNIEXPORT void JNICALL
Java_io_github_bhzhao19_minitinyasr_Pinyin_nativeSetInput(JNIEnv *env, jclass cls, jlong session,
                                                        jstring input) {
    (void) cls;
    const char *raw = (*env)->GetStringUTFChars(env, input, NULL);
    if (!raw) return;
    rime->set_input((RimeSessionId) session, raw);
    (*env)->ReleaseStringUTFChars(env, input, raw);
}

JNIEXPORT void JNICALL
Java_io_github_bhzhao19_minitinyasr_Pinyin_nativeSelect(JNIEnv *env, jclass cls, jlong session, jint index) {
    (void) env;
    (void) cls;
    rime->select_candidate((RimeSessionId) session, (size_t) index);
}

JNIEXPORT jstring JNICALL
Java_io_github_bhzhao19_minitinyasr_Pinyin_nativeCommit(JNIEnv *env, jclass cls, jlong session) {
    (void) cls;
    RIME_STRUCT(RimeCommit, commit);
    if (!rime->get_commit((RimeSessionId) session, &commit)) return NULL;
    jstring text = utf8_string(env, commit.text);
    rime->free_commit(&commit);
    return text;
}

JNIEXPORT jstring JNICALL
Java_io_github_bhzhao19_minitinyasr_Pinyin_nativePreedit(JNIEnv *env, jclass cls, jlong session) {
    (void) cls;
    RIME_STRUCT(RimeContext, context);
    if (!rime->get_context((RimeSessionId) session, &context)) return NULL;
    jstring text = utf8_string(env, context.composition.preedit);
    rime->free_context(&context);
    return text;
}

JNIEXPORT jobjectArray JNICALL
Java_io_github_bhzhao19_minitinyasr_Pinyin_nativeCandidates(JNIEnv *env, jclass cls, jlong session,
                                                          jint start, jint limit) {
    (void) cls;
    jclass string = (*env)->FindClass(env, "java/lang/String");
    if (!string) return NULL;
    jobjectArray page = (*env)->NewObjectArray(env, limit, string, NULL);
    if (!page) return NULL;
    RimeCandidateListIterator iterator = {0};
    if (rime->candidate_list_from_index((RimeSessionId) session, &iterator, start)) {
        for (int i = 0; i < limit && rime->candidate_list_next(&iterator); i++) {
            jstring text = utf8_string(env, iterator.candidate.text);
            if (!text) break;
            (*env)->SetObjectArrayElement(env, page, i, text);
            (*env)->DeleteLocalRef(env, text);
        }
        rime->candidate_list_end(&iterator);
    }
    return page;
}

JNIEXPORT void JNICALL
Java_io_github_bhzhao19_minitinyasr_Pinyin_nativeClear(JNIEnv *env, jclass cls, jlong session) {
    (void) env;
    (void) cls;
    rime->clear_composition((RimeSessionId) session);
}

JNIEXPORT void JNICALL
Java_io_github_bhzhao19_minitinyasr_Pinyin_nativeClose(JNIEnv *env, jclass cls, jlong session) {
    (void) env;
    (void) cls;
    rime->destroy_session((RimeSessionId) session);
}
