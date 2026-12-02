# third_party

## dr_libs（dr_wav / dr_flac / dr_mp3）

- 来源：https://github.com/mackron/dr_libs
- 许可：Public Domain (Unlicense) 或 MIT-0，二选一（见各文件末尾许可声明）
- 版本：随文件头 `vX.Y.Z` 标注；升级时整文件替换，不做本地修改
- 为什么用它：单文件、零系统依赖、能在 host 上跑真解码单测；Android 直接编进 `libfolia.so`
- 覆盖格式：WAV / FLAC / MP3
- 不覆盖：AAC/M4A/OGG/OPUS/WMA —— 这些走可选的 FFmpeg 兜底解码器

实现编译单元只有一个：`engine/src/main/cpp/third_party/dr_libs_impl.cc`
（第三方代码单独一个 TU，并关闭警告，避免污染我们自己的 `-Wall -Wextra` 输出。）

## FFmpeg（可选）

不随仓库分发。桌面构建若 `pkg-config` 找到 `libavformat/libavcodec/libswresample/libavutil`
就自动启用（`FOLIA_WITH_FFMPEG=1`）；Android 侧需要自行提供预编译产物并在 CMake 里加
`FOLIA_HAVE_FFMPEG` 的 include/link 配置。缺失时引擎只支持 WAV/FLAC/MP3，其余格式
`load_fd` 返回失败，上层会显示"无法播放这个文件"，不会静默播放错误内容。
