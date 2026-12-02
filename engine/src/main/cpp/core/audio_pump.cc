#include "core/audio_pump.h"

#include <algorithm>
#include <array>
#include <chrono>

#include "diag/log.h"

namespace folia::core {
namespace {

constexpr int kMaxSourceChannels = 2;  // FileSource 只输出双声道
using Plane = std::vector<float>;
// 播放中缓冲满时的等待上限：必须短于"填满一块所需时间"，否则供给追不上消费。
// 一块 1024 帧 @48k ≈ 21ms，取 10ms 保证泵至少每 10ms 复核一次空间。
constexpr auto kPumpRefillWait = std::chrono::milliseconds(10);
// 空闲（无源/暂停/曲终）时的等待上限：这段时间没有供给压力，用长等待省 CPU。
// notify 是主唤醒路径，这个超时只作兜底，防止漏通知导致永久睡眠。
constexpr auto kPumpIdleWait = std::chrono::milliseconds(100);

}  // namespace

AudioPump::AudioPump(int channels, int capacity_frames)
    : channels_(channels < 2 ? 2 : channels),
      ring_(static_cast<std::uint32_t>(capacity_frames * (channels < 2 ? 2 : channels))),
      scratch_(static_cast<std::size_t>(kChunkFrames) * static_cast<std::size_t>(channels < 2 ? 2 : channels)),
      staging_(scratch_.size()) {}

AudioPump::~AudioPump() { stop(); }

void AudioPump::start() {
  if (thread_.joinable()) return;
  quit_.store(false, std::memory_order_release);
  thread_ = std::thread(&AudioPump::run, this);
  FLOG_I("pump.start thread launched");
}

void AudioPump::stop() {
  quit_.store(true, std::memory_order_release);
  wake();  // 唤醒阻塞在条件变量上的泵线程，避免 join 干等一个 idle 超时
  if (thread_.joinable()) thread_.join();
}

void AudioPump::set_source(std::unique_ptr<decode::AudioSource> source) {
  {
    std::lock_guard<std::mutex> lock(source_mutex_);
    if (source) {
      FLOG_I("pump.set_source: rate=%d out_ch=%d frames=%llu", source->format().sample_rate,
             source->format().channels, static_cast<unsigned long long>(source->total_frames()));
    } else {
      FLOG_I("pump.set_source: cleared");
    }
    source_ = std::move(source);
    ring_.clear();
    eof_.store(false, std::memory_order_release);
    has_pending_seek_.store(false, std::memory_order_release);
    priming_.store(false, std::memory_order_release);
    sample_rate_.store(source_ ? source_->format().sample_rate : 0, std::memory_order_release);
  }
  wake();  // 换源后泵可能正阻塞在条件变量上（无源/暂停），必须唤醒
}

void AudioPump::request_seek(std::uint64_t frame) {
  pending_seek_.store(frame, std::memory_order_release);
  // 门先开：seek 期间音频线程继续消费旧缓冲（对用户是"没有静音"），
  // 但这段时间不计欠载、不推进播放时钟，等新数据落地再放行。
  priming_.store(true, std::memory_order_release);
  has_pending_seek_.store(true, std::memory_order_release);
  wake();  // seek 请求要被立即处理，不能等满 50ms 的兜底超时
}

void AudioPump::wake() noexcept { cv_.notify_one(); }

std::uint64_t AudioPump::source_position() const {
  std::lock_guard<std::mutex> lock(source_mutex_);
  return source_ ? source_->position_frames() : 0;
}

void AudioPump::set_running(bool running) noexcept {
  running_.store(running, std::memory_order_release);
  wake();  // 从暂停/曲终恢复播放时立即唤醒泵线程
}

int AudioPump::pull(float* const* destination, int frames) noexcept {
  if (destination == nullptr || frames <= 0) return 0;
  int produced = 0;
  while (produced < frames) {
    const int want = std::min(frames - produced, kChunkFrames);
    const std::uint32_t got_samples =
        ring_.read(scratch_.data(), static_cast<std::uint32_t>(want) * static_cast<std::uint32_t>(channels_));
    const int got = static_cast<int>(got_samples) / channels_;
    for (int i = 0; i < got; ++i) {
      const std::size_t base = static_cast<std::size_t>(i) * static_cast<std::size_t>(channels_);
      for (int ch = 0; ch < channels_; ++ch) destination[ch][produced + i] = scratch_[base + ch];
    }
    produced += got;
    if (got < want) break;  // 缓冲空了：交给调用方补静音并记欠载
  }
  return produced;
}

void AudioPump::run() {
  std::array<Plane, kMaxSourceChannels> planes;
  float* plane_pointers[kMaxSourceChannels] = {nullptr, nullptr};
  for (int ch = 0; ch < kMaxSourceChannels; ++ch) {
    planes[static_cast<std::size_t>(ch)].resize(kChunkFrames);
    plane_pointers[ch] = planes[static_cast<std::size_t>(ch)].data();
  }

  while (!quit_.load(std::memory_order_acquire)) {
    std::unique_lock<std::mutex> lock(source_mutex_);

    // 无源：阻塞等换源。set_source(nullptr) / 换源都会 notify。
    if (source_ == nullptr) {
      cv_.wait_for(lock, kPumpIdleWait,
                   [this] { return quit_.load(std::memory_order_acquire) || source_ != nullptr; });
      continue;
    }

    if (has_pending_seek_.load(std::memory_order_acquire)) {
      const std::uint64_t frame = pending_seek_.load(std::memory_order_acquire);
      has_pending_seek_.store(false, std::memory_order_release);
      // seek 期间旧缓冲继续被音频线程消费（门控静音、不计欠载），
      // 定位本身可能耗时数百毫秒，这段时间用户不会听到"断流"。
      const bool ok = source_->seek(frame);
      FLOG_I("pump.seek -> frame=%llu ok=%d", static_cast<unsigned long long>(frame), ok ? 1 : 0);
      eof_.store(false, std::memory_order_release);
      // 定位完成后才丢弃旧缓冲：若拖到 write 前才清，缓冲满会让 space 检查
      // 永远走不到写入，priming 门就再也关不上（真机表现为永久静音）。
      ring_.clear();
    }

    // 未播放：阻塞等 set_running(true)。暂停/曲终期间 CPU 归零的关键。
    // 注意 seek 即使发生在暂停中也要先落地（上面已处理），所以 wait 条件包含 pending_seek。
    if (!running_.load(std::memory_order_acquire)) {
      cv_.wait_for(lock, kPumpIdleWait, [this] {
        return quit_.load(std::memory_order_acquire) ||
               has_pending_seek_.load(std::memory_order_acquire) ||
               running_.load(std::memory_order_acquire);
      });
      continue;
    }

    const int capacity_frames = static_cast<int>(ring_.space() / static_cast<std::uint32_t>(channels_));
    if (capacity_frames < kChunkFrames) {
      // 缓冲满：短等待。音频线程 pull 走数据、或无源/未播放/seek 到来都会提前醒来。
      cv_.wait_for(lock, kPumpRefillWait, [this] {
        return quit_.load(std::memory_order_acquire) ||
               has_pending_seek_.load(std::memory_order_acquire) ||
               !running_.load(std::memory_order_acquire) ||
               (ring_.space() / static_cast<std::uint32_t>(channels_)) >=
                   static_cast<std::uint32_t>(kChunkFrames);
      });
      continue;
    }

    const int want = std::min(capacity_frames, kChunkFrames);
    const int source_channels = source_->format().channels;
    const int got = source_->read(plane_pointers, want);
    // 只有解码器自己说"到尾了"才算结束；read 返回 0 可能只是硬件解码器这一会儿还没吐帧
    const bool at_end = source_->at_end();
    eof_.store(at_end, std::memory_order_release);

    if (got <= 0) {
      // seek 到文件末尾/末尾之后：没有第一块可写，但门必须关，
      // 否则 priming 永远为 true、时钟冻结。交给 render 的 exhausted 分支判曲终。
      if (at_end) priming_.store(false, std::memory_order_release);
      // 到尾后的空读是预期行为，不再每 200 次刷一条 W（真机上曾 9.7s 刷 21 条）。
      // 用长等待阻塞：重播/换曲/seek 的 notify 会立即唤醒。
      if (!at_end && (empty_reads_ < 5 || empty_reads_ % 200 == 0)) {
        FLOG_W("pump.read -> 0 (want=%d at_end=0 empty=%d)", want, empty_reads_);
      }
      ++empty_reads_;
      cv_.wait_for(lock, kPumpIdleWait, [this] {
        return quit_.load(std::memory_order_acquire) ||
               has_pending_seek_.load(std::memory_order_acquire) ||
               !running_.load(std::memory_order_acquire);
      });
      continue;
    }
    empty_reads_ = 0;

    if (reads_ < 5 || reads_ % 200 == 0) {
      FLOG_D("pump.read #%d got=%d want=%d at_end=%d", reads_, got, want, at_end ? 1 : 0);
    }
    ++reads_;

    for (int i = 0; i < got; ++i) {
      const std::size_t base = static_cast<std::size_t>(i) * static_cast<std::size_t>(channels_);
      for (int ch = 0; ch < channels_; ++ch) {
        // 源已是双声道（FileSource 保证），这里只做交织
        staging_[base + ch] = planes[static_cast<std::size_t>(ch < source_channels ? ch : 0)][i];
      }
    }
    ring_.write(staging_.data(), static_cast<std::uint32_t>(got) * static_cast<std::uint32_t>(channels_));
    // 新位置的第一块已进缓冲：开门，时钟恢复推进。
    priming_.store(false, std::memory_order_release);
  }
}

}  // namespace folia::core
