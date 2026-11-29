#include <jni.h>
#include <android/asset_manager.h>
#include <android/asset_manager_jni.h>
#include <android/log.h>

#include <vector>

#include "soundai_core.h"

#define TAG "SoundAI"

extern "C" {

JNIEXPORT jlong JNICALL
Java_com_demerdash_soundplayer_ai_NativeAi_nInit(JNIEnv *env, jclass, jobject jam, jstring jpath) {
    AAssetManager *am = AAssetManager_fromJava(env, jam);
    if (!am) return 0;
    const char *path = env->GetStringUTFChars(jpath, nullptr);
    AAsset *asset = AAssetManager_open(am, path, AASSET_MODE_BUFFER);
    env->ReleaseStringUTFChars(jpath, path);
    if (!asset) {
        __android_log_print(ANDROID_LOG_WARN, TAG, "model asset missing");
        return 0;
    }
    const void *buf = AAsset_getBuffer(asset);
    size_t len = (size_t) AAsset_getLength64(asset);
    whisper_context *ctx = buf ? soundai::load(buf, len) : nullptr;
    AAsset_close(asset);
    __android_log_print(ANDROID_LOG_INFO, TAG, "whisper model %s (%zu bytes)", ctx ? "loaded" : "FAILED", len);
    return (jlong) ctx;
}

JNIEXPORT jfloatArray JNICALL
Java_com_demerdash_soundplayer_ai_NativeAi_nDetect(JNIEnv *env, jclass, jlong h, jfloatArray jpcm, jint threads) {
    whisper_context *ctx = (whisper_context *) h;
    if (!ctx || !jpcm) return nullptr;
    jsize n = env->GetArrayLength(jpcm);
    std::vector<float> pcm((size_t) n);
    env->GetFloatArrayRegion(jpcm, 0, n, pcm.data());
    std::vector<float> probs;
    int top = soundai::detect(ctx, pcm.data(), (int) n, threads, probs);
    if (top < 0 || probs.empty()) return nullptr;
    jfloatArray out = env->NewFloatArray((jsize) probs.size());
    env->SetFloatArrayRegion(out, 0, (jsize) probs.size(), probs.data());
    return out;
}

JNIEXPORT jstring JNICALL
Java_com_demerdash_soundplayer_ai_NativeAi_nLangCode(JNIEnv *env, jclass, jint id) {
    const char *s = soundai::lang_code(id);
    return s ? env->NewStringUTF(s) : nullptr;
}

JNIEXPORT jint JNICALL
Java_com_demerdash_soundplayer_ai_NativeAi_nLangCount(JNIEnv *, jclass) {
    return soundai::lang_count();
}

JNIEXPORT void JNICALL
Java_com_demerdash_soundplayer_ai_NativeAi_nFree(JNIEnv *, jclass, jlong h) {
    soundai::release((whisper_context *) h);
}

}
