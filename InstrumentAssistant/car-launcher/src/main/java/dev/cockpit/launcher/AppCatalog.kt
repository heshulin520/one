package dev.cockpit.launcher

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import java.text.Collator
import java.util.Locale

object AppCatalog {
    fun load(context: Context): List<LaunchableApp> {
        val manager = context.packageManager
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val collator = Collator.getInstance(Locale.CHINA)
        @Suppress("DEPRECATION")
        return manager.queryIntentActivities(intent, 0)
            .filter { it.activityInfo.packageName != context.packageName && it.activityInfo.enabled &&
                it.activityInfo.exported && it.activityInfo.applicationInfo.enabled }
            .map { LaunchableApp(ComponentName(it.activityInfo.packageName, it.activityInfo.name)
                .flattenToString(), it.activityInfo.packageName, it.loadLabel(manager).toString(),
                it.activityInfo.applicationInfo.flags and ApplicationInfo.FLAG_SYSTEM != 0) }
            .distinctBy { it.component }
            .sortedWith { first, second ->
                collator.compare(first.label, second.label)
                    .takeIf { it != 0 } ?: first.component.compareTo(second.component)
            }
    }

    fun intent(app: LaunchableApp): Intent = Intent(Intent.ACTION_MAIN)
        .addCategory(Intent.CATEGORY_LAUNCHER)
        .setComponent(ComponentName.unflattenFromString(app.component))
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
}
