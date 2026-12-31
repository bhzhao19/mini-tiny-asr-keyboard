# Mini TinyASR Keyboard

[下载 Android arm64 APK 和 SHA-256](https://github.com/bhzhao19/mini-tiny-asr-keyboard/releases/tag/v0.1.0)

独立的 Android 输入法，包名 `io.github.bhzhao19.minitinyasr`。底栏在 26 键全拼和英文直输之间切换。`ABC / abc` 切换英文大小写，`?123` 打开数字和符号。密码框暂时使用英文直输并隐藏候选和麦克风。

中文模式用 `v` 输入 `ü`。空格接受首选，退格编辑正在输入的拼音。候选栏可横滑，右侧箭头展开纵向候选列表，滚动时继续加载。手动收起保留拼音，选词后回到键盘。

安装后打开设置页，启用并选中输入法，授予麦克风权限。点麦克风开始录音，再点一次生成定稿。录音期间字幕仅显示在键盘上。取消、切换语言、切换输入框或收起键盘会丢弃本轮结果。中文固定使用 `zh`，英文固定使用 `en`。输入法以 16 kHz 单声道采集音频，识别在同一 APK 的私有 `:voice` 进程运行。

## 构建

需要 JDK 21、Android SDK Platform 35、Build Tools 36.0.0、NDK 28.2.13676358。交叉编译和 Gradle 路径还需要 SDK CMake 3.22.1。APK 仅支持 `arm64-v8a`，最低 Android 8.0。

### 完整版

在 Linux 上用项目脚本交叉编译 librime **1.10.0**。脚本下载并校验固定版本的 librime、Boost 1.84.0、yaml-cpp 0.8.0、LevelDB 1.23 和 OpenCC 1.1.7。Marisa 0.2.6 使用 OpenCC 源码自带的版本。编译使用 NDK 28.2 的 Android API 26 arm64 工具链，依赖静态链接进 `librime.so`。需要 `curl`、`tar`、`sha256sum` 和 Python 3。 [librime 1.10.0 构建配置](https://github.com/rime/librime/blob/1.10.0/CMakeLists.txt)

```bash
export JAVA_HOME=/path/to/jdk-21
export ANDROID_HOME=/path/to/android-sdk
./scripts/build-rime-android.sh
RIME_SDK="$PWD/build/rime-sdk" ./scripts/build-apk.sh dist/mini-tiny-asr-keyboard.apk
```

已有源码归档时，可以用 `RIME_ARCHIVES=/path/to/archives` 指定目录。文件名和校验值见交叉编译脚本。生成的 SDK 包含 `include/rime_api.h`、`lib/arm64-v8a/librime.so` 和 `licenses/`。也可以使用同样布局的预编译 SDK，直接运行第二条构建命令。

Gradle 路径为 `./gradlew assembleDebug -PrimeSdk=/absolute/path/to/rime-sdk`，输出 `app/build/outputs/apk/debug/app-debug.apk`。SDK 构建脚本会签名、检查 16 KiB APK 对齐、用 `aapt` 检查权限并生成 SHA-256。

### 预览 APK

早期的 `dist/mini-tiny-asr-keyboard-preview.apk` 含键盘、TinyASR、两种语言模型、Silero VAD 和朙月拼音数据。预览版未打包 Android 版 librime，因此中文模式显示「拼音词库不可用」，字母按原样输入。语音仍按键盘语种选择模型。可用以下命令复建预览版。

```bash
./scripts/build-apk.sh dist/mini-tiny-asr-keyboard-preview.apk
cd dist
sha256sum -c mini-tiny-asr-keyboard-preview.apk.sha256
```

## 数据来源与许可证

应用原创代码使用 Apache-2.0。Rime 数据版本固定为朙月拼音 `79aeae2`、八股文 `e0519d0`、基础配置 `dd84abe`、笔画数据 `65fdbbf`，均来自本机构建环境中的发行版数据包。简繁转换数据来自 OpenCC 1.1.7。首次进入中文模式时，完整版自动把数据部署到应用私有目录。 [归属与上游来源](app/src/main/assets/licenses/NOTICE.txt)

TinyASR arm64 静态库、`zh.tzf.gz`、`en-ru-uk.tzf.gz` 和 `silero_vad.onnx.gz` 来自本地 `asr-test` 快照。首次录音时按语种解压模型到应用私有目录。TinyASR 使用 Apache-2.0，Silero VAD 使用 MIT。TinyASR 的训练语料归属和完整许可证随 APK 放在 `assets/licenses/`。 [TinyASR 源码](https://github.com/dkaraush/tinyasr/tree/c2e03f26442ab2e4b9e14c3919a85eede2f86d84) · [模型来源](https://huggingface.co/TelegramMessenger/TinyASR)

## 验收记录

已用主机 librime 1.10.0 部署同一套数据，验证 `nihaoma` 的首选「你好吗」及空格上屏、`lv` 候选「绿」、退格、翻过第 24 项后的候选及上屏。完整版 APK 已打包 Android arm64 librime 1.10.0 和 JNI 桥，签名与 16 KiB 对齐校验通过。`aapt dump permissions` 仅列出 `android.permission.RECORD_AUDIO`。

用同一 TinyASR 源码在主机加载两套模型与 VAD。英文合成音频产生了流式字幕和定稿。中文模型成功以 `zh-Hans` 建立会话，此次中文合成音频未产生定稿。

K90 真机检查待做。用完整版在普通和密码输入框检查以下行为。

- 输入 `nihaoma` 选整句，横滑候选，展开滚动并选取后续候选。再次展开后手动收起，继续拼音并退格。
- 测试英文大小写往返、中英切换、数字和符号。确认密码框只能直输且麦克风隐藏，离开密码框后恢复原语言。
- 开飞行模式，中文模式读「今天下午三点，我们在图书馆门口见面」，英文模式读 “Please set a reminder for Friday at nine in the morning.”。记录首个可见字幕和结束后的单次定稿。
- 分别在录音中和等待定稿时测试取消、切换语言、切换输入框、隐藏键盘。确认没有迟到的文字上屏。
- 用可调试 APK 录音时，通过 ADB 只结束 `:voice` 进程，验证键盘还能打字、下一次点击麦克风能重连。可用 `adb shell pidof io.github.bhzhao19.minitinyasr:voice` 查 PID，再用 `adb shell run-as io.github.bhzhao19.minitinyasr kill -9 PID` 结束该进程。
