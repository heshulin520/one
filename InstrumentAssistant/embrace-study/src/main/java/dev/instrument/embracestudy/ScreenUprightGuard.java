package dev.instrument.embracestudy;

import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.database.ContentObserver;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;
import android.view.Surface;

/**
 * 内置屏被车机转成 180°（上下颠倒）时把显示方向锁回正向，并持续看守。
 *
 * <p>这台车机的系统组件会把 {@code accelerometer_rotation} 自己改回 {@code 1}，自动旋转随后
 * 把内置屏翻到 {@code rotation=2}，所以「启动时纠正一次」并不够 —— 实测装完启动后是 0/0，
 * 过一会儿又变回 1/2。因此这里做两件事：
 *
 * <ol>
 *   <li>{@link #enforce} 幂等锁定：只有当前值不对才写回 {@code 0/0}。</li>
 *   <li>{@link #watch} 注册 {@link ContentObserver}，任一开关被系统改动就立刻抢回来，带
 *       1.2 秒防抖，避免自己写入触发的回调形成死循环。</li>
 * </ol>
 *
 * <p>边界：只改显示设置，不接触车辆接口、不发送任何车辆控制指令、不写车辆信号；
 * 没有 WRITE_SETTINGS 时静默降级，绝不因为这件事影响投屏主流程。
 */
final class ScreenUprightGuard {

    /** 防抖窗口：系统连续改写时不要每一次都跟它抢，避免设置风暴。 */
    private static final long DEBOUNCE_MS = 1200;

    private static ContentObserver observer;

    private ScreenUprightGuard() {
    }

    /** 在后台线程做一次自检，避免在主线程碰 ContentProvider。 */
    static void enforceAsync(final Context context) {
        final Context app = context.getApplicationContext();
        Thread worker = new Thread(new Runnable() {
            @Override public void run() {
                try {
                    enforce(app);
                } catch (Throwable ignored) {
                    // 没有 WRITE_SETTINGS 或被系统拒绝时静默放弃。
                }
            }
        }, "screen-upright-guard");
        worker.setDaemon(true);
        worker.start();
    }

    /** 开始持续看守。重复调用无副作用；没有写入权限时不注册（注册了也纠不回来）。 */
    static void watch(Context context) {
        if (observer != null) return;
        final Context app = context.getApplicationContext();
        if (!canWrite(app)) return;
        final Handler handler = new Handler(Looper.getMainLooper());
        observer = new ContentObserver(handler) {
            private long lastCorrection;

            @Override public void onChange(boolean selfChange) { onChange(selfChange, null); }

            @Override public void onChange(boolean selfChange, Uri uri) {
                long now = SystemClock.elapsedRealtime();
                if (now - lastCorrection < DEBOUNCE_MS) return;
                lastCorrection = now;
                // 让系统这次写入先落地，再判断是否真的需要抢回来。
                handler.postDelayed(() -> {
                    try {
                        enforce(app);
                    } catch (Throwable ignored) {
                        // 权限被收回时安静退出，不影响投屏。
                    }
                }, 300);
            }
        };
        ContentResolver resolver = app.getContentResolver();
        try {
            resolver.registerContentObserver(
                    Settings.System.getUriFor(Settings.System.ACCELEROMETER_ROTATION), false, observer);
            resolver.registerContentObserver(
                    Settings.System.getUriFor(Settings.System.USER_ROTATION), false, observer);
        } catch (RuntimeException unsupported) {
            observer = null;
        }
    }

    /** @return true 表示当前两个方向开关都已经是正向锁定值。 */
    static boolean isUpright(Context context) {
        try {
            int accelerometer = Settings.System.getInt(context.getContentResolver(),
                    Settings.System.ACCELEROMETER_ROTATION, 0);
            int rotation = Settings.System.getInt(context.getContentResolver(),
                    Settings.System.USER_ROTATION, Surface.ROTATION_0);
            return accelerometer == 0 && rotation == Surface.ROTATION_0;
        } catch (Throwable unreadable) {
            return false;
        }
    }

    static boolean canWrite(Context context) {
        try {
            return Settings.System.canWrite(context);
        } catch (Throwable unsupported) {
            return false;
        }
    }

    /**
     * @return true 表示本次真的写入了纠正值；已经是正向则不写。
     */
    static boolean enforce(Context context) {
        if (!canWrite(context)) return false;
        if (isUpright(context)) return false;
        // 自动旋转开着时车机没有可用重力方向，会取默认值把屏翻回去，所以两个开关一起锁。
        Settings.System.putInt(context.getContentResolver(),
                Settings.System.ACCELEROMETER_ROTATION, 0);
        Settings.System.putInt(context.getContentResolver(),
                Settings.System.USER_ROTATION, Surface.ROTATION_0);
        return true;
    }

    /** 打开系统的"修改系统设置"授权页，让用户允许写入方向开关。 */
    static boolean openSettings(Context context) {
        try {
            Intent intent = new Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS,
                    Uri.parse("package:" + context.getPackageName()));
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            context.startActivity(intent);
            return true;
        } catch (RuntimeException unavailable) {
            return false;
        }
    }
}
