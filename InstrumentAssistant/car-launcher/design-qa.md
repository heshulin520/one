# 行境 0.2.0 原生桌面视觉验收

日期：2026-11-28。

final result: passed

已补齐高屏图标调整后的最终截图、整屏/局部同图对照和三种尺寸回归。本轮在下文明确限定的独立原生改编范围内，没有发现新的待修复 P0/P1/P2 布局问题；原生字体、独立照片、不包含车控和内嵌地图属于已记录的范围差异。**通过不代表小八逐像素复刻、全功能复刻或 OS N 实车兼容。**

## 发现与修复历史

| 轮次 | 发现与影响 | 修复 | 同图对照证据 |
| --- | --- | --- | --- |
| 第一轮 | P1：橙色壁纸主体在宽屏裁切中丢失，与参考的海岛/天空构图相差过大。P2：300dp 卡片和文字播放按钮过重；Dock 右侧留白；系统导航栏占用底部。 | 换为独立许可的海岛全景照片；宽屏卡片缩至 260dp，封面 96dp，播放控制改为图标；Dock 增加弹性间隔；使用系统沉浸模式。 | `D:\codex_file_02\安卓开发\design-evidence\launcher-v2\compare-home-first.png`、`compare-controls-first.png`；修复后 `compare-home-second.png`、`compare-controls-second.png`。 |
| 第二轮 | P2：满载常用应用时需要验证编辑/设置不被挤走；窄屏界面持续写入相同文本/图像，导致 UI 层级无法获得 idle 状态。 | Dock 按宽度限制常用入口数量；完整 6 项保留在卡片/应用中心。只在文本、封面与播放状态变化时重设视图内容。 | `D:\codex_file_02\安卓开发\InstrumentAssistant\car-launcher\build\runtime-screenshots\launcher-max-favorites.png`；`D:\codex_file_02\安卓开发\design-evidence\launcher-v2\viewport-narrow\responsive-runtime.json`。 |
| 第三轮 | P2：导航入口标题靠左、图标和按钮居中，主轴不一致。 | 标题和当前导航名称统一居中。没有用地图截图伪装真实地图。 | 修复前 `D:\codex_file_02\安卓开发\design-evidence\launcher-v2\compare-map-music-final.png`；修复后 `compare-map-music-accepted.png`。 |
| 第四轮 | P2：1080 高屏仍使用 72dp 图标和 136dp 行高，明显比官网应用中心紧凑。 | 高度至少 900dp 时改为 100dp 图标、192dp 行高、19sp 标题；720 高度及窄屏保留 72dp/136dp。 | 修复前 `D:\codex_file_02\安卓开发\design-evidence\launcher-v2\compare-apps-1080-accepted.png`；修复后 `compare-apps-1080-release.png` 已生成并打开检查，图标/名称/行距无互相覆盖。 |
| 最终复查 | 原聊天中断，最终对照和交付状态未收尾，文档仍保留 41 项旧运行数量。 | 重新运行两个宽屏各 43 项和 5 项窄屏检查，重新生成整屏/底部局部对照；核对同一 APK 哈希。 | `compare-home-release.png`、`compare-controls-release.png`、`compare-apps-release.png` 和对应 `*-1080-release.png`；窄屏 `viewport-narrow/normalized-screenshots/apps.png`、`home-lower.png`。 |

## 参考与证据

- source visual truth path：`D:\codex_file_02\安卓开发\design-evidence\launcher-v2\official-home.webp`、`official-apps.webp`、`official-map-music.webp`。
- 参考网址：[官网截图](https://app.xbcars.cn/#screenshots)、[界面总览](https://doc.xbcars.cn/02-%E6%A1%8C%E9%9D%A2%E4%B8%BB%E7%95%8C%E9%9D%A2/01-%E7%95%8C%E9%9D%A2%E6%80%BB%E8%A7%88%E4%B8%8E%E5%B8%83%E5%B1%80)。
- implementation screenshot path：`D:\codex_file_02\安卓开发\InstrumentAssistant\car-launcher\build\runtime-screenshots`。
- viewport：`emulator-5580`，API 28，160 dpi；原始逻辑视口 1920×720；临时覆盖 1920×1080 和 1000×600。结束恢复原始视口。
- source pixels：HOME/应用 1920×1080，地图/歌词 1080×608。
- state：日间/夜间首页、分类应用中心、设置、纯壁纸、导航入口、6 项常用应用、无媒体/未授权媒体，以及不播放音频的原创测试 MediaSession/LRC。官网歌曲、应用列表和车辆接口不同，不将这些内容差异算作像素回归。
- full-view comparison evidence：最终 `D:\codex_file_02\安卓开发\design-evidence\launcher-v2\compare-home-release.png`、`compare-apps-release.png`、`compare-map-music-release.png` 和 `*-1080-release.png`。
- focused region comparison evidence：最终 `D:\codex_file_02\安卓开发\design-evidence\launcher-v2\compare-controls-release.png`、`compare-controls-1080-release.png`。底部卡片、字体、图标和 Dock 必须在放大的同图对照中检查，不能只看整屏缩略图。

### 截图归一化

原始截图与归一化副本分别保留；不删除黑边证据，不把放大副本称为原生像素截图。

| 模式 | 原始截图 | 实际内容区域 | 归一化 | 用途 |
| --- | --- | --- | --- | --- |
| 1920×720 | 1920×720 | 整张 | 无 | 实际仪表模拟器布局 |
| 1920×1080 WM 覆盖 | 1920×1080 | `[320,0,1600,720]`，1280×720 | 等比放大为 1920×1080 | 同比例布局对照；不能据此评价原生高分辨率锐度 |
| 1000×600 WM 覆盖 | 1920×720 | `[360,0,1560,720]`，1200×720 | 等比缩为 1000×600 | 窄屏布局、滚动、Dock 检查 |

全屏对照统一宽度 1440，保持各自比例上下排列。原生 Android 没有 CSS 视口；这里的逻辑尺寸为 Android WM/160 dpi 的 dp 尺寸。截图缩放记录在各 `normalized-screenshots/normalization.json`。720 与官网 1080 比例不同，不拉伸强行匹配。

## 五项检查

| 表面 | 观察、实现和边界 |
| --- | --- |
| 字体与排版 | 官网为轻量无衬线，确切字体无法从截图确认；本版使用 Android `sans-serif` / `sans-serif-medium`，不复制官网字体。时钟 26sp、卡片标题 17sp、曲名 21sp；高屏应用名称 19sp。应用名称最多两行，紧凑常用入口一行省略；窄屏已检查长中文名称，不覆盖图标。大字体系统设置与 TalkBack 仍未验收。 |
| 间距与布局 | 沿用参考的薄顶部、壁纸留白、底部横向卡片、常驻 Dock。宽屏外边距 24dp、卡片间隔 14dp、卡片 260dp、Dock 74dp、圆角 18dp；窄屏改为竖向可滚动 300dp 卡片。已检查底部卡片与 Dock 的独立区域，不把滚动裁切误认成隐藏控件。 |
| 色彩与视觉状态 | 日间面板 `#273141`、夜间 `#0c1523`，默认不透明度 72%；白/蓝灰文字与浅蓝选中/播放状态。比官网磨砂效果更接近透明叠色，未实现真实背景模糊。未授权媒体和未接入车控使用禁用状态，不以可用按钮假装支持。自定义壁纸和 45% 透明度下的全部对比度仍需额外验收。 |
| 图片与图标 | 内置 Oia 照片 2560×963，原始 5641×2122，等比缩小；宽屏保留天空、海面和右侧建筑，高屏裁切允许右侧风车部分离开画面。Sidvics / CC BY-SA 4.0。图标来自 Google Material outlined，应用图标从系统读取；没有手绘品牌图形、地图、车辆插画或复制官网素材。 |
| 文案与内容 | 使用独立名称“行境”。未知车辆信息显示 `--`；车辆控制禁用。导航明确写“地图画中画尚未接入，导航将在外部应用打开”。媒体授权、无媒体和 LRC 解绑各有真实状态；测试会话标注“不播放音频”。页面没有把开发请求文案当产品标题。 |

## 有意差异与未实现范围

- 独立品牌、独立许可照片、Material 图标和系统字体，不追求逐像素复制官网。
- 快捷卡片提供本版真实操作，车辆/空调卡片只展示未知状态；官网的空调快捷模式卡改为常用应用卡。没有 CAN、天气、座椅控制或车辆自动化。
- 官网地图截图是地图背景和右侧浮动歌词；本版是音乐卡片加外部导航入口，布局/功能差异显著，不能称为地图画中画已经完成。没有地图 SDK、路线、红绿灯或全局悬浮窗。
- 应用中心保留本机状态条和搜索；分类不包含小八推荐商店。应用启动和图标使用系统公开入口。
- CarPlay、物理副屏/仪表投屏和实车接口未接入。本视觉验收不替代行车安全与兼容性验证。

## 验证与残余风险

最终 APK：`InstrumentAssistant/car-launcher/build/outputs/apk/debug/car-launcher-debug.apk`，版本 0.2.0 / versionCode 2。SHA-256：`69aeb937ae7c664fcde7a613aa693f68e6ba610e4345b3393ba44fbaedf2c213`。

21 项本模块单元测试与 18 项共享核心单元测试通过，构建及 Lint 成功；Lint 为 0 错误、3 警告（固定横屏及两份官方矢量图标长路径）。本轮重新执行的 1920×720 与 1920×1080 各 43 项检查、1000×600 的 5 项窄屏检查通过，三个运行报告均匹配上述 APK 哈希。测试后已恢复 `emulator-5580` 的原始 1920×720 视口与原媒体监听授权。

已重新生成并打开两个宽屏的首页、应用中心、导航入口整屏同图对照及底部卡片/Dock 局部对照；另检查了夜间、设置、6 项常用应用、原创 MediaSession/LRC 和窄屏滚动截图。高屏应用密度已修正，窄屏长名称正常换行，底部编辑/设置不被满载常用应用挤出。导航页与官网仍有明显功能和布局差异，按上节未实现范围记录，不能用于验收地图画中画。

检查覆盖持久化卡片顺序/显隐、分类和搜索、纯壁纸切换、编辑对话框、6 项常用应用、真实音乐按钮触发 MediaSession 回调、LRC 同步和换歌解绑。卡片拖动手势未全面自动验收；系统文件选择器、壁纸导入、第三方导航与具体播放器仍需设备验证。测试恢复桌面配置与媒体监听授权，不修改默认 HOME、不安装小八原 APK、不连接车辆。

保留模拟器既有 `rild` 崩溃事实，不宣称整个系统无错误。没有浏览器控制台：这是实际 APK，不是网页预览；构建、Lint 和仪器测试用于代码/运行证据。

## 交付清单

- 已生成并打开字体调整后的整屏与底部局部同图对照，保留早期修复历史。
- 已确认两个宽屏各 43 项和 5 项窄屏检查匹配同一最终 APK。
- 打包入口 `scripts/package-car-launcher.ps1` 会核对单元测试、Lint、视觉状态、运行哈希及历史更新签名；不覆盖已有交付。调试 APK、原始/归一化截图、报告与素材许可保存于 `delivery/car-launcher-0.2.0`。
- 面向用户的文件为 `交付/车机桌面_0.2.0.apk` 和 `交付/车机桌面_0.2.0.zip`；官网参考截图不随包分发。
