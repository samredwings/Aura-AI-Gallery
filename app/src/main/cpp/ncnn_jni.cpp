#include <jni.h>

#include <algorithm>
#include <mutex>

#include "cpu.h"
#include "gpu.h"

#ifndef AURA_NCNN_VERSION
#error "AURA_NCNN_VERSION must be provided by CMake."
#endif

namespace {
std::mutex g_vulkan_probe_mutex;
}  // namespace

extern "C" JNIEXPORT jstring JNICALL
Java_ai_sakana_aura_gallery_data_vision_ncnn_NcnnNativeBridge_nativeRuntimeVersion(
    JNIEnv* env,
    jobject /* thiz */) {
    return env->NewStringUTF(AURA_NCNN_VERSION);
}

extern "C" JNIEXPORT jint JNICALL
Java_ai_sakana_aura_gallery_data_vision_ncnn_NcnnNativeBridge_nativeCpuCount(
    JNIEnv* /* env */,
    jobject /* thiz */) {
    return static_cast<jint>(ncnn::get_cpu_count());
}

extern "C" JNIEXPORT jint JNICALL
Java_ai_sakana_aura_gallery_data_vision_ncnn_NcnnNativeBridge_nativeVulkanDeviceCount(
    JNIEnv* /* env */,
    jobject /* thiz */) {
    std::lock_guard<std::mutex> lock(g_vulkan_probe_mutex);

    // A Vulkan device is considered usable only after NCNN itself initializes its
    // Vulkan instance. A GPU model name or Android feature flag is not sufficient.
    const int create_status = ncnn::create_gpu_instance();
    if (create_status != 0) {
        ncnn::destroy_gpu_instance();
        return 0;
    }

    const int device_count = std::max(0, ncnn::get_gpu_count());
    ncnn::destroy_gpu_instance();
    return static_cast<jint>(device_count);
}
