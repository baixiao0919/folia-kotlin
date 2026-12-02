#include "bridge/engine_facade.h"

#include "decode/file_source.h"
#include "diag/log.h"
#include "sink/audio_sink.h"
#include "sink/null_sink.h"

#if defined(FOLIA_WITH_OBOE)
#include "sink/oboe_sink.h"
#endif

// 编译期兜底：Android 构建若漏掉 Oboe，宁可这里直接失败，
// 也不要静默装配 NullSink —— 那种"播放中却没声音"在真机上极难定位。
#if defined(__ANDROID__) && !defined(FOLIA_WITH_OBOE)
#error "Android build requires FOLIA_WITH_OBOE; check CMake compile-definition propagation to folia_core"
#endif

namespace folia::bridge {
namespace {

// 平台输出唯一装配点：Android 走 Oboe，其余走 NullSink。
// 引擎其余部分对二者无感知（全局不变量 3）。
std::unique_ptr<sink::AudioSink> make_platform_sink() {
#if defined(FOLIA_WITH_OBOE)
  FLOG_I("platform sink: oboe");
  return sink::make_oboe_sink();
#else
  FLOG_W("platform sink: null (no audio output compiled in)");
  return std::make_unique<sink::NullSink>();
#endif
}

}  // namespace

EngineFacade::EngineFacade() : core_(std::make_unique<core::PlayerCore>()) {}

EngineFacade::~EngineFacade() = default;

bool EngineFacade::start(const AudioConfig& config) {
  sink::SinkConfig sink_config;
  sink_config.sample_rate = config.sample_rate;
  // 引擎内部固定双声道（FileSource 负责声道映射）；这里夹住，避免上层传错导致缓冲错位
  sink_config.channels = 2;
  sink_config.frames_per_burst = config.frames_per_burst > 0 ? config.frames_per_burst : 192;
  FLOG_I("facade.start: rate=%d burst=%d", sink_config.sample_rate, sink_config.frames_per_burst);
  // prepare 已移进 open_sink 内部：必须在旧回调停掉之后再做
  const bool ok = core_->open_sink(make_platform_sink(), sink_config);
  if (!ok) {
    last_error_ = "output: failed to open/start (" + std::to_string(config.sample_rate) + " Hz, err=" +
                  std::to_string(core_->last_sink_error()) + ")";
    FLOG_E("facade.start failed: %s", last_error_.c_str());
  } else {
    last_error_.clear();
  }
  return ok;
}

void EngineFacade::stop() {
  core_->stop();
  core_->close_sink();
}

LoadResult EngineFacade::load_fd(int fd, const char* debug_name) {
  LoadResult result;
  last_load_ = result;  // 先置失败：任何提前返回都不会让上层读到上一次的旧值
  FLOG_I("facade.load_fd: fd=%d name=%s", fd, debug_name != nullptr ? debug_name : "?");
  if (fd < 0) {
    last_error_ = "decode: invalid fd";
    FLOG_E("facade.load_fd: invalid fd %d", fd);
    return result;
  }
  auto source = decode::FileSource::open_fd(fd, debug_name);
  if (!source) {
    last_error_ = "decode: no decoder accepted this file";
    FLOG_E("facade.load_fd: no decoder accepted the file");
    return result;
  }

  const decode::AudioFormat format = source->format();
  result.ok = true;
  result.sample_rate = format.sample_rate;
  result.channels = format.channels;
  result.source_channels = source->source_channels();
  result.duration_us = source->duration_micros();
  result.codec = source->codec_name();
  FLOG_I("facade.load_fd ok: codec=%s rate=%d src_ch=%d dur=%lldms",
         result.codec != nullptr ? result.codec : "?",
         result.sample_rate, result.source_channels,
         static_cast<long long>(result.duration_us / 1000));

  core_->install_source(std::move(source));
  last_load_ = result;
  last_error_.clear();
  return result;
}

void EngineFacade::unload() {
  core_->unload_source();
  last_load_ = LoadResult{};
}

void EngineFacade::play() { core_->play(); }

void EngineFacade::pause() { core_->pause(); }

void EngineFacade::seek(std::int64_t micros) { core_->seek_micros(micros); }

void EngineFacade::apply_prescription(const model::Prescription& prescription) {
  core_->apply(model::sanitized(prescription));
}

void EngineFacade::set_volume(float gain) { core_->set_volume(gain); }

int EngineFacade::latency_samples() const { return core_->latency_samples(); }

bool EngineFacade::poll_event(core::Event& out) { return core_->poll_event(out); }

Status EngineFacade::status() const {
  return Status{static_cast<std::uint8_t>(core_->state()), core_->position_micros(),
                core_->xruns(), core_->latency_samples()};
}

}  // namespace folia::bridge
