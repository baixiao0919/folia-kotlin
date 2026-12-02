# folia-native

Folia 风格的安卓原生音乐播放器。当前进度：**基础可用 + 调音框架** —— 能扫描本地音乐、按队列播放、切歌、拖进度、后台播放；
调音支持简单层/高级层双层编辑，两层共享同一份 `Prescription`，切换不丢参数。
底层（时钟 / 解码 / DSP / 线程模型 / 模块边界）按"以后还要改十年"的标准铺好了。

- 报告 §5 全局不变量 → 逐条落到代码（见下表）
- 报告 §8F 技术栈 → Kotlin/Compose 壳 + C++20 引擎 + CMake + Oboe（Maven prefab）+ Djinni/protobuf
- 报告 §8C 透明性 → 结构性旁路，逐样本验证
- 报告 §8E 维护成本 → 注册表单一真源，加格式 / 加模块只改一行

## 现在能跑什么

| 能力 | 状态 |
| --- | --- |
| 本地曲库（MediaStore 扫描 + 权限处理） | ✅ 实现 |
| 播放 / 暂停 / 上一首 / 下一首 / 拖进度 / 音量 | ✅ 实现（队列在引擎侧，不在 UI 侧） |
| 真实解码：WAV / FLAC / MP3 | ✅ dr_libs，**主机 57 项单测含真解码** |
| 真实解码：AAC / M4A / OGG / OPUS / AMR | ✅ MediaCodec（NDK 系统解码器，编译通过、未真机验证） |
| 桌面兜底解码：WMA / APE 等 | ✅ 可选 FFmpeg（`pkg-config` 找到即启用） |
| 后台播放 + 通知栏 + 锁屏 + 耳机线控 | ✅ MediaSession + 前台服务 + 音频焦点 |
| 音频设备切换（接入/拔出蓝牙、耳机） | ✅ `ErrorDisconnected` 走边沿事件，上层重建输出流并恢复进度/状态，不再"播放中却无声" |
| C++ 引擎核心（时钟 / 解码泵 / DSP 链 / PEQ / 宽度 / 增益 / LRC） | ✅ 主机 66 项单测（1 例 M4A 依赖 FFmpeg 解码库，本机缺失时跳过） |
| 调音配方单一真源 | ✅ proto3 编解码（`engine/proto/prescription.proto`），Kotlin 编码 / C++ 解码同一份字节，`PeqBand.q` 不再丢失 |
| 调音双层视图 | ✅ 简单层（直通/预设/低音/高音/交叉/宽度/前级）+ 高级层（PEQ 逐段 + Canvas 图形 EQ 拖节点）；共享一份 `Prescription`，切换不丢参数 |
| 阶段 3 调音模块 | ✅ 音调（低频/高频 shelf）+ 交叉馈送两个新 DSP 模块，注册表按信号链顺序接入；6 个出厂预设 |
| 阶段 4 调音链收口 | ✅ 响度补偿（等响曲线）+ 声道矩阵（单声道/仅左/仅右/平衡）+ 真峰限幅（削波保护）+ 链尾 TPDF 抖动；四者均为独立 DSP 模块，按注册表顺序接入，中性时结构性旁路 |
| 参数平滑 | ✅ `rt::SmoothedValue` 一处实现，增益/宽度/交叉/响度/矩阵全部复用；Chain 统一处理渐入渐出，消除拖动与切方案时的咔哒声 |
| 图形 EQ 曲线 | ✅ Canvas 绘制频率响应，与引擎 biquad 同公式（`EqResponse`），拖节点原子改频率/增益；11 项曲线单测 |
| 多套调音方案 | ✅ 方案库（命名、新建、重命名、删除、切换）；编辑只改当前方案、其余原样保留；整库持久化，旧单配方数据自动迁移成"默认方案" |
| 调音状态一致性 | ✅ 48 项 domain 单测 + 3 项 Kotlin codec 契约测试：夹取、段数上限、直通联动、预设套用、拖动合并落盘、跨视图同值、频响正确性、方案隔离与增删改 |
| 命令 / 事件通道 | ✅ 配方按二进制原子生效；事件按 `(type, arg, value)` 原样过桥，不截断 64 位 payload |
| APK 构建（arm64-v8a + armeabi-v7a） | ✅ 本机实测 BUILD SUCCESSFUL，JNI 符号已核对 |
| 真机运行 | ⬜ 本环境无 KVM/真机，**必须你来验**（见"验证状态"） |
| Vulkan 舞台 / MSDF 歌词 / 封面 | ⬜ 阶段 5 |

## 分层与依赖方向

```
app/        Compose 壳、Hilt 组装点、前台服务、MediaSession   ← 唯一知道具体实现是谁的模块
  ├── domain/   纯 Kotlin：模型 + 契约（import android.* 会编译失败）
  ├── data/     MediaStore 曲库 + DataStore 配方存储
  └── engine/   JNI 实现 PlayerController + CMake/C++20 引擎
```

引擎内部依赖只能单向：`rt / model ← dsp ← core ← bridge`，`decode` 只经 `audio_source.h` 向上暴露。

```
engine/src/main/cpp/
├── rt/        realtime.h（FTZ/DAZ）、spsc_ring.h、float_ring.h、triple_buffer.h、audio_clock.h
├── model/     prescription.h/.cc（配方：可平凡拷贝、带夹取）
├── dsp/       module.h / registry.cc（单一真源）/ chain.cc / biquad / modules/{gain,peq,width}
├── decode/    audio_source.h（音源契约）
│              decoder.h + decoder_registry.cc（格式探测与注册）
│              file_source.cc（交织→planar、声道映射）
│              decoders/{dr_libs,mediacodec,ffmpeg}_decoder.cc
├── sink/      audio_sink.h、null_sink.h（主机）、oboe_sink.cc（Android）
├── core/      player_core（状态机+渲染）、audio_pump（解码线程 + 环形缓冲）
├── lyric/     lrc.cc（解析 + 二分定位）
├── bridge/    engine_facade（薄壳）、jni_entry.cc（临时 JNI，等 Djinni 生成后删）
└── third_party/dr_libs（单文件解码库）
```

## 四个关键决定（都是"以后会感谢现在"的那种）

1. **解码入口是 fd，不是路径。** Android 的 `content://` 没有路径，分区存储下路径随时失效。
   Kotlin 用 `ContentResolver.openFileDescriptor` → `detachFd()`，C++ 内部 `dup()` + `lseek(0)`。
   （`dup` 共享文件偏移量：不重置就会让"依次尝试多个解码器"的探测流程互相踩到，这个坑已经踩过并修了。）

2. **采样率属于输出流，不属于文件。** 引擎不做重采样（劣质 SRC 比不做更糟）。
   换曲时采样率变了，Kotlin 侧就 stop → start 重开输出流；同采样率换曲不重启，避免断顿和爆音。

3. **控制调用全部串行。** C++ 的控制接口不是线程安全的，所以 `EnginePlayer` 用一条命令通道 +
   单消费者协程，而不是到处加锁；音频线程只碰原子量与音源槽。

4. **解码不在音频回调里。** `AudioPump` 在自己的线程上做"seek → 解码 → 交织 → 写环形缓冲"，
   音频回调只做一次 `memcpy` 式的 `pull()`。MediaCodec 单次出帧可能耗到毫秒级，放在回调里必然爆音；
   这条是"能播 m4a"的前提。缓冲欠载只记 `xruns`，不会误判成曲终（曲终要同时满足"源已读完 + 缓冲已空"）。

5. **设备断开由上层恢复，音频线程只投递。** 接入蓝牙时系统切换输出，Oboe 报 `ErrorDisconnected`——
   它的自动重建在"先断旧设备、再连新设备"场景下不可靠。`AudioSink` 抽象出 `DisconnectFn`，
   音频线程只发一条 `kSinkDisconnected` 边沿事件；`EnginePlayer` 在串行命令通道里重建输出流、
   seek 回原进度、按断连前状态续播。引擎对 Oboe/蓝牙零感知，恢复路径与 play/pause 共用同一上下文。

## 构建与验证

主机（不需要 NDK / Android，本机已实测）：

```bash
cmake -S engine -B engine/build-host -G Ninja -DCMAKE_BUILD_TYPE=Debug
cmake --build engine/build-host
./engine/build-host/tests/folia_tests        # 57 case(s)，1 例依赖 FFmpeg 解码库

./gradlew :domain:test                       # 48 case(s)：调音 reducer / 会话契约 / 图形 EQ 频响 / 方案库
./gradlew :engine:test                       # 3 case(s)：Kotlin protobuf 编码字段号契约
```

解码测试用 ffmpeg 现场生成 FLAC/MP3/M4A 素材（不把二进制塞进仓库）；没有 ffmpeg 时只跑自造 WAV 的用例。

Android（NDK 27 + SDK 35，Oboe 走 Maven prefab，不需要 vcpkg）：

```bash
echo "sdk.dir=/path/to/android-sdk" > local.properties
./gradlew :app:assembleDebug
```

本机实测结果：

```
BUILD SUCCESSFUL
app-debug.apk 13 MB
lib/{arm64-v8a,armeabi-v7a}/libfolia.so  +  liboboe.so
JNI 导出 20 个符号，与 Kotlin external 声明逐一对齐
```

## 验证状态（说清楚边界）

- **已实证**：C++ 引擎与解码在 hosts 上真编译、真跑、真解码（含 seek、EOF、单声道映射、字节级比对）。
- **已实证**：APK 能完整构建，native 库打进两个 ABI，JNI 符号与 Kotlin 声明一致。
- **未实证**：真机运行。本环境无 KVM、无设备，MediaCodec 解码路径、Oboe 输出、通知与音频焦点
  都只做到"编译正确 + 逻辑自洽"。**请在你机器上跑一遍再决定是否合入上游。**

## 实时路径（这条路径上不允许出现的东西）

```
音频回调：pull(ring) → DSP 链 → 音量 → 返回
            ↑ 无锁、无分配、无系统调用、无日志、无 JNI
解码线程：source->read() → 交织 → ring.write()
            ↑ 可以有 IO、可以有 MediaCodec、可以睡
```

`render()` 里只允许原子读写和内存拷贝。任何"顺手加的"功能（打日志、查数据库、通知 UI）
都必须放到控制线程或事件队列里——这条纪律写在这里，是为了以后 review 时有个明确的标准。

## 加东西的正确姿势

**加一种音频格式**：在 `decode/decoders/` 新建一个实现 `Decoder` 的文件，在 `decoder_registry.cc`
的表里加一行（必要时在 CMake 里加源文件）。`core` / `bridge` / Kotlin 全部零改动。

**加一个 DSP 模块**：新建 `dsp/modules/xxx.cc` 实现 `Module` + `configure` + `is_neutral`，
在 `dsp/registry.cc` 加一行。链顺序、旁路、延迟求和、单测目标都由注册表派生。

**加一个调音字段**：先在 `model/prescription.h` 加带中性默认值的字段，再在模块里映射。
默认值必须能被 `is_neutral` 判成"不存在"，否则会悄悄染色。

## 已知边界（不假装做到）

- 不做重采样：44.1k/48k 混合歌单会各开一次输出流（有几十毫秒切换间隙）。
- 5.1/7.1 只取前两路，没有下混矩阵。
- AAC 末尾按帧对齐，可能多出几十毫秒静音（无 gapless 元数据）。
- 没有封面、没有歌词上屏（阶段 5）；简单层的预设/Bass/Treble/Crossfeed、高级层的图形 EQ、多套调音方案分别在阶段 3、4。
- 调音链现已覆盖 RG/前级/PEQ/交叉/宽度/音调/响度/矩阵/限幅/dither；仍缺 FIR 卷积与 HRTF/SOFA 空间处理（需外部 IR 资源，注册表已留位），以及 ReplayGain 自动扫描（目前仅手动字段）。
- 限幅是真峰包络检测（attack 1ms / release 120ms），非离线预览式峰值限制；单声道/仅左/仅右是 2 声道内的重排，不做 5.1/7.1 下混矩阵。
- 曲库只扫 MediaStore，不支持 SAF 目录 / 网络流（`MusicLibrary` 契约已留好）。

## 下一步（对应报告 §9）

| 阶段 | 落点 |
| --- | --- |
| 1 收尾 | ✅ `Prescription` 走 protobuf 单一线格式；事件按 `(type,arg,value)` 保真过桥。⬜ 接入 Djinni 代码生成（需工具链）替换手写 JNI |
| 2 | ✅ 双层调音 UI：简单层/高级层共享同一份 `Prescription`，`ToneReducer` 纯函数裁决，`ToneSession` 统一落盘/下发 |
| 3 | ✅ 6 个出厂预设、Bass/Treble（shelf）、Crossfeed（一阶低通交叉），3 个新模块按注册表接入 |
| 4 | ✅ PEQ 图形 EQ（Canvas 频响曲线 + 拖节点）+ 多套调音方案（命名/新建/重命名/删除/切换，整库持久化）；调音链剩余缺口已收口：响度/矩阵/限幅/dither + 统一参数平滑 |
| 5 | `engine/src/main/cpp/render/`（Vulkan/MSDF），`PlayerScreen` 换成 SurfaceView 舞台 |
| 6（部分） | ⬜ FIR 卷积 / HRTF·SOFA 空间（需外部 IR 资源）；参数已预留，注册表留位 |
