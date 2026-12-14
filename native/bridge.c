#include <jni.h>
#include <stdint.h>
#include "surround.h"
#include "decode.h"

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

JNIEXPORT jlong JNICALL
Java_ru_vlad_valerioncinema_MovieAudioDecoder_create(JNIEnv *env, jclass cls, jint codec, jbyteArray init) {
    int size = init ? (*env)->GetArrayLength(env, init) : 0;
    if (size > 65536) return 0;
    jbyte *extra = size ? (*env)->GetByteArrayElements(env, init, NULL) : NULL;
    if (size && !extra) return 0;
    MovieDecoder *m = movie_open(codec, (const uint8_t *)extra, size);
    if (extra) (*env)->ReleaseByteArrayElements(env, init, extra, JNI_ABORT);
    return (jlong)(intptr_t)m;
}

JNIEXPORT jint JNICALL
Java_ru_vlad_valerioncinema_MovieAudioDecoder_read(JNIEnv *env, jclass cls, jlong handle, jobject input,
                                                   jint offset, jint size, jobject out, jboolean reset) {
    MovieDecoder *m = (MovieDecoder *)(intptr_t)handle;
    jlong cap = (*env)->GetDirectBufferCapacity(env, out);
    if (!m || offset < 0 || size <= 0 || cap <= 0 || cap > INT32_MAX ||
        (jlong)offset + size > (*env)->GetDirectBufferCapacity(env, input)) return -1;
    uint8_t *src = (*env)->GetDirectBufferAddress(env, input);
    if (!src) return -1;
    if (reset) movie_flush(m);
    return movie_decode(m, src + offset, size, (*env)->GetDirectBufferAddress(env, out), (int)cap);
}

JNIEXPORT jint JNICALL
Java_ru_vlad_valerioncinema_MovieAudioDecoder_channels(JNIEnv *env, jclass cls, jlong handle) {
    return movie_channels((MovieDecoder *)(intptr_t)handle);
}

JNIEXPORT void JNICALL
Java_ru_vlad_valerioncinema_MovieAudioDecoder_destroy(JNIEnv *env, jclass cls, jlong handle) {
    movie_close((MovieDecoder *)(intptr_t)handle);
}
