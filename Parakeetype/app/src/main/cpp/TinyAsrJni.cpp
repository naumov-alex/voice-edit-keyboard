#include <jni.h>
#include <tinyasr.h>
#include <tinylid.h>

#include <memory>
#include <string>
#include <string_view>
#include <vector>

namespace {
struct Models {
    std::unique_ptr<tinyasr_models, decltype(&tinyasr_free)> asr{nullptr, tinyasr_free};
    std::unique_ptr<TinylidModel, decltype(&tinylid_free)> lid{nullptr, tinylid_free};
};

std::string detectLanguage(const Models& models, const float* samples, size_t count) {
    std::vector<float> scores(tinylid_num_languages(models.lid.get()));
    if (tinylid_predict(models.lid.get(), samples, count, 16000, 0, scores.data()) != 0) {
        return "ru";
    }

    std::string best = "ru";
    float bestScore = -1;
    const auto languageCount = tinyasr_lang_count(models.asr.get());
    for (uint32_t j = 0; j < languageCount; ++j) {
        const std::string_view supported = tinyasr_lang(models.asr.get(), j);
        for (uint32_t i = 0; i < scores.size(); ++i) {
            if (supported == tinylid_language(models.lid.get(), i) && scores[i] > bestScore) {
                best = supported;
                bestScore = scores[i];
                break;
            }
        }
    }
    return best;
}

void fail(JNIEnv* env, const char* message) {
    jclass exception = env->FindClass("java/lang/IllegalStateException");
    if (exception != nullptr) {
        env->ThrowNew(exception, message);
    }
}
}

extern "C" JNIEXPORT jlong JNICALL
Java_org_schabi_parakeetype_inference_TinyAsrEngine_nativeLoad(
    JNIEnv* env, jobject, jbyteArray weights, jbyteArray vad, jbyteArray languageModel
) {
    const auto weightsSize = env->GetArrayLength(weights);
    const auto vadSize = env->GetArrayLength(vad);
    jbyte* weightsData = env->GetByteArrayElements(weights, nullptr);
    if (weightsData == nullptr) return 0;
    jbyte* vadData = env->GetByteArrayElements(vad, nullptr);
    if (vadData == nullptr) {
        env->ReleaseByteArrayElements(weights, weightsData, JNI_ABORT);
        return 0;
    }

    char error[512] = {};
    auto models = std::make_unique<Models>();
    models->asr.reset(tinyasr_load(
        reinterpret_cast<const uint8_t*>(weightsData), weightsSize,
        reinterpret_cast<const uint8_t*>(vadData), vadSize, error, sizeof(error)
    ));
    env->ReleaseByteArrayElements(vad, vadData, JNI_ABORT);
    env->ReleaseByteArrayElements(weights, weightsData, JNI_ABORT);
    if (!models->asr) {
        fail(env, error[0] == '\0' ? "TinyASR model could not be loaded" : error);
        return 0;
    }

    const auto languageModelSize = env->GetArrayLength(languageModel);
    auto* languageModelData = env->GetByteArrayElements(languageModel, nullptr);
    if (languageModelData == nullptr) return 0;
    models->lid.reset(tinylid_load(reinterpret_cast<const uint8_t*>(languageModelData), languageModelSize));
    env->ReleaseByteArrayElements(languageModel, languageModelData, JNI_ABORT);
    if (!models->lid) {
        fail(env, "TinyASR language identifier could not be loaded");
        return 0;
    }
    return reinterpret_cast<jlong>(models.release());
}

extern "C" JNIEXPORT jbyteArray JNICALL
Java_org_schabi_parakeetype_inference_TinyAsrEngine_nativeTranscribe(
    JNIEnv* env, jobject, jlong handle, jfloatArray audio, jstring language
) {
    const char* languageCode = env->GetStringUTFChars(language, nullptr);
    if (languageCode == nullptr) return nullptr;
    const auto sampleCount = env->GetArrayLength(audio);
    jfloat* samples = env->GetFloatArrayElements(audio, nullptr);
    if (samples == nullptr) {
        env->ReleaseStringUTFChars(language, languageCode);
        return nullptr;
    }

    auto* models = reinterpret_cast<Models*>(handle);
    const std::string selected = *languageCode == '\0'
        ? detectLanguage(*models, samples, sampleCount)
        : languageCode;
    std::unique_ptr<tinyasr_file, decltype(&tinyasr_file_free)> file(
        tinyasr_file_new(models->asr.get(), samples, sampleCount, selected.c_str(), 0), tinyasr_file_free
    );
    env->ReleaseFloatArrayElements(audio, samples, JNI_ABORT);
    env->ReleaseStringUTFChars(language, languageCode);
    if (!file) {
        fail(env, "TinyASR could not start recognition");
        return nullptr;
    }

    std::string pieces;
    while (const char* json = tinyasr_file_next(file.get())) {
        pieces.append(json);
        pieces.push_back('\n');
    }
    const char* detected = tinyasr_file_lang(file.get());
    const std::string output = std::string(detected == nullptr ? "" : detected) + '\n' + pieces;
    // TinyASR emits standard UTF-8. JNI NewStringUTF expects modified UTF-8.
    const auto size = static_cast<jsize>(output.size());
    jbyteArray result = env->NewByteArray(size);
    if (result != nullptr) {
        env->SetByteArrayRegion(result, 0, size, reinterpret_cast<const jbyte*>(output.data()));
    }
    return result;
}

extern "C" JNIEXPORT void JNICALL
Java_org_schabi_parakeetype_inference_TinyAsrEngine_nativeClose(JNIEnv*, jobject, jlong handle) {
    delete reinterpret_cast<Models*>(handle);
}
