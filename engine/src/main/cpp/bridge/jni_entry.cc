#if defined(__ANDROID__)

// JNI 入口：形状与 idl/player.djinni 保持一致，Djinni 生成代码可整文件替换本文件。
// 纪律：只做类型搬运，不含任何业务判断；音频数据绝不从这里过（8F.3）。
//
// 两处"底层契约"在此收口：
//   1) Prescription 一律走 protobuf 二进制（engine/proto/prescription.proto），
//      不再逐字段手搬 —— 手搬版本曾丢掉 PeqBand.q，且与 proto 定义漂移；
//   2) 事件按 idl 的 player_event（type/arg/value）原样回传，不再压成一个 int
//      丢掉 value（未来的 seek 完成/错误码都要用到它）。

#include <jni.h>

#include <cstdint>
#include <vector>

#include "bridge/engine_facade.h"
#include "diag/log.h"
#include "model/prescription_codec.h"

namespace {

folia::bridge::EngineFacade* from_handle(jlong handle) {
  return reinterpret_cast<folia::bridge::EngineFacade*>(static_cast<intptr_t>(handle));
}

}  // namespace

extern "C" {

JNIEXPORT jlong JNICALL Java_dev_folia_engine_NativePlayer_nativeCreate(JNIEnv*, jobject) {
  auto* engine = new folia::bridge::EngineFacade();
  FLOG_I("jni.create -> %p", static_cast<void*>(engine));
  return static_cast<jlong>(reinterpret_cast<intptr_t>(engine));
}

JNIEXPORT void JNICALL Java_dev_folia_engine_NativePlayer_nativeDestroy(JNIEnv*, jobject,
                                                                      jlong handle) {
  FLOG_I("jni.destroy");
  delete from_handle(handle);
}

JNIEXPORT jboolean JNICALL Java_dev_folia_engine_NativePlayer_nativeStart(JNIEnv*, jobject,
                                                                         jlong handle,
                                                                         jint sample_rate,
                                                                         jint channels,
                                                                         jint frames_per_burst) {
  FLOG_I("jni.start rate=%d ch=%d burst=%d", sample_rate, channels, frames_per_burst);
  folia::bridge::AudioConfig config;
  config.sample_rate = sample_rate;
  config.channels = channels;
  config.frames_per_burst = frames_per_burst;
  const bool ok = from_handle(handle)->start(config);
  FLOG_I("jni.start -> %d", ok ? 1 : 0);
  return ok ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT void JNICALL Java_dev_folia_engine_NativePlayer_nativeStop(JNIEnv*, jobject,
                                                                   jlong handle) {
  FLOG_I("jni.stop");
  from_handle(handle)->stop();
}

JNIEXPORT void JNICALL Java_dev_folia_engine_NativePlayer_nativePlay(JNIEnv*, jobject,
                                                                   jlong handle) {
  FLOG_I("jni.play");
  from_handle(handle)->play();
}

JNIEXPORT void JNICALL Java_dev_folia_engine_NativePlayer_nativePause(JNIEnv*, jobject,
                                                                    jlong handle) {
  FLOG_I("jni.pause");
  from_handle(handle)->pause();
}

JNIEXPORT void JNICALL Java_dev_folia_engine_NativePlayer_nativeSeek(JNIEnv*, jobject, jlong handle,
                                                                    jlong micros) {
  from_handle(handle)->seek(static_cast<std::int64_t>(micros));
}

JNIEXPORT jboolean JNICALL Java_dev_folia_engine_NativePlayer_nativeApplyPrescription(
    JNIEnv* env, jobject, jlong handle, jbyteArray bytes) {
  if (bytes == nullptr) return JNI_FALSE;
  const jsize length = env->GetArrayLength(bytes);
  if (length <= 0) return JNI_FALSE;

  std::vector<std::uint8_t> buffer(static_cast<std::size_t>(length));
  env->GetByteArrayRegion(bytes, 0, length, reinterpret_cast<jbyte*>(buffer.data()));

  folia::model::Prescription prescription;
  if (!folia::model::decode_prescription(buffer.data(), buffer.size(), prescription)) {
    FLOG_W("jni.apply_prescription: malformed protobuf (%d bytes)", static_cast<int>(length));
    return JNI_FALSE;
  }
  from_handle(handle)->apply_prescription(prescription);
  return JNI_TRUE;
}

JNIEXPORT jboolean JNICALL Java_dev_folia_engine_NativePlayer_nativeLoadFd(JNIEnv* env, jobject,
                                                                          jlong handle, jint fd,
                                                                          jstring debug_name) {
  const char* name = "audio";
  if (debug_name != nullptr) {
    name = env->GetStringUTFChars(debug_name, nullptr);
    if (name == nullptr) return JNI_FALSE;
  }
  const bool ok = from_handle(handle)->load_fd(static_cast<int>(fd), name).ok;
  if (debug_name != nullptr) env->ReleaseStringUTFChars(debug_name, name);
  return ok ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT void JNICALL Java_dev_folia_engine_NativePlayer_nativeUnload(JNIEnv*, jobject,
                                                                     jlong handle) {
  from_handle(handle)->unload();
}

JNIEXPORT jint JNICALL Java_dev_folia_engine_NativePlayer_nativeSourceSampleRate(JNIEnv*,
                                                                               jobject,
                                                                               jlong handle) {
  return static_cast<jint>(from_handle(handle)->last_load().sample_rate);
}

JNIEXPORT jlong JNICALL Java_dev_folia_engine_NativePlayer_nativeSourceDurationMicros(JNIEnv*,
                                                                                    jobject,
                                                                                    jlong handle) {
  return static_cast<jlong>(from_handle(handle)->last_load().duration_us);
}

JNIEXPORT void JNICALL Java_dev_folia_engine_NativePlayer_nativeSetVolume(JNIEnv*, jobject,
                                                                        jlong handle,
                                                                        jfloat gain) {
  from_handle(handle)->set_volume(gain);
}

// 返回 [type, arg, value] 三元组；队列空时返回 null。
// 用 LongArray 而非打包 int：value 是 i64，packed int 会把它截断。
JNIEXPORT jlongArray JNICALL Java_dev_folia_engine_NativePlayer_nativePollEvent(JNIEnv* env, jobject,
                                                                              jlong handle) {
  folia::core::Event event;
  if (!from_handle(handle)->poll_event(event)) return nullptr;

  const jlong values[3] = {static_cast<jlong>(static_cast<int>(event.type)),
                           static_cast<jlong>(static_cast<int>(event.arg)),
                           static_cast<jlong>(event.value)};
  jlongArray array = env->NewLongArray(3);
  if (array == nullptr) return nullptr;  // 本地内存耗尽：丢弃本帧事件，绝不崩进程
  env->SetLongArrayRegion(array, 0, 3, values);
  return array;
}

JNIEXPORT jint JNICALL Java_dev_folia_engine_NativePlayer_nativeState(JNIEnv*, jobject,
                                                                    jlong handle) {
  return static_cast<jint>(from_handle(handle)->status().state);
}

JNIEXPORT jlong JNICALL Java_dev_folia_engine_NativePlayer_nativePositionMicros(JNIEnv*, jobject,
                                                                              jlong handle) {
  return static_cast<jlong>(from_handle(handle)->status().position_us);
}

JNIEXPORT jint JNICALL Java_dev_folia_engine_NativePlayer_nativeLatencySamples(JNIEnv*, jobject,
                                                                           jlong handle) {
  return static_cast<jint>(from_handle(handle)->latency_samples());
}

JNIEXPORT jlong JNICALL Java_dev_folia_engine_NativePlayer_nativeXruns(JNIEnv*, jobject,
                                                                     jlong handle) {
  return static_cast<jlong>(from_handle(handle)->status().xruns);
}

JNIEXPORT jstring JNICALL Java_dev_folia_engine_NativePlayer_nativeLastError(JNIEnv* env, jobject,
                                                                           jlong handle) {
  return env->NewStringUTF(from_handle(handle)->last_error());
}

// 诊断日志导出：手机上没有 adb 时，App 内一键取走最近一段引擎日志
JNIEXPORT jstring JNICALL Java_dev_folia_engine_NativePlayer_nativeDumpLog(JNIEnv* env, jobject) {
  char buffer[32 * 1024];
  folia::diag::dump(buffer, sizeof(buffer));
  return env->NewStringUTF(buffer);
}

}  // extern "C"

#endif  // __ANDROID__
