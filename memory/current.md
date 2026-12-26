# 当前目标

> 2026-12-26 同步备注（未改动以下原文）：本文件为实车约束、已落地决定与待办的权威基线，内容停更于 2026-11-29；当前代码与交付版本以仓库根目录 `同步说明-2026-12-26.md` 的 `205 / 0.6.195-translucent-traffic-pill` 为准。

更新日期：2026-11-29。

## 最新状态覆盖

以下为本轮最终状态，旧版本段落仅作历史记录，不能用于判断当前实车已连接。

- 独立 DIM 投屏 0.6.14（2026-11-29）：APK `D:\codex_file_02\安卓开发\仪表助手_0.6.14.apk`，版本 `0.6.14-dim`/code24，SHA256 `61EDC26C80FB71FD999C186B2C8335749A81653DF92D1DF756C47BC45832EB6A`。应用启动即创建并预热 `DimInteraction`，等待 OEM `onConnected` 后才执行 presentation switch、导航源激活和 `switchNaviMode(3)`；连接失败 1.5 秒重连，激活完成前不显示 Presentation。补 Android 9 `DIMProtocolManager.setNaviMode(4)` + `sendMessageToDIM(2,8,17,[1])` 兼容回归。257 项宿主测试 0 失败、APK v2 签名/zipalign/包信息通过；模拟器不冒充真实 OEM 成功，仍须冷启动且不打开小八的实车验收。
- 0.6.12实车截图复核（2026-11-29，附件`codex-clipboard-d4632c93-5ce5-4f94-a024-1940c9d260a3.jpg`）：合并导航卡已在1024×274物理仪表上实际可见，位于原车温度/P/时间下方，未直接盖住这些状态，左侧等待导航引导、右侧红绿灯`--`同时存在于一张卡；车速0、转速约800、瞬时油耗0.0、平均油耗8.7、续航521及网易云封面/歌名/歌词同帧可见。由此确认整卡样式、物理投屏、媒体与部分车辆数值可同时绘制，推翻“合并卡完全没有实车显示证据”的旧表述。但截图没有当前30407或灯色，不能证明导航数据已在投屏中显示；原车全部警告安全区仍未确认。结合报告，画面应对应`reference_data_requested=true`但实时导航尚未到达的早期投屏，而会话后最新投屏未勾选只读数据。下一步仍须在同一次15秒投屏内保持原车导航活跃并勾选只读数据。
- 0.6.12实车报告复核（2026-11-29）：用户回传`Downloads/assistant-session.json (2)/(3)`，同报告号`594bb653-6989-4dfb-8baa-38249a0ff877`、同30.002秒核心会话，不是两次独立测试；文件(3)额外含会话停止后57/72秒两次最新投屏，文件(2)保留更早两条，二者应按同一环形历史合并理解。主导航经UID校验73条，实际解析80189灯30次、30201配对30次、30407引导8次、30435路况5次；最新30407为RIGHT/图标3/距下一转向126米/道路名存在/carDirection266，最新红灯29秒/direction4。红灯尾段连续34→29，证明当前回调有刷新，但源时间戳、灯向与转向对应仍无证据。车辆10槽中8槽有回调，车速/IPK均0、RPM末次728、瞬时油耗0、平均油耗8.7、油量99%、续航520；挡位/点火只有getter缓存无回调，速度单位/源新鲜度未验证。12条投屏历史中10条请求只读数据但发生在本次实时数据之前，均0灯/0引导/0路况；会话后两次最新投屏都未勾选只读数据，因此没有获得30407/灯色，最后一条仅测得1920×720和封面/歌词。`ParkedProjectionActivity`只读复选框默认未勾选，这是本次未接数据的直接原因。所有12条`normal_instrument_output_verified=false`，真实合并卡显示、物理位置和警告共存仍待一次勾选后的停车投屏与完整照片验收。该证据更正“真实30407未出现”，但不等于投屏显示已解决。详见`memory/topics/navigation-guide-1129.md`。

- 最新导航合并卡（2026-11-29）：交付仪表 `0.6.12-guide/code22`，APK SHA256 `0bbd793441609b82395eacbe46231b5bf029d31b1f7658c71042a9fc8ecf3115`。公开导航30407增加转向/距离/路名解析，停车与统一主页使用同一张转向+红绿灯卡，默认1920×720主题坐标X550/Y34/820×90；投屏页提供X/Y滑动、四向20单位微调、恢复默认和自动保存，整卡移动不改变窗口/表盘、不自动投屏、不延长15秒。5秒引导/3秒灯色独立过期，不猜方向对应、不推算距离；道路名称不导出。主页新增“投屏仪表（停车测试）”入口，预览也使用78%避让虚化布局，保留0.6.11取色/柔边/active修复。251宿主、97 API28运行检查同最终hash通过，Lint0错误3警告；原生模糊细节、存储坐标、独立有效期和整卡移动有测试，左右转合成截图与主页截图已查看。最终兼容性组因5584退出中断，原因未确认；只重启自有OSNCompatibility28后4项补跑通过，未把中断计成功、未操作5560等其它设备或共享ADB服务。交付`delivery/navigation-guide-0.6.12/`及`delivery/仪表助手_0.6.12.zip`，6文件ZIP非空/JSON/APK哈希和同0.6.11签名已核验。检查0.2.4/旧交付/原小八hash均未变。真实30407、稳定读秒、速度单位、卡片物理位置/原车警告共存仍未验收，不能把合并卡当作实车连接已解决。详见`memory/topics/navigation-guide-1129.md`。
- 最新照片/三报告修复（2026-11-29）：交付仪表 `0.6.11-fit/code21`，APK SHA256 `c0cf2fe63978200dc285e5f41e68282e0aa31d174853dc88013060835f795b70`；检查仍为未改动的0.2.4/code7。默认新增避让封面/歌词，标准透明1920×720窗口内内容78%缩放并下移，约1498×562/X211/Y108；不提窗口层级、不写DIM、不自动恢复。复用恢复64像素虚化/取色，宿主缓存256×128暗化椭圆柔边背景，换歌渐变，缺封面清旧背景，清晰前景封面保留。修复`active`大小写过滤（解析与支持状态监听都修复，只做完整词忽略大小写，不接受inactive）。检查清单单列历史投屏回调，不误当主导航会话实时值。225宿主、Lint0错误3既有警告、79 API28运行检查在自有5584全部通过；实际蓝橙/歌词/缺图叠层截图已查看，宿主细节虚化测试通过。交付`delivery/joint-check-0.6.11-0.2.4/`、`delivery/联合测试_仪表0.6.11_检查0.2.4.zip`，签名同旧版、ZIP非空/JSON/APK哈希回读通过。检查56宿主/9运行证据为同哈希旧版复用，不是本轮重测；原小八hash未变，未操作5580/5582/5560或实车。
- 最新实车证据更正，覆盖下方首条“车辆未接/CAR_SPEED未授予吻合/固件未取得”旧推断：`Downloads/assistant-session.json (1)`为最终主题记录，两份助手报告同报告号，主模式1仅导航。车辆回调嵌在主题`reference_vehicle_report`，支持为小写active，速度/IPK=0、RPM约711.5–748.5（末次713）、瞬时油耗0/油量100/续航522有回调；平均油耗无有效值，挡位/点火只有getter缓存。真实回调已到达，旧版大小写错误导致显示未连接；不能归因于通用CAR_SPEED权限。固件Build.DISPLAY/ID已取得`23.01.10.30531.60351`，incremental6，序列号未取得。主导航73条经UID校验消息/3次读秒更新，后来主题窗口没有当前路口更新；不重播历史红1。Display2标准2037/1920×720及实际网易云音乐/封面/歌词成立，精确物理映射、78%避让效果、原车警告共存、单位和新版实车读数仍待复测。既有报告足够本次修复，检查助手不用重复采集；用户只需停车验证新版、两张换色照片及新助手JSON。详见`memory/topics/fit-background-1129.md`。

- 实车照片复核（2026-11-29，附件 `062955b151fb4b52886bc0e90dc5c20b`）：1024×274 物理仪表上已呈现完整主题——原车底图（19℃、P 挡、01:20、续航 522 km、总里程 43998 km、油量、水温 C、舒适）保留，助手以 `PixelFormat.TRANSLUCENT` 的 Presentation 叠加歌词卡（小半·陈粒、封面、2:10/4:57 进度）与双侧表盘状态。文案与 `classes5.dex`、`StudyScene.java` 双向核对一致（`车速未连接`／`转速未连接`／`无新路口数据·不推算读秒`），确认为本应用所绘。结论：投屏与媒体链路已通；车辆数据仍未接（speedAvailable=false，与只读检查页 `CAR_SPEED` 未授予吻合）。522 km、43998 km 等数值来自原车底图，**不得**当作数据打通证据。完整 `ro.build.display.id` 与序列号仍未取得；照片中无版本号，安装的具体构建待确认。
- 小八桌面 APK 完整性核查（2026-11-29）：`小八桌面\xiaoba-launcher-v3.0-10-25.apk` 76,090,781 字节、2569 条目逐条解压零错误、v1 签名（META-INF/XIAOBALA.RSA）、`com.xiaoba.launcher` 3.0.0(300099)、minSdk24/targetSdk31、仅 arm64-v8a，理论上可装 Android 9。车机报“解析软件包时出现问题”应属传输截断或下到网页壳，非包体缺陷；待连车用 `adb install -r` 取准确失败码。

- 最新集中实车取证优化（2026-11-29，独立于桌面/网易云任务）：交付仪表0.6.10-evidence/code20、检查0.2.4-evidence/code7，签名与旧版一致。修复重新打开联调页空报告覆盖上次联合检查；合并新投屏记录、保留提前停止时已完成的元信息，新增随机报告号/固件/安装版本、十信号槽位及缺项清单、最近8轮会话归档。补采12项CarSignal/DIM公开元信息和6个目标常量名称/类型，不读值、不初始化；导航增加已知com.geely.map导出组件的公开getServiceInfo回退，仍查导出/启用/权限/UID，不发送请求。215仪表+56检查宿主通过，Lint0错误（仪表3警告/检查0）；最终同哈希在自有OSNCompatibility28/5584/API28通过74仪表+9检查运行检查，含实际SAF读回，未操作5580/5582/5560或车辆。交付`delivery/joint-check-0.6.10-0.2.4/`、`delivery/联合测试_仪表0.6.10_检查0.2.4.zip`，ZIP15文件逐项非空/JSON及APK hash回读通过，原小八hash不变。真实位置/警告共存/车速RPM/红绿灯仍未验收；CarSignal实时备用路径、DIM写入、LightSDK源未实现，没有自动上传服务器。待用户停车按`测试说明.md`回传两JSON和完整仪表/设置照片。完整记录见`memory/topics/evidence-check-1129.md`；本条覆盖下方“本轮未改APK”等历史结论。
- 仪表接口最新复核（2026-11-29，与桌面/网易云任务独立）：基线0.6.9-recovery/code19，24类/98方法指令双解析一致；liblight.so八项公开JNI表与JNI_OnLoad中RegisterNatives静态调用序列对应，未运行或初始化SDK。96分析工具回归、209当前源码宿主强制重跑通过，Lint0错误2既有警告。未改功能/生成新APK/操作模拟器或车辆；仍缺CarSignal、DIM及广播/LightSDK来源，实际数据和原车警告共存未验收。月卡仅用于解释合法运行对照价值，未使用或保存卡密。报告`深度复核.md`、包`delivery/深度复核_1129.zip`，详见`memory/topics/xiaoba-recheck-1129.md`；不要将旧0.6.8“无恢复”套用当前版本。
- 最新Android9/ARM64替换5580尚未完成可用验收。官方r02镜像hash已核验；5560首轮实读9/28/arm64-v8a/aarch64，加密完成但boot/package未就绪。37.3.10/r02及32.1.15/r02均media.c2 SIGSEGV，已停止。独立32.1.15/r01可视黑屏早期退出原因未确认；无窗口复测也实读正确架构，但约5分钟8次采样无boot完成、package未找到、Zygote stopped，并有media.c2/audio HAL SIGSEGV。5560正常emu kill退出，无需强停，当前无ARM64实验进程。启动脚本Engine/Image版语法通过，不等于系统可用；原网易云hash不变、未安装，5580未替换。最新只读检查5580无进程/ADB设备，原AVD/data保留，不动5582/5584。证据和后续见`memory/topics/netease-integration.md`；桌面开发仍暂停。
- 本桌面聊天目标已由用户暂停，转为要求在5580安装“6.25”网易云。本地实际只有6.2.51定制包，重核ARM64-only及原hash后原样安装再次报`INSTALL_FAILED_NO_MATCHING_ABIS`，5580/API28/x86包列表为空；未操作5582/5584、改系统或强装。证据`apk-analysis/netease-custom-6.2.51/api28-install-20261128-223704/`，版本差异已说明。
- 桌面暂停点：0.3.0缓存毛玻璃及实际Insets处理，38桌面单测/构建成功；强化1000x600检查5项通过。最新APK SHA256 `3e7c01c60f4e5a2d31b911b1588a144c75f6882c10071003928fc98a30bd0ec5`。随后720宽屏instrumentation报Process crashed，尚未排查；1080复跑未执行，0.3.0未打包，视觉/操作说明部分仍为0.2.0，不能复用旧通过结论。5580已是1920x720。详细后续见`memory/topics/decompiler-validation.md`。
- 最新“继续提升反编译能力，去GitHub学习”：实际读取JADX1.5.7/Androguard4.1.4/Google smali官方README、Androguard分析源码和JADX排错wiki，保存仓库commit与文档hash，未执行下载源码。新增`enhance-xiaoba-analysis.py/.ps1`、`decompiler-audit/JadxFocused.java`和15项合成测试；旧31项回归也通过。有效目录`enhanced/20261128-215141-6db0d56d`，SIMPLE/诊断各11类、smali11类、43方法/43CFG、1138块/1500普通边/244保守异常边，Androguard/dexlib2的opcode/字节偏移/宽度/寄存器43方法一致、差异0。反射40操作中21条成员已知、6条owner已知，其余null；仅同块推断，不是40接口打通。首轮`214715-90ecc66d`Java误过滤仅1类，证据保留不可当完整结果；已修raw/defpackage匹配并加缺失/重复/额外类验收。两模式各仍有环抱2占位，未提升可证明Java等价率。新实证ls2.IIlO诊断Java无错误注释但错误双递增，DEX仅byte154一次加1/回跳40，byte192常量200ms，不能直接移植Java；不代表采集已执行。报告`反编译提升.md`。本轮无APK修改/构建/安装、无模拟器/车辆操作、原APK/0.6.7哈希不变，真实投屏/数据/警告共存仍未验收。
- 最新“重点检查投屏和数据连接，把小八的数据挖出来”：交付 `delivery/投屏数据_1128.zip`（16632字节，8文件，SHA256 `8423b0e6969eccab54180a7df42c04a5deffe7d8eadbe179944f8bdbbc55fc42`）及根 `投屏数据核对.md`；16项有序传感器槽位、25常量候选、27项CarSignal候选及独立j0电量分支，15/16字段能在本车元信息匹配，所有数字ID仍未读取。新增11项/原20项合成工具测试通过，ZIP回读hash/JSON/CSV16行与跨清单检查通过。本轮未改/构建/安装APK、未操作模拟器/车辆。
- 主仪表实际是qk0/aj0/hl0的Presentation：1920x720、0/0、TOP/START、新增flags16778040、systemUi5894；Android9默认2037，keepMode非0为2038，topmost优先2058。ad0是另一条歌词窗口（2038/可选2058），不能混用。助手窗口960x360/1440x540；DIM.create/getDimMenuInteraction/getNaviMode及switchNaviMode(3)链未接；3含义、权限和恢复未验证，不执行写入。
- 导航结论更正，覆盖下方旧表述：b6仅在ch2的4个AMAP白名单包发送30005/30436，**com.geely.map不在白名单**，不能把助手requests_sent0当本车缺读秒根因。d6接收器对AMAP只进30005/30435，其余非白名单包才能进列出的读秒等分支；小八还有其它来源，不把d6当唯一链。TMC实际字段distance，不是length；秒数辅助函数按首个正数红/绿/greenLastSecond取值，与助手相位/缺字段回退有差异。
- 油耗到绘制边界更正：已证实vw3/fx3/ek0至qk0.I0/J0/K0/Z刷新，**未证实进入环抱setGaugeValues**；全源码直接调用仅找到设置预览。环抱另有ls2的踏板/转向/前后扭矩/横纵加速度6候选，特定CORNER启用，不是油耗。ls2轮询反编译控制流未完整恢复。上述静态证据不等于车辆数据已通或实车警告共存已验收。
- 最新要求“增加反编译能力，更全面地反编译小八，再逐项核对功能和接口”：完成离线指令索引、第二套JADX API结构化导出、失败类FALLBACK、附属DEX及Manifest/配置/原生库元信息清点。分析 `apk-analysis/xiaoba-v3-0-10-25/comprehensive/20261128-204702-36c6dead`；主恢复DEX 6965类/44390未排除方法/299382直接invoke，指令错误0；19动态+3旧入口、163 API引用类，其中17与实车元信息匹配，177源码入口候选引用。不是整包逐行等价审计。
- 新导出6487 Java文件仍有25占位，JADX记录63错误373警告；环抱OIlI/onDraw仍未完整Java化。76个失败/重点类指令稿均有输出且缺失0，不表示还原成功率。首次CLI参数失败记录保留，API驱动已成功执行；新版整合wrapper未从头复跑。20项合成工具测试通过，ZIP逐文件字节/hash、全部JSON、22/163行CSV验证通过。交付 `delivery/小八核对_1128.zip` / 根 `小八全面核对.md`；不含APK或整包恢复业务源码。
- 本轮未改/构建/安装助手、未操作模拟器/车机、未执行小八或附属辅助程序、未扩展保护解除或授权绕过，原包与助手0.6.7哈希未变。再次确认助手仅订阅普通车速/IPK/RPM三项，小八有16项及CarSignal备用路径；IVirtualSensor油耗未接；导航未发送30005/30436。真实车辆数据/导航/可见区/原车警告共存仍未验收。详见 `memory/topics/xiaoba-comprehensive-audit.md`。
- 最新用户要求“测试并对比小八助手以及提供的车辆信息”：同哈希0.6.7在自有OSNCompatibility28 / 5584 / API28新复跑60项统一/接口/停车检查，加内部本地音乐6、双屏11、单屏4，共81项运行通过。新增21项只覆盖内部预览和原创合成音乐，不代表统一主题页车机网易云已接通。仪表163+播放器2项宿主强制重跑通过，失败/错误/跳过0；首次构建输出路径异常造成重叠/JAR占用，单worker重试成功。原APK与交付ZIP未改；已验证名称并关闭5584，用户5580/5582未动。
- 三方报告与新截图/JSON/XML留存 `delivery/测试对照_0.6.7/测试对照.md`。小八原APK未执行，不是运行并排对比：小八全幅1920×720与助手960/1440窗口不同；当前导航requests_sent=0而小八发30005/30436；多方向80194未完整适配；RPM状态过滤/转换未完整移植，真实车辆回调及警告共存未验证。
- 本轮补核油耗路径：`a70.java:2636`从IVirtualSensor取常量，nx3的瞬时/平均/单次点火平均三字段对应最新a_01.targeted_api_probes.IVirtualSensor可见，但field_values_read=false。助手油耗UI已有、订阅未实现，不能把ISensor内无同名常量误判成本车无油耗，也不能把通用ICarFunction getters认作已验证油耗来源。
- 用户指出场景与仪表是一个需求，不要两个安装包。已统一为仪表助手 0.6.7-unified / code17，包名和签名继续 dev.instrument.embracestudy，SceneAssistantActivity 为唯一 launcher；旧 StudyActivity 仅内部模拟器演示。场景目录只是共享源码，不再单独交付当前应用。真实车辆 / 导航 / 投屏验收状态没有因此改变。
- 统一版 163 项宿主测试通过（原139 + 场景20 + 整合4），Lint 0 错误2提示；17 项 Android9 整合和原43项接口 / 停车回归全部通过，共60项，包含唯一入口、同包导航和旧预览保留，实际从安装的 code16 覆盖升级成功。最终 SHA256 `42FAEDC5055C2D7179292BDEDFF9D753AAC215E51876E40048AFC012DC528EA2`。已交付 `delivery/unified-0.6.7/仪表助手_0.6.7.apk` 及 `delivery/仪表助手_0.6.7.zip`；旧0.6.6和独立场景0.1.0原包哈希未改。
- 仪表 0.6.6 交付未改，SHA256 `F70673D304A8006BDE98247EE33AFACFFE6D5F18E391176079151DA575AED6B2`；本轮在自有 OSNCompatibility28 / 5584 / API28 复跑 43 项运行检查通过。新版已有公共车辆回调到参考主题、被动导航 AIDL 和手动停车完整主题输出，但未获得实际车辆成功证据。
- 最新日志 `日志包/a_01.json (1)` 为元信息模式，vehicle_connected/live_signals_read/integration_ready 全 false。能发现 ECARX 公开类和 com.geely.map 100.304.003 导出的 JsonProtocolService，不代表已订阅或拥有运行权限；b_01 仍是旧 600×140 定位卡记录。
- 新独立 `:scene-assistant` / dev.instrument.sceneassistant / 0.1.0-scene-study 已交付 `delivery/scene-assistant-0.1.0/场景助手_0.1.0.apk` 和 `delivery/场景助手_0.1.0.zip`，20 项宿主 / 12 项 Android9 运行通过，Lint 0 错误 2 提示，SHA256 `FDBF5CA88CA63F51867A7623E616F112D469472D7B0BD027A3D3E1C9236AB0DF`。
- 场景版直接复用恢复环抱主题，追踪 19 动态 + 3 旧布局入口；仅部分移植计划任务语义为 5 类前台合成事件和 4 类本页预览动作，未复刻全部业务。恢复配置不自动启用，退后台/停止/人工切主题取消队列；实车不启用演练，规则不能调用物理投屏。
- 真实车速/RPM/油耗/红绿灯、实车完整主题对齐及原车警告共存仍未验证。不得把小八静态参考、模拟器通过或新模块称为实车问题已解决。主题分发授权仍未确认。
- 本轮只使用自有 5584，未操作用户 5580/5582。签名、API28、两权限白名单和原仪表交付哈希已检查；场景打包 aapt 使用验证目标与哈希的英文 junction，绕过工具中文路径缺陷，不绕过车机权限。

最新桌面目标与自编反编译验证进展见 `memory/topics/decompiler-validation.md`；
12 方法/151 断言的受限实验已复跑通过，不是小八还原率。仅 Android 9 为后续验收目标。

## 用户确认

- 为23款领克03 / LYNK OS N开发独立仪表助手，希望更换主题并显示同步歌词，功能参考小八桌面。
- 用户同意实现、安装构建环境和配置模拟器。
- 用户提供版本与工程信息照片：LYNK OS N 2.0.0，界面版本标识76678541；AP 23.01.10.30531.60351，VP 20.24.10.00000.60316，Qcom 20.26.10.24231.01600，ProjectCode DHU613L。这些是厂商版本/项目标识，不等于Android版本或完整build fingerprint；ADB开放状态、仪表Display和窗口权限仍未知。只记录适配相关字段，不转录VIN、SN或TCAM通信标识。见memory/topics/vehicle-firmware.md。
- 用户要求电脑端近似车机预览，不刷入/完整模拟 OS N 固件；早期苹果/B站参考后转向小八静态恢复，不接苹果协议。
- 最新参考为 `codex-clipboard-4d9b5b98-0471-48af-b3b3-6cd552c171c0.png` 的最后一个主题，当前识别目标为“环抱 / EMBRACE”。用户明确优先反编译提取原绘制效果，不要继续从零制作或重画早期红色双圆表。
- 用户已重启电脑，要求接播放器、固定指示位置、补齐右弧、中文及中控/仪表双屏。不把小八已验证的场景助手/投屏直接当本APK兼容结论。
- 最新明确：胶囊是“导航路况胶囊”；歌曲进度条在所有主题状态常驻；统一固定内收、不要标准布局。只显示进度，不做触摸跳播。

## 已落地的决定

- 源码：`D:\codex_file_02\安卓开发\InstrumentAssistant`；原有`:app`与桌面预览保留，不当作最新目标成品。新增`:embrace-study`独立测试APK，接入恢复出的环抱组件；不引入原授权服务、业务整包或加载器。
- 先做中控离线预览、LRC 和只读 MediaSession，实车适配保持独立且未实现。
- 不刷固件、不 root、不更改 USB 或车辆设置、不替换服务、不主动抢屏。
- 演示禁止物理仪表输出；旧`:app`无有效车辆数据时显示 `--`，不冒充真实车速。
- 真实输出必须通过固件、实时数据、停车及关键安全信号保留门禁；本版无适配器，输出锁定。
- 独立构建环境位于 `.toolchain`；使用同级英文目录链接避免 Windows Java 中文路径问题，不移动源码或改变全局 Java。
- 旧`:app`及`desktop-preview/`保留，不是当前环抱验收对象；浏览器只监听localhost，无车辆接口。
- 当前环抱固定96 km/h / 3400 RPM且标识演示；只有模拟器私有VirtualDisplay/Presentation，无物理屏选择/车信号接口。0.5.2锁定INSET，不读旧标准布局状态，移除切换按钮。

## 已验证事实

- 旧`:app`核心18项、桌面19项及构建签名通过；旧原生11项未验收，不能代替环抱证据。
- 静态恢复32,970方法体，目标View87方法已索引；`theme-recovery/`保留原View/17伴随类/证据，JADX/CFR诊断仍在，不是整包工程。原APK未修改/执行/安装/接车，不调用授权服务器或保存密钥。
- `theme-recovery/isolated-embrace/`隔离弧表／背景／8个原中央函数与普通LRC；Java/API34与D8、12项JVM、24组模糊像素对比、7项抽取通过。
- 用户重启后WHPX10.0.19045加速可用、HypervisorPresent=True。官方Emulator37.3.10/API28 x86_64、AVD OSNPreview1920×720/160dpi/4核4GB、serial emulator-5580，qemu=1；已实际安装运行环抱。开启音频用`start-emulator.ps1 -Visible -Audio`，默认仍静音。镜像有rild崩溃噪声/初启掉帧，不声称全面稳定或OSN固件兼容。
- 新增`:test-player`专用同签名播放器，AudioTrack真实播放两段原创30秒循环纯音乐“蓝色地平线/琥珀黄昏”，蓝橙程序封面及原创普通LRC文字。MediaSession实时时钟/暂停/seek/封面通过signature绑定桥传入助手；不申请通知监听、不扫媒体库、不联网，不是商业歌曲或字级卡拉OK。
- 环抱仅请求`dev.instrument.testplayer.ACCESS_SESSION`，无原业务/加载器/本地库/车辆输出。蓝#3CADEC/橙#EC8F3C；2600ms渐显和中央280ms切换保留，宿主关闭扫表位移。恢复参考仍保留STANDARD原缺口/扫表，当前宿主只用无缺口INSET。
- 歌名单行省略，换封面/歌词不改指示位置。缺封面清旧图转中性色，断连回离线演示；离线切换不停止播放器，暂停音乐/播放器停止可停音。
- 进度条是宿主新增，y608、内收宽400；0.5.2封面/歌词常驻，不做触摸跳播。导航胶囊位于y631..710，不压歌词和进度条；人耳听音未确认。
- 构建报告`embrace-study/build/study-verification.json`只反映构建阶段；实际跨应用报告`build/music-emulator-verification.json`及截图`build/music-emulator-screenshots/`。原APK SHA256仍为098d0e34df96bc0e8eef5ed402698811cbcc4dce60f860c54e3d323e10b9ffab，未安装或执行。
- 0.4.0新增私有1920×720/160dpi副屏Surface输出；无物理屏/OEM权限/overlay_display_devices修改；结构/场景助手静态对照见DUAL-DISPLAY.md。开机恢复、场景规则及车控未实现。
- 0.5.2（code9）40宿主/2PCM/两模块Lint及签名通过；模拟器4+6+11顺序通过（21项），副屏15释放重建16。实际封面播放条、读秒/胶囊主副屏截图已查看，无遮挡；固定内收、无切换按钮。APK SHA256=dd06ca8b29a59b56b8c81e727b888034c3b1b686b306db26b1ec74b80fb3dcea。历史基线见日记。
- 0.6.0（code10）新增网易云公开MediaBrowser只读桥，单/双屏“连接网易云”，不加权限或发送网易云播放控制。44宿主/2PCM/Lint/签名通过；API30/emulator-5582《如果呢》/郑润泽7项真实歌曲联动通过，普通LRC/封面/进度/重连/私有Display2双屏已验收。8张截图已导出并查看单屏歌词、副屏歌词、双屏封面；报告build/netease-linkage.json。新交付环抱仪表助手_0.6.0_网易云联动测试.apk，SHA256=c274bae00149e7e8c58c3406fc6dcc0d94d45ecbdcd3e1fc69d260b79e7107e5，保留0.5.2；不代表实车兼容。
- 同版旧API28/emulator-5580测试播放器6项与双屏11项顺序通过；固定指示/封面取色/进度/读秒胶囊/释放重建均正常，私有屏18到19。本轮新网易云7+旧音乐6+旧双屏11=24项，不含未重跑的单屏4项。
- 读秒默认灰灯/--秒，显式红30/绿25/黄5演示；共享uptime起点，暂停/seek/重播不重置，均标模拟，无导航来源。详见TRAFFIC-LIGHTS.md。
- 路况胶囊隔离移植hstd36gao2ezv6d/xm0/jb3/pn2的胶囊分段/色值/白箭头公式，不加载原类。默认无数据隐藏；显式固定原预览30%已走/14.7km剩余，持续标非真实导航。不可变快照共享双屏，坏数组无数据。tx7t7i4qciun7yl8kqd9实际区间测速，不是本功能；已纠正早期归类。详见NAVIGATION-CAPSULE.md。

## 本会话环境（勿重复排查）

- 若沙箱Java user.home=C:\：设ANDROID_USER_HOME=<workspace>\.android-home、JAVA_TOOL_OPTIONS=-Duser.home=C:\Users\heshulin，并传-PstudyPython=C:/Users/heshulin/.cache/codex-runtimes/codex-primary-runtime/dependencies/python/python.exe；签名已复制、Robolectric框架已缓存。本轮正常环境直接构建成功。
- `adb exec-out screencap -p >`经PowerShell会损坏PNG，改用`shell screencap -p /sdcard/x.png`+`pull`。并发会话与沙箱写入的mtime混在一起，判断新旧要看内容而非只靠时间戳。
- 保留并发会话的双屏/进度条。ADB验收必须顺序，force-stop会中断其它instrumentation。

## 外部参考与假设

- 小八官方文档宣称支持23款03 OS N及仪表自绘/歌词；这不证明本项目或用户固件已兼容。
- 小八手册`doc.xbcars.cn/05-核心功能/02-仪表盘`列五Carplay样式/封面歌词高德；`app.xbcars.cn/v3`称CarPlay Ultra。名称有依据，不是Apple授权或本项目兼容证明。
- LynkCo-DiPlay 有特定23款03 Android 9设备记录；用户实际 OTA 仍待确认，不固定仪表 Display ID。

## 待办

- 两份网易云6.2.51：110475505字节OSN提取版在API28/API30均解析失败，用户说车机能装（未独立验证）；59423257字节定制版签名通过、ARM64-only，已在NetEaseMusicPreview/emulator-5582实际播放并接入0.6.0助手。旧noPermissions/空数据为历史基线；部分歌曲LYRIC空，不能保证每首有歌词。用户自行操作新模拟器，本轮未登录或代接受协议。原APK/旧AVD保留，未接实车；下一步仍需OSN固件与仪表权限实测。详情见`memory/topics/netease-integration.md`和`apk-analysis/netease-custom-6.2.51/INSTALLATION-RESULT.md`。
- 包有Lucide/Feather及msedge-tts许可声明，不据此认定盗用；主题原始作者和授权仍未确认。分析图仅在分析目录，不嵌入助手。

- 原APK静态参数对照在`theme-recovery/comparison/`；不是原APK运行截图，无完整等价百分比。旧CARPLAY预览与旧HORIZON报告不覆盖最新环抱。
- 实车需系统信息及诊断授权；真实数据、权限、警告灯共存及恢复验证前不输出。
- 实车取证脚本已备好：`scripts/collect-device-info.ps1 -Serial <串号>`（只读；支持 -Pull 拉APK、-Screenshots），输出`device-dumps\`，待ADB授权后在停车状态执行。
- 高德/车机导航取数、路线标识/有效期、方向及断连清空仍未实现；胶囊和读秒只演示，不能用于道路导航。
