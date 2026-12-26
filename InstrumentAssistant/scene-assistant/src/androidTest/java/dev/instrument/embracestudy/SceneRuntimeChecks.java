package dev.instrument.embracestudy;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Instrumentation;
import android.content.Intent;
import android.graphics.Bitmap;
import android.os.Build;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.Spinner;
import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import org.json.JSONObject;

/** Real activity/editor/timer/compositor checks, synthetic inputs only, no physical output. */
public final class SceneRuntimeChecks {
    private int checks;
    private Instrumentation instrumentation;
    public void run(Instrumentation instrumentation) {
        this.instrumentation = instrumentation;
        SceneAssistantActivity page = null;
        try {
            require(Build.VERSION.SDK_INT == 28 && SimulatorGate.allowed(), "Android9 emulator only");
            String packageName = getTargetContext().getPackageName();
            boolean unified = "dev.instrument.embracestudy".equals(packageName);
            require(unified || "dev.instrument.sceneassistant".equals(packageName), "Known application ID");
            if (unified) {
                android.content.pm.PackageManager manager = getTargetContext().getPackageManager();
                List<android.content.pm.ResolveInfo> entries = manager.queryIntentActivities(
                        new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
                                .setPackage(packageName), 0);
                require(entries.size() == 1 && SceneAssistantActivity.class.getName().equals(
                        entries.get(0).activityInfo.name), "One unified launcher");
                require(manager.getPackageInfo(packageName, 0).versionCode == 178, "In-place upgrade version");
            }
            getTargetContext().getSharedPreferences("local_scene_rules_v1", 0).edit().clear().commit();
            page = launch();
            SceneAssistantActivity screen = page;
            if (unified) {
                main(() -> screen.show(2));
                Activity info = navigate(screen, R.id.scene_car_info, CarCompatibilityActivity.class);
                require(info instanceof CarCompatibilityActivity, "Same-package compatibility page");
                main(info::finish); waitForIdleSync();
                require(screen.findViewById(R.id.scene_home_dim_diagnostic) == null,
                        "Diagnosis moved into the single projection entry");
                require(screen.findViewById(R.id.scene_diagnostic) == null,
                        "No duplicate diagnostic button in the link tab");
                // v0.6.136: the simulator demo entry was removed; simulation never produced a
                // usable cluster image on the head unit.
                require(screen.findViewById(R.id.scene_simulator) == null,
                        "No simulator demo entry");
                main(() -> screen.show(0));
            }
            main(() -> require(!screen.engine().active() && screen.preview().isParkedPreview()
                    && "parked-no-song".equals(screen.preview().mediaFrame().id)
                    && !screen.preview().vehicleReference().hasSpeed(SystemClock.elapsedRealtime()),
                    "Default no data and no automatic rule execution"));
            // v0.6.139: the dead UI chip is gone; call the retained instrumentation hook directly.
            main(screen::loadFixture);
            main(() -> require(screen.preview().mediaFrame().cover != null
                    && screen.preview().mediaFrame().id.startsWith("scene-synthetic")
                    && screen.preview().isInset(), "Fixture reaches recovered theme"));
            SystemClock.sleep(3000);
            Bitmap cover = getUiAutomation().takeScreenshot();
            if (cover == null) throw new AssertionError("No compositor cover frame");
            try {
                save(cover, "场景封面.png");
                main(() -> ((Button) screen.findViewById(R.id.scene_lyrics)).performClick());
                SystemClock.sleep(1000);
                Bitmap lyrics = getUiAutomation().takeScreenshot();
                if (lyrics == null) throw new AssertionError("No compositor lyric frame");
                try {
                    save(lyrics, "场景歌词.png");
                    int differences = 0;
                    for (int y = 200; y < cover.getHeight() - 180; y += 4)
                        for (int x = 300; x < cover.getWidth() - 300; x += 4)
                            if (cover.getPixel(x, y) != lyrics.getPixel(x, y)) differences++;
                    require(differences > 100, "Actual compositor changes between cover and lyrics");
                } finally { lyrics.recycle(); }
            } finally { cover.recycle(); }
            main(() -> {
                ((Button) screen.findViewById(R.id.scene_cover)).performClick();
                require(!screen.preview().isLyrics() && !screen.engine().active(), "Manual override disarms rules");
                screen.show(1);
                ((Button) screen.findViewById(R.id.scene_add)).performClick();
                AlertDialog dialog = screen.ruleEditor();
                List<Spinner> selectors = descendants(dialog.getWindow().getDecorView(), Spinner.class);
                List<EditText> fields = descendants(dialog.getWindow().getDecorView(), EditText.class);
                if (selectors.size() != 3 || fields.size() != 3) throw new AssertionError("Editor layout changed");
                selectors.get(1).setSelection(1);
                fields.get(2).setText("1");
                dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
                require(!dialog.isShowing() && !screen.engine().active(), "Rule editor saves but does not auto arm");
                ((Button) screen.findViewById(R.id.scene_arm)).performClick();
                require(screen.findViewById(R.id.scene_inject) == null,
                        "No injection UI: the event card was removed as a dead control");
                screen.inject(new SceneRuleEngine.Event(SceneRule.Trigger.SPEED, 15, null, false));
                require(screen.engine().pendingCount() == 1 && !screen.preview().isLyrics(), "Delayed event queued via API");
            });
            SystemClock.sleep(1300);
            main(() -> require(screen.preview().isLyrics() && screen.engine().pendingCount() == 0,
                    "Foreground delayed rule changes recovered theme"));
            SceneRuleEngine.Event speed = new SceneRuleEngine.Event(SceneRule.Trigger.SPEED, 15, null, false);
            main(() -> {
                SceneRule delayed = new SceneRule("cancel", SceneRule.Trigger.SPEED, 15, "D", "",
                        5, true, SceneRule.Action.PREVIEW_CLOSE);
                screen.replaceRules(Collections.singletonList(delayed)); screen.armRules(); screen.inject(speed);
                ((Button) screen.findViewById(R.id.scene_stop)).performClick();
                require(!screen.engine().active() && screen.engine().pendingCount() == 0,
                        "Stop button clears pending work");
                screen.armRules(); screen.inject(speed);
            });
            Activity parking;
            if (unified) {
                main(() -> screen.show(2));
                parking = navigate(screen, R.id.scene_parked, ParkedProjectionActivity.class);
            } else {
                parking = startActivitySync(new Intent(getTargetContext(), ParkedProjectionActivity.class)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            }
            main(() -> require(!screen.engine().active() && screen.engine().pendingCount() == 0
                    && !((ParkedProjectionActivity) parking).output().isShowing(),
                    "Background cancels rules and does not start physical output"));
            main(parking::finish);
            main(screen::finish);
            waitForIdleSync();
            page = launch();
            SceneAssistantActivity restored = page;
            main(() -> require(!restored.engine().active() && restored.engine().pendingCount() == 0
                    && "parked-no-song".equals(restored.preview().mediaFrame().id),
                    "Reopening restores configuration only, not execution or fixtures"));
            main(() -> restored.show(2));
            int expected = unified ? 17 : 12;
            if (checks != expected || SceneCatalog.ENTRIES.size() != 22)
                throw new AssertionError("Check count or catalog mismatch");
            JSONObject facts = new JSONObject().put("android_api", 28).put("runtime_checks_passed", expected)
                    .put("application_id", getTargetContext().getPackageName()).put("synthetic_events_only", true)
                    .put("unified_application", unified).put("single_launcher_verified", unified)
                    .put("vehicle_connected", false).put("real_navigation_verified", false)
                    .put("physical_projection_started_by_rules", false).put("vehicle_control_writes", 0)
                    .put("dynamic_entries_traced", 19).put("legacy_entries_traced", 3)
                    .put("full_xiaoba_scene_parity", false).put("background_execution_enabled", false);
            try (FileOutputStream out = new FileOutputStream(new File(folder(), "scene.json"))) {
                out.write(facts.toString(2).getBytes(StandardCharsets.UTF_8));
            }
            Bundle result = new Bundle();
            result.putString("stream", "\n" + expected
                    + " scene runtime checks passed; synthetic foreground events only.\n");
            finish(Activity.RESULT_OK, result);
        } catch (Throwable failure) {
            java.io.StringWriter trace = new java.io.StringWriter();
            failure.printStackTrace(new java.io.PrintWriter(trace));
            Bundle result = new Bundle(); result.putString("stream", "\nFAIL scene: " + trace + "\n");
            finish(Activity.RESULT_CANCELED, result);
        } finally {
            if (page != null) { SceneAssistantActivity screen = page; main(screen::finish); }
        }
    }
    private SceneAssistantActivity launch() {
        return (SceneAssistantActivity) startActivitySync(new Intent(getTargetContext(), SceneAssistantActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
    }
    private Activity navigate(SceneAssistantActivity page, int buttonId, Class<? extends Activity> target) {
        Instrumentation.ActivityMonitor monitor = instrumentation.addMonitor(target.getName(), null, false);
        try {
            main(() -> ((Button) page.findViewById(buttonId)).performClick());
            Activity opened = instrumentation.waitForMonitorWithTimeout(monitor, 5000);
            if (opened == null) throw new AssertionError("Unified navigation did not open a page");
            waitForIdleSync();
            return opened;
        } finally { instrumentation.removeMonitor(monitor); }
    }
    private android.content.Context getTargetContext() { return instrumentation.getTargetContext(); }
    private Activity startActivitySync(Intent intent) { return instrumentation.startActivitySync(intent); }
    private void waitForIdleSync() { instrumentation.waitForIdleSync(); }
    private void runOnMainSync(Runnable action) { instrumentation.runOnMainSync(action); }
    private android.app.UiAutomation getUiAutomation() { return instrumentation.getUiAutomation(); }
    private void finish(int code, Bundle result) { instrumentation.finish(code, result); }
    private void main(Runnable check) {
        AtomicReference<Throwable> failure = new AtomicReference<>();
        runOnMainSync(() -> { try { check.run(); } catch (Throwable problem) { failure.set(problem); } });
        if (failure.get() != null) throw new AssertionError("Main check", failure.get());
    }
    private void require(boolean ok, String message) { if (!ok) throw new AssertionError(message); checks++; }
    private static <T extends View> List<T> descendants(View view, Class<T> type) {
        List<T> result = new ArrayList<>();
        if (type.isInstance(view)) result.add(type.cast(view));
        if (view instanceof ViewGroup)
            for (int i = 0; i < ((ViewGroup) view).getChildCount(); i++)
                result.addAll(descendants(((ViewGroup) view).getChildAt(i), type));
        return result;
    }
    private File folder() {
        File path = new File(getTargetContext().getFilesDir(), "scene-checks");
        if (!path.isDirectory() && !path.mkdirs()) throw new IllegalStateException("No evidence folder");
        return path;
    }
    private void save(Bitmap image, String name) throws Exception {
        try (FileOutputStream out = new FileOutputStream(new File(folder(), name))) {
            if (!image.compress(Bitmap.CompressFormat.PNG, 100, out)) throw new AssertionError("PNG failed");
        }
    }
}
