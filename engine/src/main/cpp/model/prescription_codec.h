#pragma once

// Prescription 的 proto3 线格式编解码 —— 唯一数据模型的运行时实现（8E.4）。
//
// 契约来源：engine/proto/prescription.proto。字段号在此"硬绑定"，任何重编号都必须
// 同时改 proto 与本文件的 golden 测试；test_prescription_codec.cc 会锁死字段号，
// 防止三方定义（proto / C++ struct / Kotlin data class）悄悄漂移。
//
// 为什么手写而不是 codegen：
//   1) 主机单测与 CI 无需安装 protoc / Djinni，引擎保持"零工具链依赖"；
//   2) proto 是唯一契约文本，本文件是它的可执行镜像，语义一一对应；
//   3) 将来把 protoc 接进 Gradle/CMake 时，用生成代码替换本文件即可，
//      上层（facade / core / UI）零改动。
//
// 线格式要点（proto3）：
//   varint   —— 7 位一字节、最高位续位
//   fixed32  —— 小端 4 字节（float 按 IEEE-754 位拷贝）
//   length-delimited —— 长度前缀 + 原始字节（用于 repeated message）
//   未知字段按 wire type 跳过 —— 旧版读到新版新增字段不会解析失败（向前兼容）。

#include <cstddef>
#include <cstdint>
#include <vector>

#include "model/prescription.h"

namespace folia::model {

// 将配方序列化为 prescription.proto 的 proto3 线格式。
// 不修改输入，不做夹取 —— 夹取属于 sanitized() 的职责，收发两端各管各的。
std::vector<std::uint8_t> encode_prescription(const Prescription& in);

// 解析 proto3 字节并写入 out。
// 语义：只覆盖"线上真实出现"的字段；未出现的字段保留 out 的既有值，
// 因此调用方应以默认构造的 Prescription 作为起点，从而保留中性默认值
// （passthrough=true / width=1.0 / q=0.707 …）。
// 返回 false = 线格式损坏（截断 / 非法 varint / 长度越界），此时 out 不可用。
bool decode_prescription(const std::uint8_t* data, std::size_t size, Prescription& out);

}  // namespace folia::model
