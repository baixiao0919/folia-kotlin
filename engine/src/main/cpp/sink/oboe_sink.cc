#if defined(FOLIA_WITH_OBOE)

#include "sink/oboe_sink.h"

#include <oboe/Oboe.h>

#include <algorithm>
#include <ctime>

#include "diag/log.h"

namespace folia::sink {
namespace {

class OboeSink final : public AudioSink, public oboe::AudioStreamDataCallback,
                       public oboe::AudioStreamErrorCallback {
 public:
  bool open(const SinkConfig& config, RenderFn render, void* user) override {
    render_ = render;
    user_ = user;
    channels_ = config.channels < 2 ? 2 : config.channels;
    sample_rate_ = config.sample_rate;
    FLOG_I("sink.open request: rate=%d ch=%d burst=%d", config.sample_rate, channels_,
           config.frames_per_burst);

    // 先按"请求的块长"给足余量，open 之后再用流的真实缓冲复核一次
    resize(config.frames_per_burst * 8);

    if (!try_open(config, oboe::PerformanceMode::LowLatency)) {
      FLOG_W("sink.open low-latency failed: %s (%d), retry default mode",
             oboe::convertToText(last_error_), static_cast<int>(last_error_));
      // 低延迟（AAudio MMAP/SHARED）在部分 ROM 上不可用；退回普通模式，采样率仍然不变
      last_result_ = static_cast<int>(last_error_);
      if (!try_open(config, oboe::PerformanceMode::None)) {
        FLOG_E("sink.open failed: %s (%d)", oboe::convertToText(last_error_),
               static_cast<int>(last_error_));
        return false;
      }
      FLOG_I("sink.open recovered with default performance mode");
    }

    // 真实块长可能大于请求值：按流的缓冲上限再放一次余量，之后回调里就不再分配
    if (stream_ != nullptr) {
      const int32_t buffer_frames = stream_->getBufferSizeInFrames();
      const int32_t burst = stream_->getFramesPerBurst();
      resize(std::max({capacity_, buffer_frames, burst * 8}));
      // 这行是定位"有没有声音"的关键：设备实际给了什么，一望即知
      FLOG_I("sink.open ok: actual rate=%d ch=%d burst=%d buffer=%d sharing=%d cap=%d",
             stream_->getSampleRate(), stream_->getChannelCount(), burst, buffer_frames,
             static_cast<int>(stream_->getSharingMode()), capacity_);
    }
    last_result_ = 0;
    return true;
  }

  void close() override {
    if (stream_) {
      FLOG_I("sink.close");
      stream_->close();
      stream_.reset();
    }
  }

  bool start() override {
    if (stream_ == nullptr) {
      FLOG_E("sink.start: stream is null");
      return false;
    }
    const oboe::Result result = stream_->requestStart();
    last_result_ = static_cast<int>(result);
    if (result != oboe::Result::OK) {
      FLOG_E("sink.start failed: %s (%d)", oboe::convertToText(result), static_cast<int>(result));
    } else {
      FLOG_I("sink.start ok (state=%d)", static_cast<int>(stream_->getState()));
    }
    return result == oboe::Result::OK;
  }

  void stop() override {
    if (stream_) stream_->requestStop();
  }

  SinkClock clock() const noexcept override {
    // 唯一主时钟：硬件帧位置 + 同一次 getTimestamp 的宿主时间
    SinkClock out{};
    if (stream_) {
      const oboe::ResultWithValue<oboe::FrameTimestamp> sampled =
          stream_->getTimestamp(CLOCK_MONOTONIC);
      if (sampled.error() == oboe::Result::OK) {
        out.frames = static_cast<std::uint64_t>(sampled.value().position);
        out.nanos = sampled.value().timestamp;
      }
    }
    return out;
  }

  std::int32_t xruns() const noexcept override {
    if (!stream_) return 0;
    const oboe::ResultWithValue<std::int32_t> count = stream_->getXRunCount();
    return count.error() == oboe::Result::OK ? count.value() : 0;
  }

  // 路由由 Kotlin 侧 AudioManager 判定后回传，引擎不猜
  OutputRoute route() const noexcept override { return OutputRoute::kUnknown; }

  int last_result() const noexcept override { return last_result_; }

  int sample_rate() const noexcept override { return sample_rate_; }

  oboe::DataCallbackResult onAudioReady(oboe::AudioStream*, void* audio_data,
                                       int32_t num_frames) override {
    if (render_ == nullptr || audio_data == nullptr) return oboe::DataCallbackResult::Continue;

    // 前 3 次必打：确认回调真的在跑；之后每 500 块一条，足够看出是否还在推进
    if (callbacks_ < 3 || callbacks_ % 500 == 0) {
      FLOG_D("render cb #%d frames=%d", callbacks_, num_frames);
    }
    ++callbacks_;

    // 块长超出预留（少数设备会在路由切换后变大）：就地扩一次，绝不丢弃整块——
    // 丢块的表现就是"没声音"，而扩容最多发生一次。
    if (num_frames > capacity_) {
      FLOG_W("render block %d > capacity %d, growing", num_frames, capacity_);
      resize(num_frames);
    }

    // 不必先搬一遍输入：引擎会写满整块（缺数据由它自己补静音）
    auto* interleaved = static_cast<float*>(audio_data);
    render_(user_, pointers_.data(), num_frames);

    for (int frame = 0; frame < num_frames; ++frame) {
      for (int ch = 0; ch < channels_; ++ch) {
        interleaved[frame * channels_ + ch] =
            planar_[static_cast<std::size_t>(ch)][static_cast<std::size_t>(frame)];
      }
    }
    return oboe::DataCallbackResult::Continue;
  }

  void set_disconnect_listener(DisconnectFn fn, void* user) noexcept override {
    disconnect_ = fn;
    disconnect_user_ = user;
  }

  // 设备切换（接入/拔出蓝牙、耳机）会让当前流收到 ErrorDisconnected。
  // Oboe 的自动重建在"先断旧设备、再连新设备"场景下不可靠：真机日志里流断后
  // 回调再也不来。这里显式通知上层重建，并返回 false 避免两条重建路径竞争。
  bool onError(oboe::AudioStream*, oboe::Result error) override {
    FLOG_E("sink error: %s (%d)", oboe::convertToText(error), static_cast<int>(error));
    last_result_ = static_cast<int>(error);
    if (error == oboe::Result::ErrorDisconnected) {
      FLOG_W("sink error: output disconnected, requesting upper-layer reopen");
      // 只发通知，绝不在此回调线程 open/close —— 那会与 Oboe 自身的清理竞态。
      if (disconnect_ != nullptr) disconnect_(disconnect_user_, static_cast<int>(error));
      return false;
    }
    return true;  // 其它错误仍交给 Oboe 按默认策略处理
  }

 private:
  bool try_open(const SinkConfig& config, oboe::PerformanceMode mode) {
    oboe::AudioStreamBuilder builder;
    builder.setDirection(oboe::Direction::Output)
        ->setPerformanceMode(mode)
        ->setSharingMode(oboe::SharingMode::Shared)
        ->setFormat(oboe::AudioFormat::Float)
        ->setChannelCount(channels_)
        ->setSampleRate(config.sample_rate)
        // 引擎不做重采样：请求什么采样率就尽量拿到什么，转换交给系统混音器
        ->setSampleRateConversionQuality(oboe::SampleRateConversionQuality::Medium)
        ->setDataCallback(this)
        ->setErrorCallback(this);
    const oboe::Result result = builder.openStream(stream_);
    last_error_ = result;
    set_actual_rate();
    return result == oboe::Result::OK && stream_ != nullptr;
  }

  void set_actual_rate() noexcept {
    if (stream_ == nullptr) return;
    const int32_t rate = stream_->getSampleRate();
    if (rate > 0) sample_rate_ = rate;
  }

  void resize(int frames) noexcept {
    const int target = std::max(frames, 512);
    if (target <= capacity_ && !planar_.empty()) return;
    capacity_ = target;
    planar_.assign(static_cast<std::size_t>(channels_),
                   std::vector<float>(static_cast<std::size_t>(capacity_), 0.0f));
    pointers_.assign(static_cast<std::size_t>(channels_), nullptr);
    for (std::size_t i = 0; i < planar_.size(); ++i) pointers_[i] = planar_[i].data();
  }

  std::shared_ptr<oboe::AudioStream> stream_;
  RenderFn render_{nullptr};
  void* user_{nullptr};
  int channels_{2};
  int capacity_{0};
  int sample_rate_{48000};
  int callbacks_{0};  // 只在音频线程读写，仅用于限流打点
  std::vector<std::vector<float>> planar_;
  std::vector<float*> pointers_;
  oboe::Result last_error_{oboe::Result::OK};
  int last_result_{0};
  // open() 之前由控制线程设置，start() 之后只读；与 render_/user_ 同一生命周期约定。
  DisconnectFn disconnect_{nullptr};
  void* disconnect_user_{nullptr};
};

}  // namespace

std::unique_ptr<AudioSink> make_oboe_sink() { return std::make_unique<OboeSink>(); }

}  // namespace folia::sink

#endif  // FOLIA_WITH_OBOE
