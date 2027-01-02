#include <jni.h>
#include <tinyasr.h>
#include <algorithm>
#include <string>

namespace {
struct TinyAsrHandle { tinyasr_models *models = nullptr; };
void throwJava(JNIEnv *env, const char *message) {
    jclass type = env->FindClass("java/lang/IllegalStateException");
    if (type != nullptr) env->ThrowNew(type, message != nullptr ? message : "TinyASR native operation failed.");
}
}

extern "C" JNIEXPORT jint JNICALL
Java_com_deadshot_ai_core_audio_TinyAsrNative_nativeVersion(JNIEnv *, jobject) {
    return static_cast<jint>(tinyasr_version());
}

extern "C" JNIEXPORT jlong JNICALL
Java_com_deadshot_ai_core_audio_TinyAsrNative_nativeLoad(JNIEnv *env, jobject, jstring asrPath, jstring vadPath) {
    if (asrPath == nullptr || vadPath == nullptr) {
        throwJava(env, "TinyASR model and VAD paths are required.");
        return 0;
    }
    const char *asr = env->GetStringUTFChars(asrPath, nullptr);
    const char *vad = env->GetStringUTFChars(vadPath, nullptr);
    if (asr == nullptr || vad == nullptr) {
        if (asr != nullptr) env->ReleaseStringUTFChars(asrPath, asr);
        if (vad != nullptr) env->ReleaseStringUTFChars(vadPath, vad);
        return 0;
    }
    char error[512] = {};
    tinyasr_models *models = tinyasr_load_file(asr, vad, error, sizeof(error));
    env->ReleaseStringUTFChars(asrPath, asr);
    env->ReleaseStringUTFChars(vadPath, vad);
    if (models == nullptr) {
        throwJava(env, error[0] ? error : "TinyASR rejected the model files.");
        return 0;
    }
    tinyasr_set_threads(models, 1);
    auto *handle = new TinyAsrHandle();
    handle->models = models;
    return reinterpret_cast<jlong>(handle);
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_deadshot_ai_core_audio_TinyAsrNative_nativeTranscribe(
    JNIEnv *env, jobject, jlong rawHandle, jstring language, jfloatArray audio
) {
    auto *handle = reinterpret_cast<TinyAsrHandle *>(rawHandle);
    if (handle == nullptr || handle->models == nullptr || language == nullptr || audio == nullptr) {
        throwJava(env, "TinyASR recognizer is not initialized.");
        return nullptr;
    }
    const char *lang = env->GetStringUTFChars(language, nullptr);
    if (lang == nullptr) return nullptr;
    const jsize length = env->GetArrayLength(audio);
    if (length < 8000 || length > 240000) {
        env->ReleaseStringUTFChars(language, lang);
        throwJava(env, "TinyASR requires 0.5–15 seconds of 16 kHz mono PCM.");
        return nullptr;
    }
    jfloat *samples = env->GetFloatArrayElements(audio, nullptr);
    if (samples == nullptr) {
        env->ReleaseStringUTFChars(language, lang);
        return nullptr;
    }
    char error[512] = {};
    tinyasr_file *file = tinyasr_file_new(handle->models, lang, 0, error, sizeof(error));
    env->ReleaseStringUTFChars(language, lang);
    if (file == nullptr) {
        env->ReleaseFloatArrayElements(audio, samples, JNI_ABORT);
        throwJava(env, error[0] ? error : "TinyASR could not create a recognition session.");
        return nullptr;
    }

    std::string output;
    constexpr jsize CHUNK_SAMPLES = 4096;
    for (jsize offset = 0; offset < length; offset += CHUNK_SAMPLES) {
        const jsize count = std::min(CHUNK_SAMPLES, length - offset);
        tinyasr_file_push(file, samples + offset, static_cast<size_t>(count));
        const char *ready = nullptr;
        while ((ready = tinyasr_file_next(file)) != nullptr) {
            if (!output.empty()) output.push_back('\n');
            output.append(ready);
        }
    }
    tinyasr_file_finish(file);
    const char *ready = nullptr;
    while ((ready = tinyasr_file_next(file)) != nullptr) {
        if (!output.empty()) output.push_back('\n');
        output.append(ready);
    }
    tinyasr_file_free(file);
    env->ReleaseFloatArrayElements(audio, samples, JNI_ABORT);
    return env->NewStringUTF(output.c_str());
}

extern "C" JNIEXPORT void JNICALL
Java_com_deadshot_ai_core_audio_TinyAsrNative_nativeFree(JNIEnv *, jobject, jlong rawHandle) {
    auto *handle = reinterpret_cast<TinyAsrHandle *>(rawHandle);
    if (handle == nullptr) return;
    if (handle->models != nullptr) tinyasr_free(handle->models);
    handle->models = nullptr;
    delete handle;
}
