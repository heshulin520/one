# 用户车机版本照片

## 2026-11-29 报告覆盖

以下优先于后文历史“尚缺”与旧版本段落：用户下载目录三份有效 JSON 已确认安卓 9/API28、QUALCOMM CS11，Build.DISPLAY/ID=`23.01.10.30531.60351`、incremental=`6`。主助手 0.6.10/code20、检查 0.2.4/code7。Display2 的标准 Presentation2037、1920×720 主题及网易云歌曲/封面/歌词有记录和照片；不是警告共存或准确位置验收。

ECARX 支持状态为小写 `active`，真实回调已到达，速度/IPK=0、RPM约711.5–748.5。旧助手的大小写过滤错误不能解释为通用 CAR_SPEED 权限拒绝导致全部接口不可用。单位未校准、挡位/点火仅缓存、平均油耗无有效回调。原车导航主窗口已收到73条经UID校验的消息、3次读秒更新；后来主题窗口无当前路口更新，不能重播旧读秒。详见 `delivery/joint-check-0.6.11-0.2.4/报告分析.md`。未取得序列号，未连接实车ADB。

来源：用户在当前会话提供的系统升级页面和工程信息页面照片。

## 可用于适配的已见字段

- 系统：LYNK OS N 2.0.0。
- 系统界面版本标识：76678541。
- AP Version：23.01.10.30531.60351。
- VP Version：20.24.10.00000.60316。
- Qcom Version：20.26.10.24231.01600。
- ProjectCode：DHU613L。
- 工程菜单可见“安装鉴权设置”“AdaptApi Debug Mode”“应用信息”“查看版本信息”等入口。

这些字段可作为实车适配的固件分支线索；不能据此推断Android API级别、
仪表Display ID、可用窗口类型、签名权限或ADB是否开启。“AdaptApi Debug Mode”
页面的标题不证明USB/无线ADB已开启，不应要求用户盲目切换工程设置。
“当前已是最新版本”只是拍照时车机界面的提示，不代表已核验厂商最新发布。

## 尚缺的输出链路信息

- Android版本/API级别、ro.build.display.id和完整build fingerprint。
- 系统显示屏列表、每块屏幕的类型/标志/分辨率，以及是否对普通APK开放。
- 原车仪表服务、助手窗口权限和经验证的应用输出通道。
- 停车条件、原车警告/关键仪表信息共存及退出恢复验证。
- 已授权ADB连接，或先通过仅枚举公开显示屏/本应用权限的诊断APK采集基础信息。

当前0.6.0仍只有模拟器私有VirtualDisplay，不包含物理屏输出适配。
不能仅凭照片解除模拟器门禁，或将固定演示车速/转速输出到真实仪表。

## 离线诊断工具

用户表示可以开启ADB，但电脑与车机处于独立网络、不能直接物理连接。
未连接实车、未扫描网络或假定TCP 5555可用。
新增独立`:vehicle-diagnostics` / `dev.instrument.diagnostics`，0.1.0，
无请求权限；只读公开Android版本/型号、对本应用可见Display、自身权限。
不采集唯一标识、完整fingerprint或私有车辆服务，未尝试物理输出。
支持用户选择位置导出JSON、显式复制报告；无文件选择器时建议拍页面。
8项宿主检查、API30/emulator-5582的3项运行检查及实际SAF导出读回通过。
最新助手仍为0.6.0；交付目录`交付/车机测试包_2026-11-28/`。
诊断权限仅针对诊断应用，不能据此证明助手或小八有相同权限。

### 2026-11-28 安装失败反馈

用户确认“解析软件包时出现问题”的对象是我们提供的车机只读诊断。
本地交付0.1.0/code1为26,964字节，与构建APK的SHA256一致；
apksigner验证通过（v2），aapt确认minSdk28/Android9、targetSdk34、无请求权限。
尚未取得车机收到的APK原件/文件大小或底层Android API，不能仅凭通用弹窗
认定版本过低、签名失败、传输损坏或安装鉴权问题。未修改兼容要求/车辆设置，
未尝试实车安装；后续先核对车机文件详情及Android版本/实际安装错误。

补充自查：诊断包与本地助手0.6.0均为minSdk28/targetSdk34、v2签名、
DEX039，均无原生库；未见两包在这些打包要求上的差异。照片不能确认
实际运行助手的版本；若车机成功安装的是同一0.6.0原包，则单凭Android
过旧或CPU ABI解释诊断失败的依据更弱，仍需安装器具体错误才能定因。

照片另含VIN、车机唯一标识及TCAM通信/订阅标识，与当前显示适配无关，
不转录其数值，不将原图复制到项目、APK或公开报告。建议分享时遮盖这些字段。

最新双屏同框照片`98520912970847a1933d3b3df8c3b83d_image.jpg`显示原车仪表
仍为原车画面（可见P挡），环抱样式页面在中控；没有助手已输出到仪表的证据。
中控左上角小字放大仍模糊，不转录Android版本/构建号。该组五张照片
只可靠确认OS N 2.0.0和页面版本标识76678541，未提供可辨认的车机SN。

### 接口采集升级

用户补充口述环境为Android9 / 高通8155 / 8G，实际API及内存待报告确认。
用户优先要诊断APK采集后回传，再开发助手适配；同时要求对照小八接口、
真实车速/转速及真实导航红绿灯，不能用演示数字冒充。
0.2.0/code3/schema2新增相关应用服务/接收器/Provider元信息和权限定义，
车辆相关共享库、总内存、16个ECARX/吉利/AAOS公开类元信息对照，
及导航/红绿灯助手公开标签识别。仅保留相关应用，不保存其他应用清单。
Class.forName使用initialize=false，只读取公开方法与字段名称，
不读取字段值、不创建车辆对象、不绑定OEM服务、不执行车辆方法。
不探测隐藏ServiceManager/Binder/VHAL；不可见不等于接口不存在。
min/target28，显式V1+V2签名；默认apksigner在min28跳过V1，
另用min/max23验证V1路径通过，不应将默认V1=false误当未签V1。
16宿主/Lint/零请求权限/签名通过；API28与API30各4运行检查通过。
API28实际SAF导出JSON读回验证schema2及16探测条目通过，截图已查看。
交付`delivery/diagnostic-0.2.0/vehicle-diagnostic-0.2.0-osn.apk`与说明、
小八静态接口对照表。原0.1.0及仪表助手0.6.0保留。
仍未连接实车，解析失败具体原因未确认；不宣称兼容包已修复实车安装。
助手仍无车辆数据与物理屏适配，读秒/路况仍显式演示，不能用于行车。

### 油耗显示 0.6.1

用户要求增加车机仪表油耗。当前环抱模块新增左右下方瞬时/平均油耗，
默认`-- / 暂无数据`，无车辆采样或模拟油耗。保持内收/指针/音乐/胶囊位置。
瞬时来源单位可为L/100km或L/h，平均仅L/100km；无自动转换，
范围/有效状态/单位需未来固件适配器验证。使用elapsedRealtime，
瞬时10秒、平均60秒超时占位（后续按SDK频率核验），无持久化读数。
小八nx3静态559-561行提供TYPE_INS_FUEL_CONSUMPTION、
TYPE_AVG_FUEL_CONSUMPTION、TYPE_AVG_FUEL_CONSUMPTION_ONE_IGNITION线索，
并非数值ID/单位/权限或本车验证。
0.6.1/code11的54项宿主检查（含10项油耗）、2项PCM、Lint、签名/权限/载荷通过；
API28/5580与API30/5582各4项油耗私有合成器检查，
API28基本4项和API30真实网易云联动7项通过，已查看截图。
交付`delivery/fuel-0.6.1/instrument-assistant-0.6.1-fuel.apk`。
0.6.0与诊断0.2.0保留，实车输出门禁未解除；真实油耗仍待诊断回传。

### 导出闪退与0字节修复 0.2.1

用户反馈诊断“导出就闪退”，回传的workspace根目录
`vehicle-diagnostic.json`及`vehicle-diagnostic.json (1)`均为0字节。
未取得实车崩溃日志；空文件本身不能确定闪退原因，不能提取车辆接口信息。
用户明确要求后续只测试安卓9，不需要安卓11；以API28结果交付。

0.2.1-export-recovery/code4：采集、备份、导出与本地保存改为后台任务；
应用私有AtomicFile保存latest及独立pending快照（UTF-8上限2MB/schema2）。
Bundle只保存短文件键，报告TextView禁用自动状态保存；
Clipboard限制128KB以降低大事务风险，超限提示改用文件。
系统导出校验快照后才打开content URI，兼容不支持wt而支持w的Provider；
写入/flush/close后才判断结果，不重试部分写入，失败保留latest。
读回一致才报告校验通过；不能读回明确标为未校验，空/截断/尾部残留报错。
临时快照清理异常不掩盖原始失败或已验证的写入结果。
新增“保存到应用目录（不调用系统文件选择器）”，原子保存并读回验证，
通常路径为`/storage/emulated/0/Android/data/dev.instrument.diagnostics/files/Download/vehicle-diagnostic.json`。
不新增权限、网络、车辆对象或实时接口调用；采集范围仍与0.2.0相同。

36项宿主API28测试通过，Lint无问题；最终API28/emulator-5580通过
8项运行检查（Provider模式兼容/错误、0字节识别、无需选择器的保存等）
与1项真实系统SAF导出检查。测试Provider仅存在于androidTest APK，
不包含在用户交付APK中。取回本地与SAF报告均8,890字节/schema2/code4，
已查看成功、错误和本地路径截图；报告均为模拟器数据，不是实车数据。
中途曾做API30基础检查；其SAF测试包名识别与旧任务干扰属于测试工具问题，
不是实车闪退证据。按用户最新要求停止API30复测，不以其作为最终验收依据。
最终API28测试记录SHA256与交付APK匹配；min/target28、V1+V2、零请求权限，
与0.2.0签名证书相同，可覆盖安装。原交付包及空文件保留。

交付`delivery/diagnostic-0.2.1/vehicle-diagnostic-0.2.1-export-fix.apk`，
99,063字节，SHA256
`454AB2160B4860B2E02AE1F53E05C9BAD1FE6B78A8C4AE5C1ECBF4B748847744`。
附安装与导出说明以及最终API28运行结果，优先让用户停车后用应用目录保存，
文件大于0字节再回传；取回报告前不卸载/清数据。
尚待车机覆盖安装与导出复测，不能宣称实车闪退已确定修复。

### 第三份实车回传报告

用户重新采集后提供workspace根目录`vehicle-diagnostic.json (2)`，
140,368字节，UTF-8 JSON/schema2可解析，诊断版本0.2.1-export-recovery/code4。
SHA256为`7018267693D7C54DAAE0C8FAE0B50DC598B95E25E60C5B55FC7F6C0A6562409D`。
本次有有效导出内容，不代表旧闪退原因已确认或所有导出路径都修复。
已确认Android9/API28、QUALCOMM/CS11/cs11_high/qcom、arm64及32位ARM ABI；
total_memory_bytes为7,486,423,040，不能仅凭hardware=qcom确认具体8155型号。

可见Display 0/1/2均1920x1080，3为1024x274；刷新率分别约60/60/30/60Hz。
0的flags=3/presentation=false；1/2/3的flags=11/presentation=true。
这只是本诊断应用的可见显示对象，不确认物理角色或哪块就是仪表；
未测试窗口输出。诊断自身悬浮窗/系统窗口等检查均false，
不能将这些结果当作仪表助手或小八的权限状态。

16项类探测中13项visible_metadata_only，3项本应用ClassLoader不可见：
GlyCar、VehicleAPI、ECarXApiClient.Callback，不可见不等于系统不支持。
ECARX Car/ICar/ISensor/监听接口、ECarXCar/CarSignal路径均可见；
ISensor有getSensorLatestValue、registerListener以及CAR_SPEED/FROM_IPK字段。
标准CarSensorManager的RPM字段可见，但ECARX ISensor字段121项仅存前64项，
ECARX RPM是否存在不能用固定signal_references列表当作实测证明。
没有调用车辆方法，没有字段数值ID、实时车速/转速/油耗或单位验证。

com.android.car.CarService与com.ecarx.car.ECarXCarService元信息可见且exported；
com.geely.dimmenu的ExternalAIDLService也可见，协议与实际访问尚未验证。
AAOS CAR_SPEED/CAR_ENERGY声明为dangerous(1)；
CAR_ENGINE_DETAILED/CAR_DISPLAY_IN_CLUSTER等为signature|privileged(18)，
不可据此保证ECARX适配通道使用相同权限或已获授权。
相关应用匹配86项，但当前按包名字典序只保存前32项，package_list_truncated=true；
小八/网易云/原车导航完整信息缺失不能判为未安装，应先优先采集目标包，
补齐传感器目标字段及ICarFunction油耗元信息，不直接增加车控或物理输出。
仅分析本次文件并记录结果，没有改动助手APK或诊断采集逻辑。

### 投屏优先与停车通道测试 0.6.2

用户要求先解决投屏，车辆采集助手慢慢完善；暂停死机日志及新的采集扩展。
小八静态 Android9 分支使用 createDisplayContext/WindowManager/type2038，
可选厂商2058；这不代表本助手获得了其权限，不复制其加载器/业务代码，
不盲用厂商窗口或解锁工程设置。现阶段先交付标准 Presentation 停车小卡片，
用实车目视结果确认屏幕角色与标准通道是否可用，再决定下一步正常输出适配。

助手实际模块 embrace-study/code12/name0.6.2-osn-compatibility-study，min28/target34。
主主题保留，顶部增加“车机信息”，底部入口“停车投屏测试”：
手动副屏、显式停车确认、15秒超时、立即停止；退后台/退出/屏移除或变化关闭。
拒绝主屏，不自动选屏/恢复/重连；卡片只有编号与无车辆数据，不投演示96/3400。
尺寸在首次提交前限制，不变暗、不可触摸/获取焦点；无新增权限和OEM窗口类型。
正常仪表主题实车输出仍未启用，不能声称实车投屏已经修好。

最终71项API28宿主测试、Lint、载荷/权限/签名检查通过。
隔离API28 emulator-5584/OSNCompatibility28：7项投屏运行检查、4信息页、
4油耗和4主主题基础运行检查通过。副屏由测试应用拥有，flags12/private；
真实合成帧卡片bounds660,470,1259,609/600x140，默认Presentation窗口type2037。
API28此窗口不使用2030，初期测试误判已修正；生产未硬设这些隐藏类型值。
另修正宿主夹具addDisplay第二参数是type不是flags，以及AlertDialog异步回调等待。
已查看最终中文信息页、提交页、小卡片合成帧及封面油耗回归截图。
没有测试Android11，没有连接实车；5580为其他任务、5582为用户实例，均不操作。

交付 delivery/osn-optimization-0.6.2/instrument-assistant-0.6.2-parked-projection.apk，
279928字节，SHA256=17A7CC5632D0E985F31FB84151FD3D1DF39DC624A4511C8AFF2BEAAE3DABCD46。
证书与0.6.1相同（83847ff9442d6569a01312d56ec683252bca921f2b82fe80ed88473c7cbd8375）；
旧交付文件保留，runtime/projection保存合成帧与作用域/哈希记录。
下一步让用户停车覆盖安装，车机信息→停车投屏测试，回传各编号卡片实际位置或错误照片；
不要求先重采车辆信息，无需电脑直接连接ADB。

此前已完成的诊断0.2.2/code5也打包到delivery/diagnostic-0.2.2，
113043字节，SHA256=FE1C3A52E4D76000F5BED94F704B1E1D227C46B88E6F6557A2C79CD681A28A5C。
48宿主、API28同5584的8运行+1真实SAF导出检查通过，零请求权限，原子导出修复保留。
相关包128/组件64/权限96/公开成员256、包元信息1MB/报告2MB，截断明确标记；
保留原16类探测，加9定向探测和FlymeLink/Carlink元信息汇总，未调用车辆/互联方法。

### 第六张停车测试同框照片

用户回传`e784f825e4ec4485822525d8ad44cdb8_image.jpg`，中控可读测试卡
“显示屏1/无车辆数据/15秒后自动关闭”。仪表下方另有蓝色横幅，但其
编号/文字无法辨认，原车提示图层在其前方；不能只凭颜色判为本应用卡片、
认定Display1就是物理仪表或宣称双屏适配完成。已核对0.6.2当前源码，
标准Presentation停车测试路径存在，不能再用旧0.6.0的“只有私有模拟屏”
描述整个最新版；完整主题实车输出仍未实现。
本会话再次读取实际第三份报告，Android9/API28已确认；完整构建号与SN未取得。
修正旧油耗线索：小八三项油耗字段来自IVirtualSensor，而非ICarFunction；
ICarFunction只作为一般公开管理类补采。不宣称获取了所有接口或接管FlymeLink。

### 实车位置反馈与数据链路对照 0.6.3

用户反馈0.6.2“屏幕2有反应，但是位置下偏移一半”，并给两张实车照片。
第一张仪表下半部可见蓝色区域，原车信息仍在；第二张确认“显示屏1”
测试卡片在中控可见。不能从蓝块认定完整主题或窗口层级已验证，
不能自动锁定屏幕2或开启持久输出。当前Presentation仍按1920x1080居中；
小八Android9窗口参考是TOP|LEFT /1920x720，逻辑视口可能不同，
但本轮没有修改坐标，仍需停车校准。

随后用户优先反馈真实转速、车速、红绿灯未接入，
要求对照小八采集逻辑与已提供的车辆报告。
确认旧助手CarCompatibility只有类元信息，没有车辆对象/实时读取。
静态i4/nx3/uw3/a70使用公开Car.create/getSensorManager、运行时ISensor字段、
缓存getSensorLatestValue与registerListener更新。普通ISensor车速乘3.6，
转速直接使用；CarSignal的getEngSpdDispd分支除2，不能混用单位。
本车报告确认公开API签名与两个速度字段可见，RPM字段被旧上限截断，
不意味着RPM不存在；没有实测编号、单位或原车时间戳。
小八另有隐藏ServiceManager/IECarXCar的CarSignal路径、
CS11_A4非公开CarImpl备用构造，不在本车CS11上强行套用或绕过权限。

导航静态pr/vr2监听高德SEND和吉利两个INTERNAL_WIDGET广播；
a6/b6/d6绑定JSON AIDL，80189/80194为灯态、30435为路况线索。
x42使用com.xlsyn.light.LightHandler+定位提供独立巡航灯，
不是ECARX传感器，SDK授权/服务/权限尚未确认，不复制小八凭据。
旧实车报告相关包32/86被截断，无法确认实际高德/吉利地图版本、
完整AIDL服务和权限；cn.navitool 3.0.1存在不证明灯态连接。
对照记录在VEHICLE-DATA-COMPARISON.md。

0.6.3-data-connection-probe/code13新增“车机信息→数据连接测试”：
手动停车确认，前台30秒测试，退出/后台/超时停止，不恢复。
车辆只经公开API后台每秒读三个候选字段，动态编号、分开报告错误/
支持枚举/原始返回，拒绝非有限、负数及Float.MIN_VALUE。
没有车辆写入、隐藏Binder、反射私有成员、提权或新权限。
原始0、缓存读数均不视为有效/新鲜数据，不做单位转换，不连接主题。
SDK内部对象解除绑定能力未知，只保证停止本应用采样及丢弃过期结果。
导航只观察三种广播、指定数字与指定JSON容器；8KB/8层上限，
不保留目的地/坐标/任意extras、不反射厂商对象、不发送导航控制指令。
Android9读Bundle仍可能触发整体解包，失败记录；未认证广播发送方，
全部消息仍为unverified，不驱动正式灯态/倒计时/路况胶囊。
没消息不能判为无灯态，可能需要AIDL或路口未提供数据。
结果可显式复制或拍照回传，不扩展诊断助手，不要求车速测试开车/踩油门。

最终88项API28宿主回归、Lint、签名/唯一测试播放器权限/载荷检查通过。
隔离API28 emulator-5584/OSNCompatibility28：
7数据页（含30秒超时/退出清理/过滤/不宣称连接）、4信息页、
7停车投屏私有VD合成器、4主主题基础运行通过。
导航输入为本应用定向人工夹具，非真实导航；模拟器缺少ECARX API，
没有实车连接、真实单位/时效验证或物理仪表验证。已查看数据错误、
候选导航及投屏合成器截图；未测试Android11，未操作5580/5582。

交付delivery/data-connection-0.6.3/instrument-assistant-0.6.3-data-probe.apk，
352700字节，SHA256=
4CAEEC57213DA00F245EEC20209B974A3F17408A2B75C3B0F73F703403A2F5D6。
min28/target34；证书与0.6.2相同，旧交付文件保留；
交付包含README、对照表和绑定APK哈希的验证记录。
正式仪表仍用显式演示，真实车速/转速/红绿灯未接通，
本轮没有修复实车位置下偏移，也没有增加车辆采集/FlymeLink/死机日志。

## 联合交付 0.6.4 / 诊断 0.2.3

用户要求一起改显示和数据，并同时给仪表与检查助手，避免多次去地下室。
新增 ProjectionPlacement：标准 Presentation、绝对 TOP|LEFT 像素坐标，
默认 Y=40、最大600×140，不再随320dpi扩成1200×280或按1080默认居中。
手动上部720试验/全范围居中/每步40像素移动、边界钳制和目视反馈。
720仅假设，未硬设负540；15秒、停车确认、停止/退出/后台/屏变清理保留。
最近12条位置仅作报告，不恢复输出配置；仍仅定位卡，不投演示车辆数字。

VehicleSensorProbe新增公开ISensorListener动态Proxy、registerListener(listener,id)
双参数重载及unregisterListener(listener)。三个字段动态读取、独立报告缓存/
受理状态/回调次数/本地接收时间；无单位换算、不证明源时效、不驱动仪表。
先拒收，再车辆工作线程注销；未确认Car释放方法，不访问隐藏Binder或提权。
一键联合检查30秒：缺少车辆API仍继续导航；留最多31次车辆/最近16条导航观察。
补采导航灯态数组和tmcInfoList数字、公开JSON service action组件/版本/权限。
导航仍是未认证广播，不绑定未知AIDL，不用小八SDK凭据、不生成假读秒。
两应用公用diagnostic-support模块的AtomicFile备份/UTF8读回导出和导航服务清单。
仪表报告还包含本应用CarCompatibility，不把诊断助手权限当仪表权限。

采样线程与报告I/O分离，厂商调用阻塞也能保存整包；
stop只移除超时，不清除报告完成回调；仅活动采样停止时增加generation。
重复停止/退后台不会取消已排队的保存完成。主线程不做文件写入。
采集停止自动保存assistant-session.json（应用外部Download），另有SAF导出和读取上次报告。
大报告不进Bundle，只保存导出事务文件key；复制有128KB限制。
检查助手0.2.3/code6仍零权限、min/target28、只采接口元信息和导航服务；
实时读数在仪表助手0.6.4/code14/min28/target34采集。

最终104仪表+50诊断宿主回归通过，两者Lint无问题。
隔离API28/OSNCompatibility28/emulator-5584上：
10投屏实际合成器、9数据页/整包私有与外部备份、4信息页、4主题、
8诊断导出失败注入/空文件/本地保存、1真实系统文件选择器导出通过。
320dpi私有VD实测初始卡边界[660,40,1259,179]，720预设Y=290，上移Y=250。
导航输入仅人工夹具；模拟器无ECARX，不证明实车回调/权限/仪表叠层。
未测试Android11，未操作5580/5582；测试后只停止经名称核验的5584。

交付目录delivery/joint-check-0.6.4-0.2.3及ZIP
delivery/instrument-diagnostic-joint-0.6.4-0.2.3.zip（816664字节）。
仪表APK414982字节，SHA256=
1E989ED815CFFA46690686E20302D6B913232930AF3B9DBFFF06F9646549343D。
诊断APK75548字节，SHA256=
46C400FE14BBD1199F97FAC3ED996154FBE5B679E38C36AE34D64A60A760C9A5。
分别同0.6.3/0.2.2证书，可覆盖，保留全部旧交付。
现场清单要求同次带回vehicle-diagnostic.json、assistant-session.json及仪表照片/视频，
确认非0字节。地下室可查通道/元信息，不能保证一次验证真实路口读秒或隐藏接口。
完整主题实车输出、真实车速/转速/油耗/灯态正式接入及实车位置仍未验证。

## 后续交付命名约定

用户明确要求后续全部使用简短中文交付名称：仪表助手_版本.apk、
检查助手_版本.apk、车机桌面_版本.apk、联合测试_仪表版本_检查版本.zip、
测试说明.md。避免英文模块名和长功能后缀；保留旧文件，不更改内部包名、
构建路径或诊断JSON字段。当前联合打包脚本已改为短中文APK与ZIP命名，
并使用UTF-8 BOM保证Windows PowerShell正确读取中文路径。

## 新照片确认仪表停车定位卡

用户第七张`d1e31c16b0854a85ba0395e0e971cd01_image.jpg`显示本助手兼容页：
Android9/API28、QUALCOMM/CS11，编号1测试卡出现在中控。原车信息页
仍未提供完整Android构建号或车机序列号。
第八张`38df8666225546b290d3fdb44d9b13c4_image.jpg`清楚拍到仪表中央
“停车定位测试/无车辆数据；显示屏2/X=660 Y=280/范围高1080；
15秒自动关闭，非行车仪表”。这是本次配置下Display2测试卡到达物理
仪表的明确目视证据，取代此前只凭蓝色横幅无法判断的状态。
坐标/屏号仅记录此次测试，未硬定为所有固件通用配置；正常主题、
歌词、真实车辆数据、安全警示叠层与实际超时恢复均不能据此验收。

## 2026-11-28 公开仪表源码与小八窗口核对

用户明确不满反复实车往返，要求先找网络实际仪表投屏做法；本轮不要继续仅改尺寸发包。
新日志a_01.json (1)为834278字节有效JSON，b_01.json为3908字节有效JSON。
b只含最近12条projection_observations，没有实时车辆/导航会话；不能推断具体采样失败原因。
Display0/1/2均1920x1080，1/2为320dpi；3为1024x274。照片确认此次2为仪表。
0.6.4的TestCard仍TextView/600x140，日志window_type2037。小块是定位卡本身，
不是完整主题被系统缩小；标准Presentation已经到达物理仪表，不能说一定要2038才显示。

小八ad0直接createDisplayContext/WindowManager/addView，1920x720、TOP|LEFT、0,0，
Android9默认2038，另有2058顶层选项；另一路Presentation也设2038。
实车a日志related_packages中小八SYSTEM_ALERT_WINDOW已granted=true；助手未声明，
检查助手的own_permissions不能用来代替二者。本记录未证明小八AppOps或2058权限。
nx3.l/j/m确认三参数registerListener(listener,id,0)，本车ISensor公开双/三参数都可见，
当前探针只尝试双参数。0采样率语义、单位、时效和实际回调仍待验证，不认定双参数必然失败。
i4公开Car.create/context缓存优先；CS11_A4私有构造不适用于仅CS11证据。

网络已读取README和相关源码：
06Link my-bug/06Link commit94360e1e1e91b1171369ac7dab6a9a8782425680，2020领克06，
E01/BX11QJ/Android5.1，仪表Presentation/按车型校准区域，可借鉴不可直接适配；
音乐来自CarPlay iAP2，不是网易云安卓通用协议。主题围绕原车关键读数布局。
jiopia/DiPlay-ECARX commit79a82947ccf405c3b29a6435f34e1bac7c9f057f，DCY11/820A，
EcarxClusterPresentation公开副屏独立CarPlay流、平台签名；不是本车普通APK验证。
jianyun8023/diplay-ecarx dev commitc6f709ad03acb81402c8f3080cffbc738ca15445，
2021领克01/753/820A/Android9，正式不用应用内ADB但仍依赖既有平台签名。
xxxcrel/OsnPlay commitc55c361411e1d23eb8e629a0617cca1d1158fc7c虽目标23款03/OSN2.0，
README明确仪表地图投屏禁用，不能以其上游通用描述称本车已支持。
xbgo/amap95_fly本次浏览树只README；高德9.5地图仪表需小八桌面联动，不是独立源码。
LynkCo-Link OSN参考明确中控CarPlay，不包含领克仪表/HUD/车辆数据适配。
未找到可直接证明本车完整仪表兼容的开源实现，不下载/安装第三方改版地图或平台签名包。
API源码读取可用但末尾GitHub匿名API限流；已有固定版本源码证据足够，不申请凭据绕开。

本车a元信息有ecarx.dimprotocol.service非导出服务，不能借名字套用其他车型transaction。
com.geely.map导出无清单权限JSON服务已解析，版本100.304.003，仍未绑定/验证灯态。
公开ECARX项目有不同平台全局DIM、隐藏Binder、本地MQTT写模式；不要盲移植/抢原车导航。
记录仪表投屏调研.md和README链接。本轮无新实车交付、不要求用户再去车上。

上一次未完成的ProjectionPlacement.theme/atTop、StudyScene/StudyView停车无数据绘制、
EmbracePainter隐藏数字重载仍保留，尚未接入输出UI/完整生命周期；不当可用主题交付。
本轮额外跑compileDebugJavaWithJavac/testDebugUnitTest检查这些既有源改动，
不打包APK、不碰5580/5582、不启动模拟器，结果按实际工具返回记录。
结果编译成功，14个API28宿主套件共104项，失败/错误/跳过均0。
第一次启动因本机PATH引号导致TestExecutor退出；沿用build-embrace-study的进程内
PATH去引号方式后重跑成功，未修改系统环境。无Android11或实车运行验证。
再次核验两个短中文交付APK的SHA256与先前联合交付一致，未覆盖交付。

## 2026-11-28 停车主题 0.6.5 交付

用户“好的继续”后完成实现，不再只调定位卡：
ParkedProjectionOutput.start新增主题/大小/歌词/窗口方式选项，旧start仍定位卡。
全新StudyView停车状态，不复制主预览；车速/转速--，交通/油耗无数据占位，
不会回退96/3400/演示歌词或演示封面过渡。真实音乐只读NetEase AutomotiveService，
先检查服务可解析且导出，缺失不绑定。报告不声明网易云实车已验证。
1920x720逻辑画布适配960x360或1440x540，候选上部720范围，像素不转dp，
移动/预设保持大小，不延长15秒。主题全屏居中也限上720，定位卡保留全范围对照。
StudyScene和EmbracePainter停车外围透明，背景仅710,160,1210,550中央逻辑区域；
中央封面/文字仍可能挡OEM信息，警告共存未验证，只限P挡停车手动测试。
默认标准Presentation；可选createDisplayContext/WindowManager/public2038，
声明SYSTEM_ALERT_WINDOW后必须Settings.canDrawOverlays允许、重新手动确认。
不使用2058、root、平台签名、隐藏Binder、全局DIM/MQTT。不自动选屏或恢复。
超时/后台/显示改变或移除都关闭、断开媒体并释放主题。
证据包括主题方式/授权/像素请求与实测/歌词封面可用性/停止失败原因，仍上限12记录。
UI选择及长说明放滚动区，固定停止/返回；授权页返回不自动开始。

VehicleSensorProbe优先公开registerListener(listener,int,int)，使用参考literal0，
记录公开RATE字段值、rate_semantics_verified=false及调用签名/回调/cleanup。
只有三参数签名不存在才选双参数；拒绝/权限错误不回退重载，别名ID仅注册一次。
读数单位/源时间仍未验证，不用于仪表。导航未绑定猜测AIDL，仅现有消息排查。
诊断助手0.2.3原包沿用，未改源码/重建/宣称新增整机采集。

最终build-embrace-study通过117项/15套件API28宿主测试、Lint与v2签名，
运行均使用OSNCompatibility28/5584，9主题+10定位+9数据报告+4兼容页=32。
主题在1920x1080/320dpi私有VirtualDisplay有实际ImageReader合成图，
标准/2038两路、透明底图、1440x540实测、素材封面/LRC、15秒、注销清理通过。
测试为API28模拟器，不是OSN镜像或ECARX/实车媒体/警告共存证明。
首轮修正无媒体服务绑定清理及视觉证据记录兼容；最后兼容文案测试同步更新为
“正式行车输出未启用”，最终失败/错误/跳过均0。没有操作5580/5582或Android11。

交付delivery/joint-check-0.6.5-0.2.3，短中文说明与两个APK，联合包
delivery/联合测试_0.6.5_0.2.3.zip，1528633字节。
仪表助手_0.6.5.apk/code15/name0.6.5-parked-theme，436310字节，
SHA256 E5F5BCDE52260C7275F389EADA3BADD5687C8CA4D6729A3C7666E93C2B15BAFB。
检查助手_0.2.3.apk，75548字节，
SHA256 46C400FE14BBD1199F97FAC3ED996154FBE5B679E38C36AE34D64A60A760C9A5。
更新签名与0.6.4相同，旧交付不覆盖。脚本package-parked-theme严格核对新APK与4份运行
报告哈希/计数/API，复制不可覆盖。源码README/仪表投屏调研已更新。
下一步只能根据用户停车反馈确认主题有效区及OEM共存、assistant-session.json中的
本助手真实接口可见性/三参数回调/导航消息，不能把本轮离线结果称为实车修好。

## 0.6.6 公开链路参考接入

用户要求继续以小八反编译为主，不从零重画。追踪 a6/b6/c6/d6 与 fm0/dm0/em0：
导航实际使用导出 JSON AIDL，被动 registerReceive / unregisterCallback。已声明相同顺序的
AIDL（request1/register2/unregister3，callback received1/receivedSync2），AGP生成API28兼容代码，
不执行原小八类初始化，不借激活、签名、密钥或原客户端名。不调用request，不改30436开关。
NavigationJsonBridge只选实车日志已发现的com.geely.map JsonProtocolService，检查导出/权限/
descriptor与调用UID，回调队列上限16、字符上限65536，不保存原JSON/道路/坐标。
80189单灯、80194单元素灯组、30435TMC、30200结束；多灯方向无法验证则保持未知。
3秒无新灯态清空、不本地推算/循环；15秒无路况隐藏；断连/关闭清空，无自动重绑。

VehicleReferenceFrame只接受ACTIVE支持、受理成功且近2秒的有效callback，缓存不填仪表。
IPK优先，缺失用CAR_SPEED，参考速度x3.6/RPM原值，单位和源时间戳仍未验证。
已接入停车StudyScene/恢复EmbracePainter，独立处理两侧缺失，主题标注参考/未校准。
未加所有车型备用分支、CS11_A4特殊单位、隐藏Binder或挡位过滤；不是权威行车数据。
新UI勾选项默认关闭，仅选主题且手动确认停车时联调，原15秒窗口/后台和显示变动关闭保留。
ParkedReferenceSession的SDK操作在worker，窗口关闭不等待SDK；晚到结果不能再更新。
联合报告新增navigation_json_subscription/navigation_json_observations，广播仍独立且不可信，
投屏历史保留最新车辆及导航结果；检查助手0.2.3不重建。旧交付SHA保持不变。
源码build code16/name0.6.6-reference-link。API28宿主139项/20套件、Lint/v2签名通过；
新增API28真实Binder/Canvas十项合成测试通过，不是实车导航或车辆验证。
剩余实车权限/回调、单位校准、导航是否推送、仪表对齐及警告共存不可宣称已解决。

最终新增API28运行检查11项通过（不是先前10项）：只读停车输出在缺少SDK/导航服务时
报告api_not_visible/service_missing，两侧空值且可停止。首轮fixture在创建VirtualDisplay的
同一主线程任务开启输出，初始化onDisplayChanged触发生产保护；改为先建屏/排空ImageReader/
完成初始化再启Activity和输出，未削弱生产显示改变停止保护。只重建AndroidTest，主APK不变。
原32项运行报告同主APK哈希，最终43项模拟器检查；139宿主/20套件失败错误跳过均0。
Lint 0错误1条SetTextI18n，未声称零警告。v2签名/与0.6.5更新证书一致。

交付delivery/joint-check-0.6.6-0.2.3，仪表助手_0.6.6.apk 512264字节，
SHA256 F70673D304A8006BDE98247EE33AFACFFE6D5F18E391176079151DA575AED6B2。
检查助手_0.2.3.apk 75548字节，原SHA256
46C400FE14BBD1199F97FAC3ED996154FBE5B679E38C36AE34D64A60A760C9A5，未改/重建。
联合测试_0.6.6.zip 1675965字节；ZIP内两APK逐项SHA256与交付源一致。
package-reference-link.ps1校验139+43/API28/主包哈希/旧证书/诊断旧包且拒绝覆盖，
复制5份模拟器报告/合成截图、宿主报告、测试说明和接口追踪；旧0.6.5交付哈希不变。
仅使用自建OSNCompatibility28/5584，没有触碰5580/5582；不是OSN固件。
