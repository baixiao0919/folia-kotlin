#if defined(__ANDROID__)

// 临时 JNI 入口：形状与 idl/player.djinni 一致，等 Djinni 生成代码接入后整文件删除。
// 纪律：只做类型搬运，不含任何业务判断；音频数据绝不从这里过（8F.3）。

#include <jni.h>

#include "bridge/engine_facade.h"
#include "diag/log.h"

namespace {

folia::bridge::EngineFacade* from_handle(jlong handle) {
  return reinterpret_cast<folia::bridge::EngineFacade*>(static_cast<intptr_t>(handle));
}

// prescription.proto 的临时扁平镜像：passthrough + 3 个标量 + 每段 4 个标量
void fill_prescription(JNIEnv* env, jboolean passthrough, jfloat replay_gain_db, jfloat preamp_db,
                       jfloat width, jfloatArray bands, folia::model::Prescription& out) {
  out.passthrough = passthrough == JNI_TRUE;
  out.replay_gain_db = replay_gain_db;
  out.preamp_db = preamp_db;
  out.width = width;

  if (bands == nullptr) return;
  const jsize length = env->GetArrayLength(bands);
  const jsize per_band = 4;  // type, enabled(0/1), freq_hz, gain_db（q 暂用默认）
  jfloat scratch[64];
  const jsize capacity = length < 64 ? length : 64;
  env->GetFloatArrayRegion(bands, 0, capacity, scratch);

  const int bands_available = static_cast<int>(capacity / per_band);
  out.peq_count = static_cast<std::uint8_t>(
      bands_available < folia::model::kMaxPeqBands ? bands_available : folia::model::kMaxPeqBands);
  for (int i = 0; i < out.peq_count; ++i) {
    const jfloat* band = scratch + i * per_band;
    out.peq[i].type = static_cast<folia::model::FilterType>(static_cast<int>(band[0]));
    out.peq[i].enabled = band[1] != 0.0f;
    out.peq[i].freq_hz = band[2];
    out.peq[i].gain_db = band[3];
  }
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

JNIEXPORT void JNICALL Java_dev_folia_engine_NativePlayer_nativeApplyPrescription(
    JNIEnv* env, jobject, jlong handle, jboolean passthrough, jfloat replay_gain_db,
    jfloat preamp_db, jfloat width, jfloatArray bands) {
  folia::model::Prescription prescription;
  fill_prescription(env, passthrough, replay_gain_db, preamp_db, width, bands, prescription);
  from_handle(handle)->apply_prescription(prescription);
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

JNIEXPORT jint JNICALL Java_dev_folia_engine_NativePlayer_nativePollEvent(JNIEnv*, jobject,
                                                                        jlong handle) {
  folia::core::Event event;
  return from_handle(handle)->poll_event(event)
             ? static_cast<jint>(static_cast<int>(event.type) * 256 + event.arg)
             : -1;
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
