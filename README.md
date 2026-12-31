# Mini TinyASR Keyboard

<img src="app/src/main/res/drawable-nodpi/project_icon.jpg" alt="Mini TinyASR Keyboard 图标" width="128" height="128">

[下载 Android arm64 APK 和 SHA-256](https://github.com/bhzhao19/mini-tiny-asr-keyboard/releases/tag/v0.1.0)

独立的 Android 输入法，包名 `io.github.bhzhao19.minitinyasr`。底栏在 26 键全拼和英文直输之间切换。每次切进英文都从小写开始。英文 `Z` 左侧的 `⇧` 单击只大写下一个字母，250 毫秒内双击锁定大写，再点 `⇪` 解除锁定。`?123` 打开数字和符号。密码框暂时使用英文直输并隐藏候选和麦克风。

中文模式用 `v` 输入 `ü`。`z` 左侧的 `'` 分开两个拼音音节。输入 `xi` 后点 `'` 再输入 `an`，或直接在输入 `xian` 后点 `'`，都可按 `xi'an` 查找「西安」。空格接受首选，退格编辑正在输入的拼音。中英文都保留固定高度的上方横栏，有候选时才显示候选词和展开箭头。展开后可纵向滚动继续加载。手动收起保留拼音，选词后回到键盘。

安装后在 Android 系统设置中启用并选中输入法。键盘左上角齿轮可切换中文或英文界面，以及明亮、黑暗或跟随系统主题。默认跟随系统明暗，黑暗主题使用 Tokyo Night 配色。Android 13 及以上也可以在系统的应用语言设置里选择中文或英文。 [Tokyo Night 配色来源](https://github.com/tokyo-night/tokyo-night-vscode-theme#color-palette)

在设置中点「键盘高度」，当前页面底部会显示键盘预览。按住预览上方圆形手柄上下拖动，拖动时可看到 20% 和 60% 两条虚线。键盘总高度默认是屏幕的 35%。调整时上方横栏高度固定，字母、符号和底栏按键随高度一起缩放。

第一次点键盘上的麦克风会弹出 Android 系统授权。授权后回到输入框，再点麦克风开始录音，再点一次生成定稿。录音期间字幕仅显示在键盘上。取消、切换语言、切换输入框或收起键盘会丢弃本轮结果。中文固定使用 `zh`，英文固定使用 `en`。输入法以 16 kHz 单声道采集音频，识别在同一 APK 的私有 `:voice` 进程运行。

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
- 测试英文单次大写、250 毫秒内双击锁定大写、点按解锁、中英切换、数字和符号。确认中英文第三排左侧的功能键对齐，密码框只能直输且麦克风隐藏，离开密码框后恢复原语言。
- 英文锁定大写后切到中文，输入 `nihao` 并确认能选中「你好」。再切回英文，确认键帽和输入都从小写开始。
- 用 `xi`、分词键、`an` 依次输入，再单独试一次输入 `xian` 后点分词键。确认两次都能选中「西安」。
- 确认中英文空输入状态都保留横栏，中文生成候选后才出现展开箭头。用左上角齿轮切换三种主题和两种界面语言，并复测跟随系统时的深色切换。分别在中文和英文输入模式点麦克风，检查「正在听…」和 “Listening…” 是否对应。
- 在设置页拖动键盘预览的高度手柄，检查虚线只在拖动中出现。试到 20% 和 60% 两端，松手后返回输入框，确认按键高度更新且横栏高度未变。首次使用时检查默认高度为 35%。
- 撤销麦克风权限后，从键盘点麦克风。检查系统授权弹窗，允许后回到原输入框再次点击开始录音。拒绝时确认没有开始录音。
- 开飞行模式，中文模式读「今天下午三点，我们在图书馆门口见面」，英文模式读 “Please set a reminder for Friday at nine in the morning.”。记录首个可见字幕和结束后的单次定稿。
- 分别在录音中和等待定稿时测试取消、切换语言、切换输入框、隐藏键盘。确认没有迟到的文字上屏。
- 用可调试 APK 录音时，通过 ADB 只结束 `:voice` 进程，验证键盘还能打字、下一次点击麦克风能重连。可用 `adb shell pidof io.github.bhzhao19.minitinyasr:voice` 查 PID，再用 `adb shell run-as io.github.bhzhao19.minitinyasr kill -9 PID` 结束该进程。
