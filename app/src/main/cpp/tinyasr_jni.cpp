#include <jni.h>
#include <algorithm>
#include <cstdint>
#include <fstream>
#include <iterator>
#include <string>
#include <vector>

#include "tinyasr.h"
#include "tinylid.h"

namespace {

void throwIllegalState(JNIEnv* env, const std::string& message) {
    jclass type = env->FindClass("java/lang/IllegalStateException");
    if (type != nullptr) env->ThrowNew(type, message.c_str());
}

std::vector<uint8_t> readFile(const char* path) {
    std::ifstream input(path, std::ios::binary);
    if (!input) return {};
    return std::vector<uint8_t>(
        std::istreambuf_iterator<char>(input),
        std::istreambuf_iterator<char>()
    );
}

}  // namespace

extern "C" JNIEXPORT jint JNICALL
Java_com_deadshot_ai_core_audio_TinyAsrNative_nativeVersion(JNIEnv*, jobject) {
    return static_cast<jint>(tinyasr_version());
}

extern "C" JNIEXPORT jlong JNICALL
Java_com_deadshot_ai_core_audio_TinyAsrNative_nativeLoad(
    JNIEnv* env, jobject, jstring asrPath, jstring vadPath, jint threads
) {
    if (asrPath == nullptr || vadPath == nullptr) {
        throwIllegalState(env, "TinyASR model and VAD paths are required.");
        return 0;
    }
    const char* asr = env->GetStringUTFChars(asrPath, nullptr);
    const char* vad = env->GetStringUTFChars(vadPath, nullptr);
    if (asr == nullptr || vad == nullptr) {
        if (asr != nullptr) env->ReleaseStringUTFChars(asrPath, asr);
        if (vad != nullptr) env->ReleaseStringUTFChars(vadPath, vad);
        return 0;
    }

    char error[512] = {};
    tinyasr_models* model = tinyasr_load_file(asr, vad, error, sizeof(error));
    env->ReleaseStringUTFChars(asrPath, asr);
    env->ReleaseStringUTFChars(vadPath, vad);
    if (model == nullptr) {
        throwIllegalState(env, error[0] == '\0' ? "TinyASR could not load the verified model pack." : error);
        return 0;
    }
    tinyasr_set_threads(model, static_cast<uint32_t>(std::max(1, std::min(threads, 2))));
    return reinterpret_cast<jlong>(model);
}

extern "C" JNIEXPORT void JNICALL
Java_com_deadshot_ai_core_audio_TinyAsrNative_nativeFree(JNIEnv*, jobject, jlong handle) {
    auto* model = reinterpret_cast<tinyasr_models*>(handle);
    if (model != nullptr) tinyasr_free(model);
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_deadshot_ai_core_audio_TinyAsrNative_nativeTranscribe(
    JNIEnv* env, jobject, jlong handle, jfloatArray audioArray, jstring language
) {
    auto* model = reinterpret_cast<tinyasr_models*>(handle);
    if (model == nullptr || audioArray == nullptr || language == nullptr) {
        throwIllegalState(env, "TinyASR transcription received an invalid model, audio buffer or language.");
        return nullptr;
    }
    const jsize count = env->GetArrayLength(audioArray);
    if (count < 8000 || count > 480000) {
        throwIllegalState(env, "TinyASR audio must contain between 0.5 and 30 seconds at 16 kHz.");
        return nullptr;
    }
    const char* lang = env->GetStringUTFChars(language, nullptr);
    if (lang == nullptr) return nullptr;

    std::vector<float> samples(static_cast<size_t>(count));
    env->GetFloatArrayRegion(audioArray, 0, count, samples.data());
    if (env->ExceptionCheck()) {
        env->ReleaseStringUTFChars(language, lang);
        return nullptr;
    }

    char error[512] = {};
    tinyasr_file* file = tinyasr_file_new(model, lang, 0, error, sizeof(error));
    env->ReleaseStringUTFChars(language, lang);
    if (file == nullptr) {
        throwIllegalState(env, error[0] == '\0' ? "TinyASR could not create a transcription session." : error);
        return nullptr;
    }

    std::string result = "{\"chunks\":[";
    bool first = true;
    tinyasr_file_push(file, samples.data(), samples.size());
    tinyasr_file_finish(file);
    while (const char* chunk = tinyasr_file_next(file)) {
        if (!first) result += ",";
        result += chunk;
        first = false;
    }
    tinyasr_file_free(file);
    result += "]}";
    return env->NewStringUTF(result.c_str());
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_deadshot_ai_core_audio_TinyAsrNative_nativeDetectLanguage(
    JNIEnv* env, jobject, jstring lidPath, jstring vadPath, jfloatArray audioArray
) {
    if (lidPath == nullptr || vadPath == nullptr || audioArray == nullptr) return env->NewStringUTF("");
    const char* lidName = env->GetStringUTFChars(lidPath, nullptr);
    const char* vadName = env->GetStringUTFChars(vadPath, nullptr);
    if (lidName == nullptr || vadName == nullptr) {
        if (lidName != nullptr) env->ReleaseStringUTFChars(lidPath, lidName);
        if (vadName != nullptr) env->ReleaseStringUTFChars(vadPath, vadName);
        return env->NewStringUTF("");
    }

    auto lidBytes = readFile(lidName);
    auto vadBytes = readFile(vadName);
    env->ReleaseStringUTFChars(lidPath, lidName);
    env->ReleaseStringUTFChars(vadPath, vadName);
    if (lidBytes.empty() || vadBytes.empty()) return env->NewStringUTF("");

    TinylidModel* model = tinylid_load(lidBytes.data(), lidBytes.size());
    if (model == nullptr) return env->NewStringUTF("");
    if (tinylid_set_vad(model, vadBytes.data(), vadBytes.size()) != 0) {
        tinylid_free(model);
        return env->NewStringUTF("");
    }

    const jsize count = env->GetArrayLength(audioArray);
    if (count < 8000 || count > 480000) {
        tinylid_free(model);
        return env->NewStringUTF("");
    }
    std::vector<float> samples(static_cast<size_t>(count));
    env->GetFloatArrayRegion(audioArray, 0, count, samples.data());
    if (env->ExceptionCheck()) {
        tinylid_free(model);
        return nullptr;
    }

    char language[32] = {};
    float probability = 0.0f;
    const int detected = tinylid_detect(
        model, samples.data(), samples.size(), "bn,en",
        language, sizeof(language), &probability
    );
    tinylid_free(model);
    if (detected != 1 || language[0] == '\0') return env->NewStringUTF("");
    const std::string result = std::string(language) + "|" + std::to_string(probability);
    return env->NewStringUTF(result.c_str());
}
