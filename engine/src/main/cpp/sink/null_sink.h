#pragma once

// 桌面/单测用的输出：不做任何 IO，只把块按需"推进"。
// 它的存在本身就是解耦的证据——引擎跑完整链路不需要 Android、不需要设备。

#include <cstdint>
#include <vector>

#include "sink/audio_sink.h"

namespace folia::sink {

class NullSink final : public AudioSink {
 public:
  bool open(const SinkConfig& config, RenderFn render, void* user) override {
    config_ = config;
    render_ = render;
    user_ = user;
    const int frames = config.frames_per_burst > 0 ? config.frames_per_burst : 128;
    const int channels = config.channels > 0 ? config.channels : 2;
    storage_.assign(static_cast<std::size_t>(channels),
                    std::vector<float>(static_cast<std::size_t>(frames), 0.0f));
    pointers_.clear();
    for (auto& channel : storage_) pointers_.push_back(channel.data());
    return true;
  }

  void close() override {
    storage_.clear();
    pointers_.clear();
  }

  bool start() override {
    running_ = true;
    return true;
  }

  void stop() override { running_ = false; }

  SinkClock clock() const noexcept override {
    const int sr = config_.sample_rate > 0 ? config_.sample_rate : 48000;
    const std::int64_t nanos = static_cast<std::int64_t>(frames_played_) * 1'000'000'000LL / sr;
    return SinkClock{frames_played_, nanos};
  }

  std::int32_t xruns() const noexcept override { return 0; }
  OutputRoute route() const noexcept override { return route_; }

  // ---- 测试驱动 ----
  void render_block() noexcept {
    if (!running_ || render_ == nullptr || pointers_.empty()) return;
    const int frames = config_.frames_per_burst > 0 ? config_.frames_per_burst : 128;
    render_(user_, pointers_.data(), frames);
    frames_played_ += static_cast<std::uint64_t>(frames);
  }

  void set_route(OutputRoute route) noexcept { route_ = route; }

  const std::vector<float>& channel(std::size_t index) const { return storage_.at(index); }
  int frames_per_burst() const noexcept { return config_.frames_per_burst; }

  // ---- 测试驱动：模拟设备切换断连 ----
  void set_disconnect_listener(DisconnectFn fn, void* user) noexcept override {
    disconnect_ = fn;
    disconnect_user_ = user;
  }
  void fire_disconnect(int error) noexcept {
    if (disconnect_ != nullptr) disconnect_(disconnect_user_, error);
  }

 private:
  SinkConfig config_{};
  RenderFn render_{nullptr};
  void* user_{nullptr};
  std::vector<std::vector<float>> storage_;
  std::vector<float*> pointers_;
  std::uint64_t frames_played_{0};
  bool running_{false};
  OutputRoute route_{OutputRoute::kUnknown};
  DisconnectFn disconnect_{nullptr};
  void* disconnect_user_{nullptr};
};

}  // namespace folia::sink
