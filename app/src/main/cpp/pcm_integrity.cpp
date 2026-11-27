#include <jni.h>
#include <cstdint>

// CRC-32 is an application-buffer diagnostic. It intentionally makes no claim about DAC output.
extern "C" JNIEXPORT jlong JNICALL
Java_dev_aurora_player_nativeaudio_NativePcmIntegrity_nativeCrc32(
        JNIEnv* env, jobject /* receiver */, jbyteArray pcm) {
    if (pcm == nullptr) return 0;
    const jsize length = env->GetArrayLength(pcm);
    jboolean copied = JNI_FALSE;
    auto* values = env->GetByteArrayElements(pcm, &copied);
    uint32_t crc = 0xFFFFFFFFu;
    for (jsize i = 0; i < length; ++i) {
        crc ^= static_cast<uint8_t>(values[i]);
        for (int bit = 0; bit < 8; ++bit) crc = (crc >> 1) ^ (0xEDB88320u & -(crc & 1u));
    }
    env->ReleaseByteArrayElements(pcm, values, JNI_ABORT);
    return static_cast<jlong>(crc ^ 0xFFFFFFFFu);
}
