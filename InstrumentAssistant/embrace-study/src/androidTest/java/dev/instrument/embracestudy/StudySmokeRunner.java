package dev.instrument.embracestudy;

import android.app.Activity;
import android.app.Instrumentation;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.os.Bundle;
import android.os.SystemClock;
import java.io.File;
import java.io.FileOutputStream;

/** Invoked only by the emulator-guarded workspace harness. */
public final class StudySmokeRunner extends Instrumentation {
    private boolean music;
    private boolean dual;
    private boolean netease;
    private boolean neteaseLinkage;
    private boolean fuel;
    private boolean compatibility;
    private boolean projection;
    private boolean data;
    private boolean parkedTheme;
    private boolean referenceLink;
    private boolean scene;
    private boolean guide;
    @Override
    public void onCreate(Bundle arguments) {
        super.onCreate(arguments);
        music = arguments != null && "music".equals(arguments.getString("mode"));
        dual = arguments != null && "dual".equals(arguments.getString("mode"));
        netease = arguments != null && "netease".equals(arguments.getString("mode"));
        neteaseLinkage = arguments != null && "netease-linkage".equals(arguments.getString("mode"));
        fuel = arguments != null && "fuel".equals(arguments.getString("mode"));
        compatibility = arguments != null && "compatibility".equals(arguments.getString("mode"));
        projection = arguments != null && "projection".equals(arguments.getString("mode"));
        data = arguments != null && "data".equals(arguments.getString("mode"));
        parkedTheme = arguments != null && "parked-theme".equals(arguments.getString("mode"));
        referenceLink = arguments != null && "reference-link".equals(arguments.getString("mode"));
        scene = arguments != null && "scene".equals(arguments.getString("mode"));
        guide = arguments != null && "guide".equals(arguments.getString("mode"));
        start();
    }

    @Override
    public void onStart() {
        if (guide) { new NavigationGuidanceRuntimeChecks().run(this); return; }
        if (scene) { new SceneRuntimeChecks().run(this); return; }
        if (referenceLink) { new ReferenceLinkRuntimeChecks().run(this); return; }
        if (parkedTheme) { new ParkedThemeRuntimeChecks().run(this); return; }
        if (data) { new DataConnectionRuntimeChecks().run(this); return; }
        if (projection) { new ParkedProjectionRuntimeChecks().run(this); return; }
        if (compatibility) { new CarCompatibilityRuntimeChecks().run(this); return; }
        if (fuel) { new FuelRuntimeChecks().run(this); return; }
        if (neteaseLinkage) { new NetEaseLinkageChecks().run(this); return; }
        if (netease) { new NetEaseRuntimeProbe().run(this); return; }
        if (music) { new MediaRuntimeChecks().run(this); return; }
        if (dual) { new DualRuntimeChecks().run(this); return; }
        StudyActivity activity = null;
        try {
            activity = (StudyActivity) startActivitySync(new Intent(getTargetContext(), StudyActivity.class)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            StudyView view = activity.preview();
            if (view == null) throw new IllegalStateException("No study view");
            SystemClock.sleep(2000);
            runOnMainSync(() -> {
                view.setPlaying(false);
                view.setLyrics(true);
            });
            long paused = view.elapsed();
            SystemClock.sleep(200);
            if (view.elapsed() != paused || !view.isLyrics() || !view.isInset())
                throw new AssertionError("Study controls did not apply");
            runOnMainSync(() -> {
                try {
                    StudyScene scene = new StudyScene(getTargetContext().getAssets());
                    File folder = getTargetContext().getExternalFilesDir("study-screenshots");
                    if (folder == null || (!folder.isDirectory() && !folder.mkdirs()))
                        throw new IllegalStateException("No screenshot folder");
                    try {
                        save(scene, folder, "embrace-cover.png", 4000);
                        scene.setLyrics(true);
                        save(scene, folder, "embrace-lyrics.png", 12000);
                    } finally { scene.dispose(); }
                } catch (Exception failure) { throw new IllegalStateException(failure); }
            });
            Bundle result = new Bundle();
            result.putString("stream", "\n4 study runtime checks passed; emulator Canvas only, no vehicle output\n");
            finish(Activity.RESULT_OK, result);
        } catch (Throwable failure) {
            Bundle result = new Bundle();
            result.putString("stream", "\nFAIL: " + failure + "\n");
            finish(Activity.RESULT_CANCELED, result);
        } finally {
            if (activity != null) {
                StudyActivity screen = activity;
                runOnMainSync(screen::finish);
            }
        }
    }

    private static void save(StudyScene scene, File folder, String name, long now) throws Exception {
        Bitmap frame = Bitmap.createBitmap(1920, 720, Bitmap.Config.ARGB_8888);
        scene.draw(new Canvas(frame), 1920, 720, now);
        try (FileOutputStream out = new FileOutputStream(new File(folder, name))) {
            if (!frame.compress(Bitmap.CompressFormat.PNG, 100, out))
                throw new AssertionError("Screenshot compression failed");
        } finally { frame.recycle(); }
    }
}
