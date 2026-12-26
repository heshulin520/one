# 导航合并卡与位置调整

更新：2026-11-29。此记录覆盖0.6.11关于“没有转向引导”的旧实现状态，不覆盖实车验证边界。

## 交付

- 仪表0.6.12-guide，versionCode22，dev.instrument.embracestudy，Android9/API28。
- APK：`delivery/navigation-guide-0.6.12/仪表助手_0.6.12.apk`。
- ZIP：`delivery/仪表助手_0.6.12.zip`，6文件：APK、测试说明、调用核对、验证JSON、左转/右转歌词合成截图。
- 最终APK SHA256：`0bbd793441609b82395eacbe46231b5bf029d31b1f7658c71042a9fc8ecf3115`。
- 同0.6.11签名，可覆盖升级。检查助手0.2.4未改，不需要为这个功能重复采集旧元信息。

## 实现

- 静态参考小八恢复d6.java协议30407分支，以及yy.java图标中文含义；没有执行小八、绕过授权或加载原业务。
- NavigationProtocol -> NavigationJsonBridge -> NavigationGuidance -> ParkedReferenceSession -> ParkedProjectionOutput -> StudyView -> StudyScene -> NavigationHudPainter。
- 解析newIcon/icon/turnId、segRemainDistance/segRemainDis、nextRoadName、carDirection、roundAboutNum。未知图标中性，环岛只提供文字；carDirection仅数字诊断，不作为动作或灯色方位。
- 导航服务UID校验沿用公开绑定链。候选广播仅用于观察，未发送导航请求、30436开关或初始化LightSDK。
- 转向/距离/路名与红绿灯共享一张卡，默认主题坐标X550/Y34/宽820/高90，1920×720坐标系，适用于停车主题和统一主页。历史内部StudyActivity仍使用独立绘制。
- 左侧引导5秒TTL、右侧灯色3秒TTL独立；缺引导显示等待，缺灯色灰灯/--。不推算距离、不重播历史、不因为合并UI断言二者对应同一方向。
- NavigationCardPlacement保存坐标并防裁切。投屏页X/Y滑动条、四向20单位微调、恢复默认。整卡移动，立即更新但不改窗口/表盘。拖动只更新内存，释放/暂停保存，避免高频报告写入。
- 保存位置不保存屏幕选择、不恢复投屏、不延长15秒停车时限。报告包含逻辑位置和实际窗口映射，路名仅内存显示，导出只保留有无路名，无目的地/坐标。
- 主页“投屏仪表（停车测试）”按钮进入投屏页并停止场景规则，仍需手动选择屏幕、确认停车和启动输出。
- 保留0.6.11的78%避让、64×64封面虚化/取色、256×128暗化柔边缓存、900ms换色和缺图清空；中央前景封面保持清晰。主页预览使用同样避让布局，恢复时刷新卡片位置。

## 验证

- 最终构建unit/assembleDebug/assembleDebugAndroidTest/lint成功；251宿主测试，失败/错误/跳过0；verify-embrace-host.ps1通过。Lint0错误3既有警告。
- 自有OSNCompatibility28/emulator-5584/API28：18导航原生检查、17场景、16数据、17参考链、15停车主题、10投屏、4兼容性，共97项，同最终APK hash。
- 18导航检查含合成30407 Binder/Canvas、独立过期、坐标保存且不自动投屏、原生背景细节模糊和柔边验证。全部是模拟器/合成输入，不是车辆连接证据。
- 回归最后兼容性组ADB中断，5584模拟器退出，原因未确认；先前各组证据hash匹配。只重启本任务5584再补跑4项成功。未操作其它设备/共享ADB服务。
- 已查看最终左转、右转歌词、主页截图：单卡顶部居中、转向与秒数不裁切、不压车速刻度，主页入口可见，封面/歌词布局保留。
- package-navigation-guide.ps1核验251宿主/97运行/hash/API28/code22/Lint/签名，ZIP6项非空、JSON和内部APK哈希回读成功。
- 交付完成后核对5584的AVD名并用emu kill正常关闭自有模拟器，其它设备未动。
- 原小八SHA256仍为`098d0e34df96bc0e8eef5ed402698811cbcc4dce60f860c54e3d323e10b9ffab`。旧仪表0.6.11仍为`c0cf2fe63978200dc285e5f41e68282e0aa31d174853dc88013060835f795b70`，检查0.2.4仍为`a4dece5528c545eb6c7cb5a7e5503cf4e1912b95ab43bfd6339542a6f76791f9`。

## 未验收

旧报告主导航73条消息中3次读秒和5次路况更新，但没有保留30407字段；不能断言其它38条一定含引导。后续投屏窗口没有有效读秒，不能重播主窗口历史值。

真实30407供给、连续红绿灯、多灯方向语义、实车车速单位/RPM显示、物理卡片位置、背景实际观感与原车警告共存仍待停车实测。不得宣称问题彻底解决或把测试版作为行车仪表。

用户下一步：停车P挡覆盖安装，主页投屏入口进入标准窗口，手动选择此前有响应的屏幕2和接入只读数据，调整整卡位置；输出最多15秒，遮挡立即停止。回传完整仪表照片和新assistant-session.json，检查助手无需为本功能重跑。不要为获取路口数据而移动车辆，不踩油门，无自动上传服务器。

## 实车报告复核（2026-11-29）

- `assistant-session.json (2)` SHA256 `452e373be9b2be6833cb4eeee1280cac346fcef9561af41c2c8555ddfc822832`，`(3)` SHA256 `b3bba340c3a62ae5389590a659dcdbf03b0f0d9ed3b8bd65af8e7629cc8862f5`。
- 两份同report id `594bb653-6989-4dfb-8baa-38249a0ff877`、同version `0.6.12-guide`、同API28、同30.002秒主会话。只按一次会话分析，不把两份重复计数。
- 主导航73条，UID拒绝0：80189/30201各30、30407为8、30435为5。最新引导RIGHT/icon3/126米/next road present；最新灯RED29秒/direction4。红灯末段从34递减到29，已出现连续真实刷新。source timestamp仍false，carDirection/direction的物理语义及与转向同一路口仍不证明。
- 车辆主会话收到46962 callbacks，10槽中8槽有回调；速度与IPK均为0、RPM末次728、瞬时油耗0、平均油耗8.7、油量99、续航520。挡位raw P值来自getter且0回调，点火同样无回调；单位与新鲜度未验证，因此`vehicle_connection_verified=false`是严格证据状态，不表示所有数据完全没到。
- 12条投屏记录：10条`reference_data_requested=true`但都在实时导航数据到达之前，灯/引导/路况均0；文件(3)最新两条在会话停止后57/72秒，未请求只读数据，故没有转向/灯色。最后一条窗口测得1920×720、封面和歌词存在，但车辆数值未显示。`ParkedProjectionActivity`允许手动勾选，未设默认选中，这解释了最新两次为何无数据。
- 12条全部`normal_instrument_output_verified=false`，目前不能证明合并卡已出现在车机仪表，也不能用主会话回调替代投屏显示验收。
- 用户随后提供实车照片`codex-clipboard-d4632c93-5ce5-4f94-a024-1940c9d260a3.jpg`：合并卡、车速0、转速约800、油耗和网易云媒体同帧可见，证明卡与物理投屏实际存在；卡内仍为等待导航/灯`--`，没有同帧30407或灯色，故只修正“UI不可见”，不修正“导航已投屏验收”。
