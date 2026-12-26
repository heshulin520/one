# 网易云音乐接入测试

更新：2026-11-28。

## 最新：Android 9 ARM64 替换实验

用户进一步明确需要 Android 9 ARM64，允许替换 5580；旧 AVD/data 保留，
不操作 5582/5584，不以 Android 11 或 ABI 伪装代替。桌面开发仍暂停。

- 官方 API28/default/arm64-v8a 镜像下载 426760297 字节，SHA1
  `e209114dd0dfc2f4e0d328f5fd7367fec39ee1bd` 与官方一致；原镜像未修改。
- 独立 AVD `OSNPreviewArm64`，先用 5560 测试，旧 AVD/data 未删除或修改。
  标准 Windows 前端拒绝 Intel 宿主上的 ARM64；直接 aarch64 后端配合
  `ANDROID_I_WANT_MY_TCG=yes` 和 `-qemu -machine type=virt` 可启动内核。
  默认 ranchu 报 PCI/hda 错误；virt 的选择有官方 QEMU 源码依据。
- 首轮已实读 Android=9、API=28、ABI=arm64-v8a、uname=aarch64。
  首次数据分区加密后来完成，但 `sys.boot_completed` 空，
  package/activity 服务未就绪；media.c2 HAL 反复在
  libstagefright_codec2_vndk.so 初始化时 SIGSEGV。
  此轮37.3.10/r02已停止；32.1.15/r02同样未完整开机，media.c2崩溃，
  另有hwcomposer初始化问题，观察后也已停止。
- 另下载Google HTTPS的官方32.1.15引擎及API28 ARM64 r01镜像；
  r01归档425671679字节，本地SHA1
  `4de0491612ca12097be7deb76af835ebabadefca`（未比对官方公布hash）。
  引擎独立位于 `.toolchain/emulator-10696886/emulator`，未覆盖原SDK。
  32.1.15/r01可视/音频实验为黑窗口，早期退出原因未确认；
  不把RADAR_PRE_LEAK事件当作已确认崩溃。随后无窗口重试，
  日志明确出现media.c2及audio HAL SIGSEGV。此轮也实读9/28/arm64-v8a/aarch64；
  约5分钟8次限时采样均无完整开机证据，package服务未找到、Zygote stopped。
  最后只对5560发送emu kill并等待正常退出，未强制结束；shutdown.json已记录，
  当前没有本任务的ARM64实验进程运行，网易云未尝试安装。
- 启动脚本 `scripts/start-arm64-emulator.ps1` 已建立，保留软件模拟警告、
  端口占用检查及 5582/5584 禁用门禁；新增Engine/Image选择后语法通过，
  实际进程创建成功不代表开机成功；可视/声音/完整开机尚未验收。
  本轮尚未在 ARM64 安装网易云，不接受协议或登录。
- 原始证据 `apk-analysis/netease-custom-6.2.51/android9-arm64-probe-20261128-225308/`，
  后续 `.toolchain/arm64-runs/20261128-230749/`、`20261128-231545/`、
  `20261128-232040/`。最新只读检查仅5584在线，5580无进程/ADB设备；
  关闭原因未确认，原AVD/data仍保留，不声称旧5580仍在运行。
  待完整启动及原包安装/启动成功后才迁移到5580，不把实验进程当替换成功。

## 最新：5580 安装重试

用户要求在 emulator-5580 安装“6.25”。本地没有此版本，现有定制包实际为
6.2.51 / code6002051，仅 arm64-v8a；已明确说明版本差异后原样重试。
5580 确认为 API28 / x86_64,x86 / 1920x720，`adb install --no-streaming -r`
返回 `INSTALL_FAILED_NO_MATCHING_ABIS`，退出码1；安装后网易云包列表为空。
未强制 ABI、修改/重签 APK、清除数据、升级系统或操作 5582/5584。
日志与结构化结果位于
`apk-analysis/netease-custom-6.2.51/api28-install-20261128-223704/`。
若用户实际指 6.2.5 或其他版本，需取得对应安装包，不把本次失败当作该版本结论。

## 历史记录

- 用户提供两份6.2.51包，包名相同com.netease.cloudmusic.iot，不能同时作为两个独立应用安装。
- OSN提取版110475505字节，SHA256=AF8FA297F671CD3EC14082563EF9B7744187BD1C6E974232FF3AF59D728D5E73；标准ZIP/签名工具失败，API28和API30均解析失败。用户说车机可安装，未独立验证，不据此声称车机版本坏了。
- 小八推荐定制版59423257字节，SHA256=C00CD30B5A90118DC750A063952060AE516464516F0AEFFFA66F832EC600CB52；v1/v2签名通过，ARM64-only，旧API28/x86无转译安装报ABI不匹配。
- 新建NetEaseMusicPreview / emulator-5582，官方Android11/API30 Google APIs x86_64 r16镜像，官方SHA1核验通过，实际libndk_translation.so和ARM64 ABI。定制版原包安装Success，启动Status=ok、COLD、Complete；未修改或重签原APK，未改Windows驱动/功能。
- 实际停在服务条款/隐私政策同意页，未代用户接受。系统媒体会话有SessionTag但state=null/metadata=null，音频播放列表为空。尚无歌曲、封面、歌词或进度联动证据。
- 静态公开媒体接口候选：exported AutomotiveService，MediaBrowser服务；publisher发布标准title/artist/duration/bitmap/URI及android.media.metadata.LYRIC。静态声明不是运行验证；不得执行或复制原业务代码。
- 新增仅androidTest的NetEaseRuntimeProbe（runner mode=netease）及qemu门禁test-netease-emulator.ps1；生产0.5.2接口未变，仍仅TestPlayerBridge，不宣称真实网易云支持。
- 探针已实跑：connection=connected，root=noPermissions，10秒三次采样全部无歌曲/封面/歌词/时钟，controls_sent=false。初次受API30包可见性及外部报告目录隔离影响；补指定网易云queries（无新权限）并改内部files/debug run-as后成功。宿主/test构建和Lint通过，API30默认预览4项通过；交付APK副本未更新，没有正式网易云桥。
- 证据报告apk-analysis/netease-custom-6.2.51/INSTALLATION-RESULT.md，实际截图netease-first-launch.png，空会话media-session-before-consent.txt，提取版API30失败api30-install-output.txt。
- 下一步取得用户接受协议授权或让用户自行接受，进入播放器后实测公共浏览连接、歌曲元数据、时钟、暂停、切歌、封面歌词。登录/CAPTCHA需用户参与。运行成功后再做生产接口/双屏同步和构建回归。
- 旧emulator-5580双屏预览退后台减负，数据和应用保留；无物理车辆连接，真仪表输出仍锁定。
- 最后用标准build-embrace-study.ps1（仅进程内规范PATH）通过40宿主回归、两模块Lint及签名/权限/载荷检查；直调Gradle单测曾因原PATH引号导致测试JVM未启动，包装脚本重跑已解决。主程序音乐桥未变，仅查询可见性变化。
- 用户表示要亲自同意协议并登录，原先看的是OSNPreview:5580，而网易云装在此前无窗口的5582。已正常关闭仅5582再以可见交互窗口重启，未清数据，窗口标题Android Emulator - NetEaseMusicPreview:5582；包仍在，ADB确认LoadingActivity显示。Windows工具检测用户正在操作后停止截图/输入，等待用户确认登录并播放后再测，不采集凭据。

## 后续更新：0.6.0 真实歌曲联动

以上未接入/待协议状态是历史基线。用户随后确认“助手也在新的模拟器测试，网易云不用登入可以直接播放歌曲”。本轮未操作登录、凭据或协议接受。

- emulator-5582 已有真实播放；公开探针root=nm_root，《至少还有你》10秒三采样读到封面/歌词/进度；部分《海屿你》采样无LYRIC字段，不能声称所有歌曲都有歌词。
- 正式增加只读NetEaseBridge，明确指定公开AutomotiveService与包名，回调+1秒状态轮询，连接超时/后台释放；不请求新权限/网络/通知扫描，不发送网易云播放控制。
- 单/双屏新增“连接网易云”，与专用测试播放器互斥，保存页面状态；网易云模式暂停/上下一首禁用，控制音乐仍在网易云。冷启动默认仍为离线演示。
- MediaFrame支持公开LYRIC、title/artwork回退；商业歌曲结尾钳制，只有local-test-*夹具循环。StudyScene支持普通LRC与当前句回退，空字段清旧歌词；同封面歌词回调不重启背景过渡。
- 0.6.0/code10已构建；44宿主回归、2PCM、两模块Lint、签名/权限/载荷检查通过。实际《如果呢》/郑润泽7项单/双屏联动通过，时长257532ms，1500ms等待进度增加1568ms，私有Display2；截图8张已导出，单屏歌词/副屏歌词/双屏封面已目视核对。
- 初次即时歌词检查失败（该首LYRIC空）；增加实际非空数据等待后通过。首次导出截图Android11外部目录Permission denied，改内部files与debug run-as原始二进制流，最终完整脚本通过。不改系统存储权限。
- 报告InstrumentAssistant/embrace-study/build/netease-linkage.json，截图build/netease-screenshots；脚本test-netease-emulator.ps1 -Serial emulator-5582 -Linkage。服务探针报告不代替助手验收。
- 新交付环抱仪表助手_0.6.0_网易云联动测试.apk，SHA256=c274bae00149e7e8c58c3406fc6dcc0d94d45ecbdcd3e1fc69d260b79e7107e5；0.5.2保留。原网易云APK不修改/重签/清数据；提取版仍未安装成功。
- 车速96/RPM3400仍是演示；无车辆/真实导航接入，OSN仪表输出仍锁定。普通模拟器成功不代表实车适配。
- 0.6.0旧API28/emulator-5580也顺序通过测试播放器6项与私有双屏11项；蓝/橙取色ff3cadec/ffec8f3c，私有屏18释放重建19。新网易云7+旧音乐6+旧双屏11合计24项本轮运行验收，未重跑单屏4项，不宣称28项。
