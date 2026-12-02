#pragma once

// 极简测试框架：不引第三方依赖，保持"地基"零外部耦合。
// 若将来迁到 GoogleTest，只需替换本文件——用例只用到 TEST/CHECK 三件套。

#include <cmath>
#include <cstdio>
#include <string>
#include <vector>

namespace folia::test {

struct Case {
  const char* name;
  void (*fn)();
};

inline std::vector<Case>& cases() {
  static std::vector<Case> all;
  return all;
}

inline int& failures() {
  static int count = 0;
  return count;
}

struct Registrar {
  Registrar(const char* name, void (*fn)()) { cases().push_back(Case{name, fn}); }
};

inline void report(const char* file, int line, const char* expression, const std::string& detail) {
  ++failures();
  std::fprintf(stderr, "    FAIL %s:%d  %s%s%s\n", file, line, expression, detail.empty() ? "" : "  -> ",
               detail.c_str());
}

template <typename T>
std::string show(const T& value) {
  if constexpr (std::is_arithmetic_v<T>) {
    return std::to_string(value);
  } else {
    return "<value>";
  }
}

}  // namespace folia::test

#define TEST(name)                                              \
  static void name();                                           \
  static ::folia::test::Registrar registrar_##name(#name, name); \
  static void name()

#define CHECK(condition)                                                     \
  do {                                                                       \
    if (!(condition)) ::folia::test::report(__FILE__, __LINE__, #condition, {}); \
  } while (false)

#define CHECK_EQ(actual, expected)                                                          \
  do {                                                                                      \
    auto&& lhs = (actual);                                                                  \
    auto&& rhs = (expected);                                                                \
    if (!(lhs == rhs)) {                                                                    \
      ::folia::test::report(__FILE__, __LINE__, #actual " == " #expected,                   \
                            ::folia::test::show(lhs) + " vs " + ::folia::test::show(rhs));   \
    }                                                                                       \
  } while (false)

#define CHECK_NEAR(actual, expected, epsilon)                                     \
  do {                                                                            \
    const double lhs = static_cast<double>(actual);                               \
    const double rhs = static_cast<double>(expected);                             \
    if (std::fabs(lhs - rhs) > (epsilon)) {                                       \
      ::folia::test::report(__FILE__, __LINE__, #actual " ~= " #expected,         \
                            std::to_string(lhs) + " vs " + std::to_string(rhs));  \
    }                                                                             \
  } while (false)
