#include <cstdio>

#include "harness.h"

int main() {
  int failed = 0;
  for (const folia::test::Case& test_case : folia::test::cases()) {
    const int before = folia::test::failures();
    std::printf("[ RUN  ] %s\n", test_case.name);
    test_case.fn();
    const bool ok = folia::test::failures() == before;
    std::printf("[ %s ] %s\n", ok ? " OK " : "FAIL", test_case.name);
    if (!ok) ++failed;
  }
  std::printf("\n%d case(s), %d failed\n", static_cast<int>(folia::test::cases().size()), failed);
  return failed == 0 ? 0 : 1;
}
