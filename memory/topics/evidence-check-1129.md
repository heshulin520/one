# 集中实车取证优化

日期：2026-11-29。用户要求先优化已发现的问题，再一次安装两助手、回传完整报告，尽量减少地下室往返。

## 交付

- 仪表助手 `0.6.10-evidence` / code20 / `dev.instrument.embracestudy`，场景与仪表仍为一个 APK。
- 检查助手 `0.2.4-evidence` / code7 / `dev.instrument.diagnostics`，min/target API28，零权限，V1/V2签名。
- `delivery/joint-check-0.6.10-0.2.4/仪表助手_0.6.10.apk`
- `delivery/joint-check-0.6.10-0.2.4/检查助手_0.2.4.apk`
- `delivery/joint-check-0.6.10-0.2.4/测试说明.md`
- `delivery/联合测试_仪表0.6.10_检查0.2.4.zip`

SHA256：

```text
仪表 d129b0239b03ba8ff48db917781ef3e6d586b5198aa3d8ad130dd6ce79952f3b
检查 a4dece5528c545eb6c7cb5a7e5503cf4e1912b95ab43bfd6339542a6f76791f9
ZIP  28a8dd1e712804c43a04da30de0507b65a3fe1bb0649d2b73cc7d8dfb3664260
```

## 优化内容

1. 联调页重新打开后，保存/导出读取有效的本包历史会话并合并新投屏记录；没有有效会话时拒绝空骨架覆盖。提前失败/停止时，文件队列保存已完成的元信息，不因丢弃旧 UI 回调而丢失。
2. 两份报告加入随机报告号、墙钟/elapsed时间、Build.DISPLAY/ID/INCREMENTAL、机型及两助手版本；不读取VIN、序列号、网络或账号身份，没有自动上传。
3. 检查助手补采12项已审计CarSignal/DIM公开类：构造器、回调/接口形态、有界字段/方法名及类型。六个目标车速/RPM/挡位字段单独列名称/类型，避免常规字段列表截断；不读常量值、不初始化类、不调用新探针。服务要求的权限分别查询检查/仪表自身元信息，不借用权限、不声称AppOp或访问成功。
4. 已知导航组件 `com.geely.map/com.autonavi.amapauto.protocol.service.JsonProtocolService` 单独采元信息；运行绑定在resolveService返回null时仅用公开getServiceInfo回退到同一固定组件。仍检查启用、导出、权限和服务UID，不扩包搜索、不发导航命令。
5. 联合报告记录十个信号槽位的缓存读数状态、回调最大观察数、支持/订阅状态、连接失败阶段、会话时长、导航解析计数及本轮投屏记录。可解析读秒留作历史快照；关闭仍清空实时输出，不延长3秒有效期，不伪造数字。
6. 新缺项清单始终标注车辆单位/时效、交通源时间及原车警告共存未验证；公开getter、广播或回调不自动升级为实车验证。应用Download/history保留最近8轮有报告号的归档，归档失败不否定已读回验证的主文件。schema2及2MiB上限不变。

主要实现位置：`diagnostic-support`的ReportIdentity、ConnectionGapInventory、DiagnosticFiles、NavigationServiceInventory；`embrace-study`的DataConnectionActivity、SessionAssessment、NavigationJsonBridge；检查助手接口清单及相关宿主/运行测试。

## 验证

- 最终仪表构建、215项宿主测试、Lint及AndroidTest组装通过；检查56项宿主通过。共271项，无失败/错误/跳过。
- Lint0错误；仪表3警告（两个未使用字符串及既有投屏状态文本拼接），检查0警告。未把警告称为零。
- `verify-embrace-host.ps1 -CanvasTestsIncluded`在最终构建后执行，绑定最终仪表hash。
- 自有OSNCompatibility28 / emulator-5584 / API28，最终仪表APK顺序运行六组：场景17、联合数据16、参考链接17、停车主题10、定位投屏10、兼容信息4，共74项。测试为缺失接口或原创合成fixture/私有副屏，不是实车数据。
- 最终检查APK运行8项导出/故障注入检查及1项实际系统SAF选择器UTF8读回，共9项。故障注入仅在测试APK，非交付APK。
- 两APK与旧交付签名一致；检查API23限定验证确认V1，同时API28检查V2，零权限。本轮只测试API28，不测试Android11。
- `package-evidence-check.ps1`成功；ZIP15个文件非空，全部JSON可解析，两APK从ZIP回读hash与交付一致。
- 最终保存页截图已查看：中文版本/按钮、报告号、路径及缺项提示均显示，无按钮裁切。
- 未操作用户5580/5582或并发5560。原小八APKhash仍为098d0e34df96bc0e8eef5ed402698811cbcc4dce60f860c54e3d323e10b9ffab，未执行小八/原SDK，未使用月卡秘密，不改旧交付。

## 下一步

待用户只在停车/P挡按集中说明执行：正常原车导航/音乐，先检查助手采集，再保持联合接口检查前台30秒；定位卡和标准1920x720原点主题各自安全确认、15秒自动停止，拍完整仪表及设置照片；回联调页保存合并报告，不必再次采集。

回传最终 `vehicle-diagnostic.json`、`assistant-session.json` 和照片，附导航/路线/原车读秒/网易云播放状态及异常步骤。文件通过手机/U盘带回后附在当前聊天，没有自动上传服务。若0字节或导出未验证，以应用目录备份为准，不要求行车或踩油门。

真实主题位置/裁切、警告共存、车速/RPM/油耗/红绿灯仍未实车验收。CarSignal实时备用路径、DIM模式写入、LightSDK来源未实现；普通APK仍受厂商权限限制，不能保证一轮枚举所有隐藏接口、取得全量系统死机日志或解决全部连接问题。不得把此次报告流程改进说成仪表已彻底修复。
