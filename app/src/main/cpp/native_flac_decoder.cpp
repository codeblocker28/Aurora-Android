#include <jni.h>
#include <android/log.h>

#include "flac_decoder_core.h"

#include <memory>

namespace {
constexpr char kLogTag[] = "AURORA_AUDIO";

void throwException(JNIEnv* env, const char* className, const std::string& message) {
    jclass type = env->FindClass(className);
    if (type) env->ThrowNew(type, message.c_str());
}

aurora::FlacDecoderCore* from(jlong handle) { return reinterpret_cast<aurora::FlacDecoderCore*>(handle); }
}

extern "C" JNIEXPORT jlong JNICALL
Java_dev_aurora_player_nativeaudio_NativeFlacDecoder_nativeOpenFd(JNIEnv* env, jobject, jint fd) {
    std::string error;
    auto decoder = aurora::FlacDecoderCore::openFd(fd, &error);
    if (!decoder) {
        __android_log_print(ANDROID_LOG_ERROR, kLogTag, "libFLAC open failed: %s", error.c_str());
        throwException(env, "java/io/IOException", error);
        return 0;
    }
    const auto& format = decoder->format();
    __android_log_print(ANDROID_LOG_INFO, kLogTag, "libFLAC decoder opened: %u Hz, %u channel(s), %u-bit", format.sampleRate, format.channels, format.bitsPerSample);
    return reinterpret_cast<jlong>(decoder.release());
}

extern "C" JNIEXPORT jintArray JNICALL
Java_dev_aurora_player_nativeaudio_NativeFlacDecoder_nativeFormat(JNIEnv* env, jobject, jlong handle) {
    const auto* decoder = from(handle);
    if (!decoder) { throwException(env, "java/lang/IllegalStateException", "Native FLAC decoder is closed"); return nullptr; }
    const auto& format = decoder->format();
    const jint values[] = {static_cast<jint>(format.sampleRate), static_cast<jint>(format.channels), static_cast<jint>(format.bitsPerSample)};
    auto result = env->NewIntArray(3);
    if (result) env->SetIntArrayRegion(result, 0, 3, values);
    return result;
}

extern "C" JNIEXPORT jbyteArray JNICALL
Java_dev_aurora_player_nativeaudio_NativeFlacDecoder_nativeRead(JNIEnv* env, jobject, jlong handle, jint maxBytes) {
    auto* decoder = from(handle);
    if (!decoder) { throwException(env, "java/lang/IllegalStateException", "Native FLAC decoder is closed"); return nullptr; }
    std::vector<uint8_t> pcm;
    if (!decoder->read(maxBytes > 0 ? static_cast<size_t>(maxBytes) : 1, &pcm)) {
        __android_log_print(ANDROID_LOG_ERROR, kLogTag, "libFLAC read failed: %s", decoder->error().c_str());
        throwException(env, "java/io/IOException", decoder->error());
        return nullptr;
    }
    auto result = env->NewByteArray(static_cast<jsize>(pcm.size()));
    if (result && !pcm.empty()) env->SetByteArrayRegion(result, 0, static_cast<jsize>(pcm.size()), reinterpret_cast<const jbyte*>(pcm.data()));
    return result;
}

extern "C" JNIEXPORT jboolean JNICALL
Java_dev_aurora_player_nativeaudio_NativeFlacDecoder_nativeSeek(JNIEnv*, jobject, jlong handle, jlong sample) {
    auto* decoder = from(handle);
    return decoder && sample >= 0 && decoder->seekToSample(static_cast<uint64_t>(sample)) ? JNI_TRUE : JNI_FALSE;
}

extern "C" JNIEXPORT jboolean JNICALL
Java_dev_aurora_player_nativeaudio_NativeFlacDecoder_nativeIsSeekable(JNIEnv*, jobject, jlong handle) {
    const auto* decoder = from(handle);
    return decoder && decoder->isSeekable() ? JNI_TRUE : JNI_FALSE;
}

extern "C" JNIEXPORT jstring JNICALL
Java_dev_aurora_player_nativeaudio_NativeFlacDecoder_nativeLastError(JNIEnv* env, jobject, jlong handle) {
    const auto* decoder = from(handle);
    return env->NewStringUTF(decoder ? decoder->error().c_str() : "Native FLAC decoder is closed");
}

extern "C" JNIEXPORT void JNICALL
Java_dev_aurora_player_nativeaudio_NativeFlacDecoder_nativeClose(JNIEnv*, jobject, jlong handle) { delete from(handle); }
