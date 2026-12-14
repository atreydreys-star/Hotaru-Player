#include <jni.h>
#include <stdint.h>
#include "surround.h"

JNIEXPORT jlong JNICALL
Java_ru_vlad_valerioncinema_SurroundSink_open(JNIEnv *env, jclass cls, jint ch, jint hz) {
    return (jlong)(intptr_t)surround_open(ch, hz);
}
JNIEXPORT jint JNICALL
Java_ru_vlad_valerioncinema_SurroundSink_encode(JNIEnv *env, jclass cls, jlong handle,
                                                jobject pcm, jint channels, jobject output) {
    jlong cap = (*env)->GetDirectBufferCapacity(env, output);
    if ((channels != 6 && channels != 8) ||
        (*env)->GetDirectBufferCapacity(env, pcm) < 1536 * channels * 2 ||
        cap < 1 || cap > INT32_MAX) return -1;
    return surround_encode((Surround *)(intptr_t)handle,
                           (*env)->GetDirectBufferAddress(env, pcm),
                           (*env)->GetDirectBufferAddress(env, output), (int)cap);
}
JNIEXPORT void JNICALL
Java_ru_vlad_valerioncinema_SurroundSink_close(JNIEnv *env, jclass cls, jlong handle) {
    surround_close((Surround *)(intptr_t)handle);
}
