#include "core/player_core.h"

#include <cstring>

#include "diag/log.h"
#include "rt/realtime.h"

namespace folia::core {
namespace {

// 从第 from 帧起清零；from 可能是负数（解码错误），一律从头清
void silence_from(float* const* channels, int from, int frames, int channel_count) noexcept {
  const int start = from > 0 ? from : 0;
  if (start >= frames) return;
  const std::size_t offset = sizeof(float) * static_cast<std::size_t>(start);
  const std::size_t bytes = sizeof(float) * static_cast<std::size_t>(frames - start);
  for (int ch = 0; ch < channel_count; ++ch) {
    std::memset(reinterpret_cast<char*>(channels[ch]) + offset, 0, bytes);
  }
}

}  // namespace

PlayerCore::PlayerCore() : pump_(2) {
  rt::enable_denormal_flush();
  chain_.prepare(sample_rate_, 2);
  pump_.start();
}

PlayerCore::~PlayerCore() {
  close_sink();
  pump_.stop();
}

bool PlayerCore::open_sink(std::unique_ptr<sink::AudioSink> sink,
                           const sink::SinkConfig& config) {
  // 顺序是有意的：先停掉旧回调，再改 DSP 参数，最后才开新流。
  // 反过来的话，prepare() 会在音频线程还在 process() 时重建模块系数。
  close_sink();
  last_sink_error_.store(0, std::memory_order_release);
  if (!sink) {
    FLOG_E("core.open_sink: null sink");
    return false;
  }

  prepare(config.sample_rate, config.channels);
  sink_ = std::move(sink);
  // 先挂断连通知再 open：设备切换导致的断开也要能被上层看到。
  sink_->set_disconnect_listener(&PlayerCore::sink_disconnect_thunk, this);
  if (!sink_->open(config, &PlayerCore::render_thunk, this)) {
    last_sink_error_.store(sink_->last_result(), std::memory_order_release);
    FLOG_E("core.open_sink: sink.open failed err=%d", last_sink_error_.load());
    sink_.reset();
    return false;
  }

  // 设备可能给出与请求不同的采样率。DSP 系数与时钟都必须按"实际值"来，
  // 否则进度条按错误比例前进，听起来就是变速。
  const int actual_rate = sink_->sample_rate();
  if (actual_rate > 0 && actual_rate != config.sample_rate) {
    FLOG_W("core.open_sink: device rate %d != requested %d, reprepare DSP", actual_rate,
           config.sample_rate);
    prepare(actual_rate, config.channels);
  }
  channel_count_ = config.channels;
  sample_rate_ = static_cast<double>(actual_rate > 0 ? actual_rate : config.sample_rate);
  clock_.configure(sample_rate_, chain_.latency_samples());

  if (!sink_->start()) {
    last_sink_error_.store(sink_->last_result(), std::memory_order_release);
    FLOG_E("core.open_sink: sink.start failed err=%d", last_sink_error_.load());
    sink_->close();
    sink_.reset();
    return false;
  }
  FLOG_I("core.open_sink ok: rate=%.0f ch=%d latency=%d", sample_rate_, channel_count_,
         chain_.latency_samples());
  return true;
}

void PlayerCore::close_sink() {
  if (!sink_) return;
  sink_->stop();
  sink_->close();
  sink_.reset();
}

void PlayerCore::prepare(double sampleRateHz, int channels) {
  sample_rate_ = sampleRateHz;
  channel_count_ = channels;
  chain_.prepare(sampleRateHz, channels);
  clock_.configure(sampleRateHz, chain_.latency_samples());
  position_frames_.store(0, std::memory_order_release);
}

void PlayerCore::play() {
  pump_.set_running(true);
  const State previous = state_.exchange(State::kPlaying, std::memory_order_acq_rel);
  FLOG_I("core.play (was state=%d, buffered=%d)", static_cast<int>(previous),
         pump_.buffered_frames());
  if (previous != State::kPlaying) {
    emit_control(Event{Event::Type::kStateChanged, static_cast<std::uint8_t>(State::kPlaying), 0});
  }
}

void PlayerCore::pause() {
  pump_.set_running(false);
  const State previous = state_.exchange(State::kPaused, std::memory_order_acq_rel);
  FLOG_I("core.pause (was state=%d)", static_cast<int>(previous));
  if (previous != State::kPaused) {
    emit_control(Event{Event::Type::kStateChanged, static_cast<std::uint8_t>(State::kPaused), 0});
  }
}

void PlayerCore::stop() {
  pump_.set_running(false);
  position_frames_.store(0, std::memory_order_release);
  reset_pending_.store(true, std::memory_order_release);
  state_.store(State::kIdle, std::memory_order_release);
  emit_control(Event{Event::Type::kStateChanged, static_cast<std::uint8_t>(State::kIdle), 0});
}

void PlayerCore::seek_micros(std::int64_t micros) {
  if (micros < 0) micros = 0;
  const std::uint64_t frame =
      static_cast<std::uint64_t>(static_cast<double>(micros) * sample_rate_ / 1'000'000.0);
  FLOG_I("core.seek -> %lld us (frame=%llu)", static_cast<long long>(micros),
         static_cast<unsigned long long>(frame));
  // 立即反映到 UI；音源真正的 seek 由音频线程在下一块开头执行
  position_frames_.store(frame, std::memory_order_release);
  pump_.request_seek(frame);  // 解码线程负责真正落地；这里只更新"界面时间"
  reset_pending_.store(true, std::memory_order_release);
}

void PlayerCore::install_source(std::unique_ptr<decode::AudioSource> source) {
  const bool empty = source == nullptr;
  if (empty) {
    FLOG_I("core.install_source: cleared");
  } else {
    FLOG_I("core.install_source: rate=%d out_ch=%d frames=%llu", source->format().sample_rate,
           source->format().channels,
           static_cast<unsigned long long>(source->total_frames()));
  }
  pump_.set_source(std::move(source));
  slot_empty_.store(empty, std::memory_order_release);
}

void PlayerCore::unload_source() {
  pump_.set_source(nullptr);
  slot_empty_.store(true, std::memory_order_release);
}

void PlayerCore::set_volume(float gain) noexcept {
  if (!(gain >= 0.0f)) gain = 0.0f;  // NaN / 负数一律当静音
  if (gain > 1.0f) gain = 1.0f;
  volume_.store(gain, std::memory_order_release);
}

void PlayerCore::apply(const model::Prescription& prescription) {
  chain_.apply(prescription);
  clock_.set_pipeline_latency(chain_.latency_samples());
}

bool PlayerCore::poll_event(Event& out) {
  if (control_events_.pop(out)) return true;
  return audio_events_.pop(out);
}

void PlayerCore::render_thunk(void* user, float* const* channels, int frames) noexcept {
  static_cast<PlayerCore*>(user)->render(channels, frames);
}

void PlayerCore::render(float* const* channels, int frames) noexcept {
  if (frames <= 0 || channels == nullptr) return;

  const int tick = render_count_++;
  const bool sampling = (tick < 3) || (tick % 500 == 0);

  // seek 走了解码线程（pump_.request_seek），这里只负责把 DSP 尾音清掉
  if (reset_pending_.exchange(false, std::memory_order_acq_rel)) chain_.reset();

  const State state = state_.load(std::memory_order_acquire);
  if (state != State::kPlaying || slot_empty_.load(std::memory_order_acquire)) {
    if (sampling) {
      FLOG_D("render #%d frames=%d silent (state=%d empty=%d)", tick, frames,
             static_cast<int>(state), slot_empty_.load(std::memory_order_relaxed) ? 1 : 0);
    }
    silence_from(channels, 0, frames, channel_count_);
    return;  // "未装载/未播放"不是断流
  }

  // 门控只在本块开头读一次：seek 落地会在回调中途把 priming 从 true 翻成 false，
  // 两次读取可能不一致。用同一快照决定"时钟是否推进/是否记欠载"，避免位置漂移。
  const bool priming = pump_.priming();

  const int got = pump_.pull(channels, frames);
  if (got < frames) silence_from(channels, got, frames, channel_count_);

  if (sampling) {
    FLOG_D("render #%d frames=%d got=%d buffered=%d eof=%d priming=%d", tick, frames, got,
           pump_.buffered_frames(), pump_.exhausted() ? 1 : 0, priming ? 1 : 0);
  }

  if (got <= 0) {
    if (pump_.exhausted()) {  // 真放完了
      FLOG_I("render: track ended (tick=%d)", tick);
      if (state_.exchange(State::kEnded, std::memory_order_acq_rel) == State::kPlaying) {
        // 状态机闭环：曲终必须联动停泵，否则解码线程会在 at_end 后反复空读。
        // set_running 只做原子写 + notify，非阻塞，可在音频回调里调用。
        // 重播/换曲时 play() 会重新 set_running(true) 唤醒它（见 play / openIndex）。
        pump_.set_running(false);
        emit_audio(Event{Event::Type::kTrackEnded, static_cast<std::uint8_t>(State::kEnded), 0});
      }
      return;
    }
    // seek/换源后的重填期：解码线程正定位或等第一块新数据，这段静音是预期的，
    // 不是"解码跟不上"。既不记 xrun，也不打告警，避免把诊断指标污染成假欠载。
    if (priming) {
      ++zero_pulls_;
      return;
    }
    // 回调在跑、却一直拉不到数据：这才是真的欠载现场。
    // 只在前几次和每 200 次打一条，避免把日志刷爆。
    if (zero_pulls_ < 5 || zero_pulls_ % 200 == 0) {
      FLOG_W("render: pull=0 while playing (tick=%d buffered=%d eof=%d xruns=%llu)", tick,
             pump_.buffered_frames(), pump_.exhausted() ? 1 : 0,
             static_cast<unsigned long long>(xruns_.load()));
    }
    const bool first_of_burst = (zero_pulls_ == 0);
    ++zero_pulls_;
    const std::uint64_t total = xruns_.fetch_add(1, std::memory_order_relaxed) + 1;  // 缓冲欠载
    // kUnderrun 只在"进入欠载突发的第一块"发一次（边沿触发），value 带累计计数。
    // 若每块都发，几十块的突发会灌满 64 槽事件环，把后面的 kTrackEnded 挤掉。
    if (first_of_burst) emit_audio(Event{Event::Type::kUnderrun, 0, static_cast<std::int64_t>(total)});
    return;
  }
  zero_pulls_ = 0;
  if (got < frames && !priming) xruns_.fetch_add(1, std::memory_order_relaxed);

  const dsp::Block block{channels, channel_count_, frames};
  chain_.process(block);

  const float volume = volume_.load(std::memory_order_relaxed);
  if (volume != 1.0f) {
    for (int ch = 0; ch < channel_count_; ++ch) {
      float* samples = channels[ch];
      for (int i = 0; i < frames; ++i) samples[i] *= volume;
    }
  }
  // 门控期间播的是 seek 前的旧缓冲，时钟已在 seek_micros 里跳到目标位置，
  // 这里若再推进就会把位置越推越远（拖到 84s 却显示 85s）。冻结到新数据接上为止。
  if (!priming) position_frames_.fetch_add(static_cast<std::uint64_t>(got), std::memory_order_relaxed);
}

void PlayerCore::sink_disconnect_thunk(void* user, int error) noexcept {
  static_cast<PlayerCore*>(user)->on_sink_disconnect(error);
}

void PlayerCore::on_sink_disconnect(int error) noexcept {
  FLOG_E("core: output sink disconnected err=%d", error);
  last_sink_error_.store(error, std::memory_order_release);
  // 音频线程是本事件环的唯一生产者；这里只投递，绝不在回调线程重建输出流。
  emit_audio(Event{Event::Type::kSinkDisconnected, 0, static_cast<std::int64_t>(error)});
}

void PlayerCore::emit_control(Event event) noexcept { control_events_.push(event); }

void PlayerCore::emit_audio(Event event) noexcept { audio_events_.push(event); }

}  // namespace folia::core
