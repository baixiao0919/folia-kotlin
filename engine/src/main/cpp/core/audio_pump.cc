#include "core/audio_pump.h"

#include <algorithm>
#include <array>
#include <chrono>

#include "diag/log.h"

namespace folia::core {
namespace {

constexpr int kMaxSourceChannels = 2;  // FileSource 只输出双声道
using Plane = std::vector<float>;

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
  if (thread_.joinable()) thread_.join();
}

void AudioPump::set_source(std::unique_ptr<decode::AudioSource> source) {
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
  sample_rate_.store(source_ ? source_->format().sample_rate : 0, std::memory_order_release);
}

void AudioPump::request_seek(std::uint64_t frame) {
  pending_seek_.store(frame, std::memory_order_release);
  has_pending_seek_.store(true, std::memory_order_release);
}

std::uint64_t AudioPump::source_position() const {
  std::lock_guard<std::mutex> lock(source_mutex_);
  return source_ ? source_->position_frames() : 0;
}

void AudioPump::set_running(bool running) noexcept {
  running_.store(running, std::memory_order_release);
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
    {
      std::unique_lock<std::mutex> lock(source_mutex_);
      if (source_ == nullptr) {
        lock.unlock();
        std::this_thread::sleep_for(std::chrono::milliseconds(5));
        continue;
      }

      if (has_pending_seek_.load(std::memory_order_acquire)) {
        const std::uint64_t frame = pending_seek_.load(std::memory_order_acquire);
        has_pending_seek_.store(false, std::memory_order_release);
        ring_.clear();
        const bool ok = source_->seek(frame);
        FLOG_I("pump.seek -> frame=%llu ok=%d", static_cast<unsigned long long>(frame), ok ? 1 : 0);
        eof_.store(false, std::memory_order_release);
      }

      const int capacity_frames = static_cast<int>(ring_.space() / static_cast<std::uint32_t>(channels_));
      if (!running_.load(std::memory_order_acquire) || capacity_frames < kChunkFrames) {
        lock.unlock();
        // 缓冲满 / 未播放：等一会儿，别把 CPU 花在空转上
        std::this_thread::sleep_for(std::chrono::milliseconds(2));
        continue;
      }

      const int want = std::min(capacity_frames, kChunkFrames);
      const int source_channels = source_->format().channels;
      const int got = source_->read(plane_pointers, want);
      // 只有解码器自己说"到尾了"才算结束；read 返回 0 可能只是硬件解码器这一会儿还没吐帧
      const bool at_end = source_->at_end();
      eof_.store(at_end, std::memory_order_release);
      lock.unlock();

      if (got <= 0) {
        // 这一条是"没声音"的另一个现场：解码器迟迟不吐数据。
        if (empty_reads_ < 5 || empty_reads_ % 200 == 0) {
          FLOG_W("pump.read -> 0 (want=%d at_end=%d empty=%d)", want, at_end ? 1 : 0,
                 empty_reads_);
        }
        ++empty_reads_;
        std::this_thread::sleep_for(std::chrono::milliseconds(2));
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
    }
  }
}

}  // namespace folia::core
