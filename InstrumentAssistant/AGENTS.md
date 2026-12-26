# InstrumentAssistant 开发规则

LYNK OS N 车机仪表助手工程。以下规则优先于通用开发习惯；与代码注释或旧文档冲突时，以本文件为准。

## 目标设备

实车实测（2026-11-28，仪表照片 + 只读诊断页）：

- LYNK OS N 2.0.0，页面版本标识 76678541
- Android 9 / API 28，ABI arm64-v8a
- 制造商 QUALCOMM，型号 CS11
- 显示：Display 0/1/2 = 1920×1080，Display 3 = 1024×274
- Display 2 已验证可向物理仪表投 Presentation（停车定位卡实拍确认）

2026-11-29 用户上传的 JSON 已取得 Build.DISPLAY/ID：`23.01.10.30531.60351`，incremental=`6`。车机序列号仍未取得；不得用页面标识顶替固件字段，不得从模糊照片推断。

## 事实边界

- 演示数据必须显式标注。96 km/h、3400 RPM 是预览值，不是车辆数据。
- 未经实车验证的能力，不写进版本说明、不写进 UI 文案、不当成交付结论。
- 静态反编译得到的调用链不等于运行时已接通。区分三级证据：接口可见、调用返回、显示正确。
- 照片或日志模糊的地方直接写"未取得"，不补全、不猜测。

## 安全红线

- 车辆静止（P 挡）才能做投屏与诊断操作。
- 不改固件、不 root、不改工程菜单、不改 ADB 网络、不改车辆设置、不替换系统服务。
- 不主动抢屏，不与原车警告争用显示层级。
- 反编译只针对自有设备上的应用、只用于读取接口。不用于绕过授权、破解付费功能或分发修改版。

## 构建

工具链在工程同级 `.toolchain`，不要改全局 Java 或 Android SDK。

```powershell
$tc = "D:\codex_file_02\安卓开发\.toolchain"
& "$tc\gradle-8.9\bin\gradle.bat" -p "D:\codex_file_02\安卓开发\InstrumentAssistant" :embrace-study:assembleDebug
```

- `:embrace-study` 是当前主交付模块；`:app` 与 `desktop-preview/` 是历史基线，不是验收对象。
- 并发会话可能同时构建。遇到 JAR 占用或输出路径重叠，改单 worker 重试，不要删除他人产物。
- 构建成功不等于验收通过。验收看测试报告与实际截图。

## 交付命名

用中文短名，不要长英文串：

- `仪表助手_<版本>.apk`
- `检查助手_<版本>.apk`
- `联合测试_仪表<版本>_检查<版本>.zip`
- `测试说明.md`

## 设备取证

- 脚本：`D:\codex_file_02\安卓开发\scripts\collect-device-info.ps1`，只读，支持 `-Pull` 拉 APK、`-Screenshots`。
- 输出目录：`D:\codex_file_02\安卓开发\device-dumps\`
- ADB 在 `D:\codex_file_02\安卓开发\car-toolkit\platform-tools\adb.exe`，不在 PATH，调用必须写全路径。
- `adb exec-out screencap -p >` 在 PowerShell 下会损坏 PNG。改用 `shell screencap -p /sdcard/x.png` 再 `pull`。

## 记忆入口

- 当前状态与未完成事项：`D:\codex_file_02\安卓开发\memory\current.md`
- 车机固件与实车证据：`D:\codex_file_02\安卓开发\memory\topics\vehicle-firmware.md`
- 开工先读 `current.md` 的"最新状态覆盖"段落，它优先于文件内的历史记录。
