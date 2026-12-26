package dev.instrument.embracestudy;

import java.util.List;

/**
 * Internal developer trace of the legacy XiaoBa entry set. Entry coverage is not behavioural
 * parity; legacy XML entries are distinguished explicitly. Deliberately not rendered in the UI —
 * the driver asked to keep this knowledge in code only (v0.6.134).
 */
final class SceneCatalog {
    static final class Entry {
        final String id, title, status, source;
        Entry(String id, String title, String status, String source) {
            this.id = id; this.title = title; this.status = status; this.source = source;
        }
    }
    private static Entry dynamic(String id, String title, String status, int line) {
        return new Entry(id, title, status, "eg3.java:" + line + "（动态入口）");
    }
    static final List<Entry> ENTRIES = java.util.Collections.unmodifiableList(java.util.Arrays.asList(
        dynamic("comfort", "自动舒适场景", "未移植：需要点火 / 挡位及空调、座椅等车辆写入能力", 713),
        dynamic("schedule", "计划任务", "部分实现：5 类触发语义，仅前台模拟事件和本页预览动作", 714),
        dynamic("blind", "转向补盲", "未移植：摄像头来源、转向信号和窗口权限未验证", 715),
        dynamic("autorun", "自启管理", "未移植：不注册开机 / 唤醒广播，不自动投屏", 716),
        dynamic("stock", "原车仪表配置", "未移植：不能修改原车背景、元素或导航地图", 717),
        dynamic("cluster", "竖屏仪表盘", "未移植：GalaxyCluster 与当前环抱绘制不是同一模块", 718),
        dynamic("hud", "HUD 抬头显示", "未移植：本车 HUD 和适配路径未验证", 719),
        dynamic("hud-settings", "HUD 配置", "未移植：未接管原车 HUD", 720),
        dynamic("dashboard", "仪表盘配置", "部分实现：恢复环抱主题、封面 / 歌词、进度条、手动停车联调", 721),
        dynamic("original-hud", "原车 HUD 配置", "未移植：车型受限，不停止原车 HUD 服务", 722),
        dynamic("amap-hud", "高德导航上 HUD", "未移植：CS11_A4 分支不直接套用本车 CS11", 723),
        dynamic("original-cluster", "原生仪表配置", "未移植：原车挡位 / 警告区域共存未验证", 724),
        dynamic("gear", "挂挡音效", "未移植：真实挡位、音效资源授权和音频策略未验证", 725),
        dynamic("door", "开关门音效", "未移植：车门变化 / 开机补播和音频策略未验证", 726),
        dynamic("transfer", "车机助手", "未移植：不含远程控制、账号或公网文件传输服务", 727),
        dynamic("gesture", "侧边手势", "未移植：不申请全局无障碍或控制其他应用", 728),
        dynamic("passenger", "副驾屏开关", "未移植：不能控制副驾屏电源", 729),
        dynamic("keep-screen", "副驾屏常亮", "未移植：不持有后台唤醒锁或改屏幕设置", 730),
        dynamic("sentinel", "哨兵增强", "未移植：锁车监控、位置和车辆控制未验证", 731),
        new Entry("legacy-card", "仪表卡片配置", "仅旧布局可见；当前动态入口是否使用待核对",
                "activity_scene_assistant.xml:410"),
        new Entry("legacy-lock", "锁车音效", "仅旧布局可见；AVAS 外放未移植",
                "activity_scene_assistant.xml:790"),
        new Entry("legacy-mirror", "倒车后视镜下翻", "仅旧布局可见；后视镜控制未移植",
                "activity_scene_assistant.xml:844")
    ));
    private SceneCatalog() {}
}
