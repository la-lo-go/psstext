#include <jni.h>
#include <stdlib.h>
#include <string.h>
#include "needle.h"

// The engine keeps one speech model for the process and cannot unload it. The weights buffer stays alive for the process.
static unsigned char *weights = NULL;

#define OUT_CAPACITY (512 * 1024)

JNIEXPORT jint JNICALL
Java_dev_lalogo_psstext_engine_WhistleNative_load(JNIEnv *env, jclass cls, jbyteArray data) {
    if (weights != NULL) return 0;
    jsize n = (*env)->GetArrayLength(env, data);
    unsigned char *copy = malloc((size_t) n);
    if (copy == NULL) return -1;
    (*env)->GetByteArrayRegion(env, data, 0, n, (jbyte *) copy);
    int rc = needle_load(copy, (unsigned long long) n);
    if (rc < 0) {
        free(copy);
        return rc;
    }
    weights = copy;
    return rc;
}

JNIEXPORT jbyteArray JNICALL
Java_dev_lalogo_psstext_engine_WhistleNative_lastError(JNIEnv *env, jclass cls) {
    const char *e = needle_last_error();
    if (e == NULL) e = "";
    jsize len = (jsize) strlen(e);
    jbyteArray result = (*env)->NewByteArray(env, len);
    (*env)->SetByteArrayRegion(env, result, 0, len, (const jbyte *) e);
    return result;
}

// Returns UTF-8 JSON bytes, or null on failure. Bytes, not a jstring: modified UTF-8 breaks on 4-byte characters.
JNIEXPORT jbyteArray JNICALL
Java_dev_lalogo_psstext_engine_WhistleNative_transcribe(JNIEnv *env, jclass cls, jfloatArray pcm, jstring language, jboolean words) {
    jsize samples = (*env)->GetArrayLength(env, pcm);
    char *out = malloc(OUT_CAPACITY);
    if (out == NULL) return NULL;
    out[0] = 0;
    const char *lang = language == NULL ? NULL : (*env)->GetStringUTFChars(env, language, NULL);
    jfloat *data = (*env)->GetFloatArrayElements(env, pcm, NULL);
    int rc = needle_transcribe(data, samples, lang, NULL, words ? 1 : 0, out, OUT_CAPACITY);
    (*env)->ReleaseFloatArrayElements(env, pcm, data, JNI_ABORT);
    if (lang != NULL) (*env)->ReleaseStringUTFChars(env, language, lang);
    jbyteArray result = NULL;
    if (rc >= 0) {
        jsize len = (jsize) strlen(out);
        result = (*env)->NewByteArray(env, len);
        (*env)->SetByteArrayRegion(env, result, 0, len, (const jbyte *) out);
    }
    free(out);
    return result;
}
