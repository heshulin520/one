# 小八接口复核 2026-11-29

本轮用户要求运用学习的工具再次深入分析小八并核对仪表助手。
当前核对基线是0.6.9-recovery/code19，不是旧0.6.8。未改助手功能源码，未生成新APK。

有效分析：`recheck/20261129-000942-869659d5`，24类/98方法，3186基本块、
2069直接调用位置；Androguard/dexlib2的opcode/字节偏移/宽度/寄存器98方法一致。
SIMPLE24类仍有1占位，诊断24类无占位但125警告注释；不是Java等价或完整APK审计。
首轮`20261129-000906-5e6538c0`缺w42.IllI方法失败，保留，不当成功结果。

新原生证据：`recheck/native-20261129-001317-1a128c79`，liblight.so的8个公开
LightHandler native方法匹配连续JNI表项。Capstone5.0.6解码JNI_OnLoad944字节/236指令。
函数内byte876/880的表地址0x610d0、byte884的8项、byte896的JNI表RegisterNatives槽0x6b8、
byte900的blr吻合；此前FindClass引用精确匹配公开LightHandler类名。
这是静态注册调用序列，运行分支、注册成功、SDK初始化和真实返回值均未验证。
未执行小八或加载目标库；没有提取密钥或激活。

当前差距仍是CarSignal备用采集、DIM显示生命周期、广播/LightSDK红绿灯来源及多源仲裁。
0.6.9已有有限连接恢复和分阶段诊断，不能重复旧0.6.8“没有恢复”的结论。
nx3.lOlI点火LOCK/OFF或RPM≤50归零与助手已有处理相近，过滤不完全相同。
qk0.Y是另一个主题，smali成功分支跳出数组循环，SIMPLE Java没有正确呈现；不能照抄。
zr2缓存灯12秒并减秒与助手来源报告值3秒过期有意不同，本轮未延长或推算。
日志包a_01.json (1)只有元信息，vehicle_connected/live_signals_read/integration_ready均false。

新工具：audit-xiaoba-recheck.py/.ps1、audit-light-jni-onload.py、
finish-xiaoba-recheck.py、test_xiaoba_recheck.py、test_light_jni.py，
JadxFocused允许列表增加六个已审查接口类。96工具回归通过。
当前源码强制重跑209宿主测试，失败/错误/跳过0，Lint0错误2既有警告。
首次宿主启动因继承含空格native搜索路径失败；当前进程缩短PATH后使用本地JDK17重试成功。
未改全局PATH/Java，未操作任何模拟器/车辆，不复用历史70模拟器结果。
原小八和交付0.6.9APKhash均不变，源码与既有APK复现一致性未重证。

报告：根`深度复核.md`。证据包`delivery/深度复核_1129.zip`，
SHA256 `a31c3ff757d434af5a420b119996405960ab57db08519f11e9d77fa2a3a090af`。
ZIP逐文件hash/CRC/JSON回读通过，不含APK、整包业务源码或激活资料。
用户提供月卡截图，仅解释其对原版合法运行对照的作用；未使用，不记录卡密。
