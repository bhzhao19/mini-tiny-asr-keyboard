#ifndef MINI_TINY_ASR_UTF8_H
#define MINI_TINY_ASR_UTF8_H

#include <jni.h>
#include <string.h>

// JNI's NewStringUTF accepts modified UTF-8. The engines return standard UTF-8.
static jstring utf8_string(JNIEnv *env, const char *text) {
    if (!text) return NULL;
    jsize length = (jsize) strlen(text);
    jbyteArray bytes = (*env)->NewByteArray(env, length);
    if (!bytes) return NULL;
    (*env)->SetByteArrayRegion(env, bytes, 0, length, (const jbyte *) text);
    jclass cls = (*env)->FindClass(env, "java/lang/String");
    if (!cls) return NULL;
    jmethodID constructor = (*env)->GetMethodID(env, cls, "<init>", "([BLjava/lang/String;)V");
    if (!constructor) return NULL;
    jstring charset = (*env)->NewStringUTF(env, "UTF-8");
    if (!charset) return NULL;
    jstring result = (*env)->NewObject(env, cls, constructor, bytes, charset);
    (*env)->DeleteLocalRef(env, charset);
    (*env)->DeleteLocalRef(env, cls);
    (*env)->DeleteLocalRef(env, bytes);
    return result;
}

#endif
