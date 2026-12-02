#pragma once

// 引擎对外的一层薄壳：只做"组装 + 转发"，不含任何业务判断。
// 这一层的形状就是 idl/player.djinni 的形状——Djinni 生成代码后，
// JNI 层直接调用这里，字段与方法一一对应，避免签名漂移（8F.3）。

#include <cstdint>
#include <memory>
#include <string>

#include "core/player_core.h"
#include "model/prescription.h"

namespace folia::bridge {

struct AudioConfig {
  int sample_rate{48000};
  int channels{2};
  int frames_per_burst{192};
};

// 装载结果：sample_rate 是"输出流必须使用的采样率"（等于音源采样率，不做重采样）。
// 上层据此决定是否重启输出流——这是唯一需要上层配合的地方。
struct LoadResult {
  bool ok{false};
  int sample_rate{0};
  int channels{0};       // 引擎输出声道数（固定 2）
  int source_channels{0};
  std::int64_t duration_us{0};
  const char* codec{""};
};

struct Status {
  std::uint8_t state{0};        // core::State
  std::int64_t position_us{0};
  std::uint64_t xruns{0};
  int latency_samples{0};
};

class EngineFacade {
 public:
  EngineFacade();
  ~EngineFacade();
  EngineFacade(const EngineFacade&) = delete;
  EngineFacade& operator=(const EngineFacade&) = delete;

  // 生命周期
  bool start(const AudioConfig& config);
  void stop();

  // 音源：fd 由上层打开（content:// 没有路径），所有权不转移
  LoadResult load_fd(int fd, const char* debug_name);
  void unload();
  // 上一次装载的结果（JNI 逐字段取值用，避免为一个结构体发明打包格式）
  const LoadResult& last_load() const noexcept { return last_load_; }

  // 传输
  void play();
  void pause();
  void seek(std::int64_t micros);

  // 调音：整份配方原子生效，不需要重启引擎（阶段 1 验收标准）
  void apply_prescription(const model::Prescription& prescription);
  void set_volume(float gain);
  int latency_samples() const;

  // 事件取用：返回 false 表示队列空
  bool poll_event(core::Event& out);

  Status status() const;

  // 最近一次失败的可读原因（空串 = 正常）。给 UI/日志用，不参与控制流。
  const char* last_error() const noexcept { return last_error_.c_str(); }

  // C++ 侧（单测/工具）注入音源；Kotlin 侧由 Djinni 接口包装后调用同名入口
  core::PlayerCore& core() noexcept { return *core_; }

 private:
  std::unique_ptr<core::PlayerCore> core_;
  LoadResult last_load_{};
  std::string last_error_;
};

}  // namespace folia::bridge
