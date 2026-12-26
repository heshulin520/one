package dev.instrument.embracestudy;

import android.app.WallpaperManager;
import android.content.Context;
import android.graphics.Bitmap;
import android.os.Build;
import java.io.IOException;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Sets the head unit's own wallpaper (the desktop background), which is a different surface from
 * the assistant's internal backdrop. The write goes through the public {@link WallpaperManager}
 * API only.
 *
 * <p>The OEM oneOS theme stack ({@code com.geely.lib.oneosapi.theme.ThemeManager}) also exposes
 * wallpaper calls, but their binder transaction codes and parameter order are not published. This
 * class therefore <em>never</em> invokes them: it only enumerates the method signatures as
 * evidence, so a later version can bind the exact one after a real-car run confirms it. Guessing a
 * transaction against the theme service could replace a user's theme with no way back.</p>
 */
final class VehicleWallpaper {

    enum Result {
        /** The system accepted the picture; the launcher should show it after its next redraw. */
        APPLIED,
        /** This build reports no wallpaper service, or the manager refuses the write entirely. */
        UNSUPPORTED,
        /** A device policy or the OEM build forbids changing the wallpaper. */
        NOT_ALLOWED,
        /** Nothing was selected to apply. */
        NO_PICTURE,
        /** The write was attempted and failed; the old wallpaper is unchanged. */
        FAILED
    }

    static final String THEME_MANAGER = "com.geely.lib.oneosapi.theme.ThemeManager";
    static final String THEME_SERVICE = "com.geely.lib.oneosapi.theme.IThemeService$Stub";
    /** Cap on reported OEM methods, so one hostile class cannot bloat the evidence block. */
    static final int MAX_METHODS = 24;

    private VehicleWallpaper() { }

    /** Applies {@code picture} as the system wallpaper. Never throws. */
    static Result apply(Context context, Bitmap picture) {
        if (context == null || picture == null || picture.isRecycled()) return Result.NO_PICTURE;
        WallpaperManager manager;
        try {
            manager = WallpaperManager.getInstance(context);
        } catch (RuntimeException unavailable) {
            return Result.UNSUPPORTED;
        }
        if (manager == null) return Result.UNSUPPORTED;
        try {
            if (!manager.isWallpaperSupported()) return Result.UNSUPPORTED;
        } catch (RuntimeException unavailable) {
            // Some OEM builds throw here while still accepting a write; let the write decide.
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            try {
                if (!manager.isSetWallpaperAllowed()) return Result.NOT_ALLOWED;
            } catch (RuntimeException unavailable) {
                // Same reasoning: fall through to the authoritative write.
            }
        }
        try {
            manager.setBitmap(picture);
            return Result.APPLIED;
        } catch (SecurityException denied) {
            return Result.NOT_ALLOWED;
        } catch (IOException failed) {
            return Result.FAILED;
        } catch (RuntimeException failed) {
            return Result.FAILED;
        }
    }

    /**
     * Read-only report: whether the public path works, the size the launcher asks for, and which
     * wallpaper methods the OEM theme API advertises. No OEM method is called.
     */
    static String evidence(Context context) {
        StringBuilder out = new StringBuilder();
        WallpaperManager manager = null;
        try {
            manager = WallpaperManager.getInstance(context);
        } catch (RuntimeException unavailable) {
            out.append("system_wallpaper=unavailable");
        }
        if (manager != null) {
            out.append("system_wallpaper=").append(supported(manager));
            out.append("; desired=").append(manager.getDesiredMinimumWidth())
                    .append('x').append(manager.getDesiredMinimumHeight());
            try {
                out.append("; set_allowed=").append(manager.isSetWallpaperAllowed());
            } catch (RuntimeException unavailable) {
                out.append("; set_allowed=unknown");
            }
            try {
                if (manager.getWallpaperInfo() != null) out.append("; live_wallpaper=true");
            } catch (RuntimeException unavailable) {
                // Attendance of a live wallpaper is optional evidence.
            }
        }
        out.append("; oneos_theme=").append(themeSurface(context));
        out.append("; oem_wallpaper_calls_invoked=0");
        return out.toString();
    }

    private static String supported(WallpaperManager manager) {
        try {
            return manager.isWallpaperSupported() ? "ok" : "unsupported";
        } catch (RuntimeException unavailable) {
            return "unknown";
        }
    }

    /** Describes which OEM theme classes are loadable and which wallpaper methods they expose. */
    static String themeSurface(Context context) {
        List<String> found = new ArrayList<>();
        List<String> methods = new ArrayList<>();
        for (String name : new String[] { THEME_MANAGER, THEME_SERVICE }) {
            Class<?> type = load(name, context);
            if (type == null) continue;
            found.add(simple(name));
            for (Method method : type.getDeclaredMethods()) {
                if (methods.size() >= MAX_METHODS) break;
                String lower = method.getName().toLowerCase(Locale.ROOT);
                if (!lower.contains("wallpaper")) continue;
                methods.add(signature(method));
            }
        }
        if (found.isEmpty()) return "absent";
        return found + (methods.isEmpty() ? "/no_wallpaper_methods" : "/" + methods);
    }

    private static String signature(Method method) {
        StringBuilder out = new StringBuilder(method.getName()).append('(');
        Class<?>[] parameters = method.getParameterTypes();
        for (int i = 0; i < parameters.length; i++) {
            if (i > 0) out.append(',');
            out.append(parameters[i].getSimpleName());
        }
        return out.append(')').toString();
    }

    private static String simple(String name) {
        int dot = name.lastIndexOf('.');
        return dot < 0 ? name : name.substring(dot + 1);
    }

    static Class<?> load(String name, Context context) {
        ClassLoader[] loaders = new ClassLoader[] {
                ClassLoader.getSystemClassLoader(),
                context == null ? null : context.getClassLoader(),
                VehicleWallpaper.class.getClassLoader(),
                null
        };
        for (ClassLoader loader : loaders) {
            try {
                return Class.forName(name, false, loader);
            } catch (ClassNotFoundException absent) {
                // Try the next loader; oneOS classes live in the OEM framework, not in this APK.
            } catch (LinkageError broken) {
                return null;
            }
        }
        return null;
    }
}
