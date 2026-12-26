# 环抱隔离验证组件

本组件以恢复出的原绘制逻辑为依据，不是重新设计仪表。其本目录产物为学习用 JAR / DEX；后续已接入工作区 `InstrumentAssistant/embrace-study` 独立测试 APK，并通过 5 项 Robolectric Native Graphics / API 28 的 Canvas／页面行为检查。测试在 Windows JVM 中运行，不是原 APK、模拟器或车机运行；没有连接车机。

## 已分离的逻辑

- `EmbraceGeometry.java`：原 `t00` 三组参数、`IOoO`／`lOol`／`lOlI` 坐标、`llIO` 的右侧刻度缺口、`mbj`／`mbp` 启动阶段、44 秒周期背景运动。
- `EmbracePainter.java`：按原 `OIlI` 指令及 `onDraw` 的 `L3ad..L4c5` 环抱分支整理左右弧表、刻度、红线、指示点及数字；原背景、遮罩顺序来自 `L22d..L38d`，不是截图估值。
- `CoverPixels.java`：原 `gk2.IlOl` 七像素盒式滤波、三轮双向模糊及 View `IllI` 的 1.25 饱和度处理。调用者先通过 Android Bitmap 缩放为 64×64。
- `CoverPalette.java`：原 `gk2.o0oO` 加权色相／饱和度、`IOoO` 的高亮色和 `onDraw` 的 0.28 秒指数平滑。0.2.0宿主已接入，专项原函数对比待补。
- `templates/EmbraceCenter.java.in`：非紧凑布局封面与普通 LRC；构建时嵌入 8 个原绘制函数。保留原 320px 封面、阴影、500ms 换封面、文字尺寸／位置及歌词布局。

不是原类整包运行。所有应用初始化、授权、媒体仓库、原生加载器和实车输出都被排除在组件之外。原始学习源码保持不变。

## 原函数保留与修复

`prepare-embrace-center.py` 从证据哈希匹配的原 View 选取 `lloO`、`mbn`、`IOIO`、`Il1l`、`IloO`、`OOll`、`OloI`、`o1Ol`。只替换局部 alpha 辅助函数和布局宽度引用；输出位于 `build/generated/`，不修改原始分析文件。

发现并修复一处不能直接照抄的 JADX 结果：`IOIO` 跑马灯被反编译成整数除法，但原指令 `L22..L6a` 是将两个 long 转为 float 后相除。生成器只对当前已核对的表达式修复，并记录源函数／生成模板／原指令哈希。

`l0Ol` 的普通 LRC 分支按原指令 `L17d..L1cb` 重建：当前行先以 128 alpha 绘制，再按播放比例裁剪以 255 alpha 高亮；五行位置、字号缩放、600ms 插值、边缘淡出和长行滚动遵循原函数。没有复制 JADX 中反向的 `Float.isNaN` 错误分支。此模式不包含原字级时间模型。

## 验证

从工作区根目录运行：

```powershell
.\scripts\verify-embrace-component.ps1
& 'C:\Users\heshulin\.cache\codex-runtimes\codex-primary-runtime\dependencies\python\python.exe' -m unittest discover -s .\scripts -p 'test_*xiaoba*.py' -v
& 'C:\Users\heshulin\.cache\codex-runtimes\codex-primary-runtime\dependencies\python\python.exe' -m unittest discover -s .\scripts -p test_embrace_extraction.py -v
```

已有 12 项 JVM 几何／像素检查通过，包括三组布局端点、左右坐标、右侧缺口、进场扫描及背景周期。24 组固定随机封面与从原 `gk2` 单独提取的两个纯函数逐像素一致。只执行这两个隔离 Java 数学函数，没有加载整个原类、DEX、APK 或本地库。

另外 26 项恢复工具测试和 7 项函数抽取测试用于检查解析／隔离边界。它们不覆盖 Android 字体、Canvas 栅格化或实车显示。

输出：

- `build/embrace-study-component.jar`：隔离组件，不含原业务 JAR。
- `build/dex/classes.dex`：D8 产物，min API 28。
- `build/verification.json`：编译、离线检查及未验证事项。
- `build/center-evidence.json`：8 个选取函数及变换证据。
- `build/reference/reference-evidence.json`：原像素纯函数快照哈希。

## 尚未完成

当前不是完整主题等价恢复。紧凑布局的 `vd0` 叠层未恢复，完整帧接口明确拒绝该布局；逐字卡拉 OK、原转速／车速平滑和帧调度尚未接入。0.2.0已补280ms中央快照及遮黑过渡、封面取色与平滑，并把宿主进场改为原2600ms；5项既有回归通过，但新增行为专项测试仍待补。没有地图、网络歌词或媒体采集通道。

独立测试宿主已构建，封面／歌词／内缩／竖屏 Canvas 图片位于 `InstrumentAssistant/embrace-study/build/study-screenshots/`，验证报告为该模块 `build/study-verification.json`。此目录 `build/verification.json` 仍只记录纯编译／离线算法脚本的验证范围，不能用于判断后续宿主运行状态。

下一步在可用模拟器／独立 Android 测试设备核对 APK 页面，并补齐上述状态过渡；不得把原 `JniBridge` 拉回依赖，也不得把当前离线输入用于实车输出。原主题移植／分发授权仍未确认。
