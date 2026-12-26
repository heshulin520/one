# 小八全面静态核对

日期2026-11-28。用户要求扩展反编译能力，全面分析小八并逐项核对功能/接口。
本轮仅分析工具和证据，不修改、构建、安装APK，不连接车辆或操作模拟器。
不执行小八或附属Main，不扩展保护解除/密钥恢复/激活绕过，不发车控写入。

## GitHub 方法落地

最新要求“继续提升反编译能力，去GitHub学习”。报告`反编译提升.md`。
已读JADX1.5.7/Androguard4.1.4/Google smali官方README和Androguard分析源码，
仓库固定commit与SHA快照保存在有效目录的github/；JADX排错wiki仅在线读取。
利用现有JADX JAR所带Google baksmali/dexlib2，不另装未知反编译包。
没有运行下载的源码或原小八业务/原生/授权模块。

工具`enhance-xiaoba-analysis.py/.ps1`、`decompiler-audit/JadxFocused.java`、
`test_xiaoba_enhanced.py`。固定APK/raw/normalized哈希，拒绝覆盖已有目录；
同块Class/string/int/Class[]和lookup追踪，未知写入/外部数组修改使状态失效，
不跨块/方法推断。sget-wide清理双寄存器；Java原名/defpackage别名均匹配。

有效运行`enhanced/20261128-215141-6db0d56d`：
SIMPLE/诊断Java各11类，缺失/额外/重复0，smali11类；
43方法/43CFG、1138块、1500普通边、244保守异常边、解析错误0/缺方法0。
Androguard与Google dexlib2对43方法opcode/字节偏移/指令宽度/寄存器数一致，差异0。
反射40操作中21条member已知、6条owner已知，未知保留null，不是40可用接口；
常量参数调用119处。15新合成测试+31旧回归均通过，PS语法/实际全流程通过。
两模式各仍2占位；SIMPLE源码4错误46警告注释/工具7错误0警告，
诊断源码6错误183警告注释/工具9错误6警告，口径不同且工具含依赖分析。
诊断质量与此前同11类未变，不能宣称Java等价率提高。

首轮`enhanced/20261128-214715-90ecc66d`Java误过滤仅1类，保留但不是完整证据；
已修classfilter并加导出coverage验收后另目录全流程重跑。
新证据进一步解释此前ls2轮询JADX不完整：
`ls2.IIlO(Handler)`诊断Java无错误注释却双重i++/读取位置错误；
DEX byte154仅一次add-int/lit8 v2,v2,1后回跳byte40，
byte192 const-wide/16 200及byte196 postDelayed。
smali核对已回调槽位跳过、索引4/5保持轮询；局部控制流可检查，
不是完整恢复y10/下游接口，不直接移植该Java，不执行采集。
CFG `cfg/ad09c82102c71967.dot`；smali #@是code units，JSON是byte offsets。

本轮没有新ZIP/APK、没改构建安装助手、未操作模拟器/车辆，
原小八/助手0.6.7哈希不变；真实数据、仪表位置及原车警告共存仍未验收。

## 最新投屏与数据补核

用户最新要求重点投屏和数据连接。报告`投屏数据核对.md`、工具`extract-xiaoba-links.py`，
交付`delivery/投屏数据_1128.zip`，16632字节，SHA256
`8423b0e6969eccab54180a7df42c04a5deffe7d8eadbe179944f8bdbbc55fc42`。
8条目、6JSON、CSV16行；manifest及逐文件hash/字节、报告一致性、跨JSON检查通过。
新增11项提取合成测试及旧20项工具测试均通过，不是31项实车功能验证。
本轮未改助手/原APK、未构建安装、未操作模拟器/车机，无后台运行会话。

- 主仪表qk0/aj0/hl0与ad0歌词链不同。Android9主仪表1920x720/0,0/gravity8388659、新增flags16778040、systemUi5894；type默认2037/keep非0为2038/topmost优先2058。ad0歌词默认2038/可选2058、构造flags1320。助手960x360/1440x540，实际可见区/原车警告仍未知。
- DIM路径zt0:DimInteraction.create(Context)/getDimMenuInteraction/getNaviMode；Android9switchNaviMode(int)显示literal3，停止非无条件1。未接助手，未验证数字含义和本车权限，不执行模式写入。用户元信息没有DIM probe，不说明不存在。
- 注册16槽位，25 SDK字段/枚举候选；15/16字段在本车元信息可见（EV电量未匹配，不代表不存在），numeric_id均null。手刹解析未保存，不在16订阅槽位。公共CarImpl备用仅CS11_A4，不套CS11。
- CarSignal提取27候选及单独j0电量分支。u42的get前缀字符串转为CarSignalManager.SignalId_字段，不是调用getter取实时值；SDK字段失败再配置回退。受保护配置未解码，数字ID未知，多车型候选不全启用。
- 油耗只确认vw3/fx3/ek0到qk0.I0/J0/K0/Z刷新，未确认到环抱setGaugeValues。全目录直接调用检索只设置预览；环抱ls2还有6项踏板/转向/扭矩/加速度，在CORNER特定表项启用，不是油耗；其轮询控制流仍有JADX问题。
- **导航旧结论更正**：b6仅ch2四AMAP包发30005/30436，com.geely.map不在白名单；未发request不是本车无数据根因证据。d6接收器对AMAP只处理30005/30435，对非白名单才进入其它协议，不能当唯一高德来源。
- TMC字段distance；小八过滤坏路段，助手整组严格校验，容错不同。小八llIO取首个正数红/绿/greenLastSecond；助手相位/字段缺失回退语义不同。灯组仍缺实车方向匹配。

以上覆盖下方历史“可能缺导航订阅”“ad0为主仪表”等表述。
根`小八全面核对.md`已更正，旧交付ZIP作为快照未覆盖。

## 结果和交付

- 分析目录：`apk-analysis/xiaoba-v3-0-10-25/comprehensive/20261128-204702-36c6dead`。
- 原APK SHA256 `098d0e34df96bc0e8eef5ed402698811cbcc4dce60f860c54e3d323e10b9ffab`；助手0.6.7 SHA256 `42FAEDC5055C2D7179292BDEDFF9D753AAC215E51876E40048AFC012DC528EA2`。打包时重核未变。
- 主恢复DEX 6965类、44390未排除方法定义、299382直接调用、186425字段引用、71598类型引用；指令索引错误0。
- 第二DEX90类/411方法均在保护排除范围，未索引方法体；主DEX另排除41方法。
- 19动态定义和3旧入口；163 API引用类，其中17能在用户诊断元信息中匹配；177处源码资源/字符串候选引用。配置键不要求资源ID，11个资源锚点缺公开ID不证明运行时不存在。
- 结构化6487 Java文件、25占位方法、27个错误/占位文件、60错误注释；工具实际63错误373警告，不同口径不可混用。
- 旧分析6070文件、52占位、49错误/占位文件、23错误注释，使用开始时的快照。
- 新旧失败/重点类并集76个，`fallback-expanded`全输出，missing0、fallback_errors0；只是寄存器文本，不是还原成功率。
- 环抱类`ccx1va8aki6zfepw.OIlI/onDraw`仍未完整生成Java。
- 附属DEX与原APK条目哈希一致，7原生库及39保护配置仅元信息，不完整恢复。
- 20项合成分析/打包测试通过；PS语法检查通过；最终ZIP校验所有文件字节/hash、全部JSON可读、CSV22/163行。校验和不是作者签名。
- 报告`小八全面核对.md`；交付`delivery/小八核对_1128.zip`及同名目录；包不含APK、整包恢复业务源码、原生库或保护配置内容。

## 可重复工具

`scripts/audit-xiaoba.py`和`.ps1`、`query-xiaoba-audit.py`、
`retry-xiaoba-structured.ps1`、`expand-xiaoba-fallback.ps1`、
`package-xiaoba-audit.ps1`、`verify-xiaoba-audit.py`、
`test_xiaoba_audit.py`、`decompiler-audit/JadxFallback.java`、`JadxStructured.java`。
隔离Androguard4.1.4位于`.toolchain/python-re/androguard-audit`，JADX1.5.7/JDK17已有。
固定输入哈希、另起输出、排除保护包；原恢复DEX和已有normalized副本保留。

第一次结构化CLI用了不支持的参数，exit1记录`structured.log.result.json`保留。
改用API/ClassFilter/RESTRUCTURE驱动成功，`structured-retry.result.json` exit0，
但63业务反编译错误仍保留。新版整合wrapper未全程重跑；实际各阶段已分别执行。
`--anchors-only`用于仅重扫资源/配置候选引用；其他后处理模式互斥。
反查导航`IJsonProtocolInterface.registerReceive`得到3个直接引用：
b6.onServiceConnected@120、Stub.onTransact@124、dm0.onServiceConnected@28；
不代表运行时派发已解析。
没有尚在运行的分析会话。

## 后续重点

1. 助手VehicleSensorProbe白名单仅普通车速/IPK/RPM三项；小八nx3有16项以及CarSignal备用路由，不能不区分车型就启用。
2. 油耗常量来自IVirtualSensor，助手仅模型/UI，未采集。最新`日志包/a_01.json (1)`是元信息模式，vehicle_connected/live_signals_read/integration_ready全false。
3. 导航助手只registerReceive；小八30005(type0)/30436(enable1)仅AMAP白名单发送，不含用户com.geely.map；缺真实绑定/消息及多灯方向数据，不能把未发请求当根因。
4. 用户Display1/2是1920x1080/320dpi，小八主仪表hl0是1920x720/TOPSTART/0,0；ad0是歌词链，实际可见区和警告安全区仍未验收。
5. CarLinkInterconnectProvider有调用方校验，不等于Flyme通用数据接口；副驾常亮含车辆写入及车型限制，不移植至本车。

不是全部应用功能已完整还原，没有新的实车成功结论，主题分发授权仍未确认。
本轮无需用户再安装APK或去地下室。
