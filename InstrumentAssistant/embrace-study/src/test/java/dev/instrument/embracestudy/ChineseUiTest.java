package dev.instrument.embracestudy;

import static org.junit.Assert.*;
import android.content.Context;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.TextView;
import java.lang.reflect.Field;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, qualifiers = "en-rUS")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class ChineseUiTest {
    @Test public void defaultResourcesRemainChineseOnEnglishEmulator() throws Exception {
        Context context = RuntimeEnvironment.getApplication();
        for (Field field : R.string.class.getDeclaredFields()) {
            String text = context.getString(field.getInt(null));
            assertTrue(field.getName() + ": " + text, hasChinese(text));
        }
        assertEquals("模拟仪表已开启：显示屏 7 / 1920×720",
                context.getString(R.string.cluster_output_active, 7));
        assertTrue(context.getString(R.string.media_status, "中文歌名").endsWith("中文歌名"));
    }

    @Test public void singleScreenChineseControlsDoNotResizeInstrument() {
        try (ActivityController<StudyActivity> controller = Robolectric.buildActivity(StudyActivity.class).setup()) {
            StudyActivity activity = controller.get();
            View root = activity.findViewById(android.R.id.content);
            layout(root);
            int height = activity.preview().getHeight();
            int top = activity.preview().getTop();
            assertChineseLabels(root);
            findButton(root, "歌词").performClick();
            assertTrue(activity.preview().isLyrics());
            assertNotNull(findButton(root, "封面"));
            findButton(root, "暂停演示").performClick();
            assertFalse(activity.preview().isPlaying());
            assertNotNull(findButton(root, "播放演示"));
            layout(root);
            assertEquals(height, activity.preview().getHeight());
            assertEquals(top, activity.preview().getTop());
        }
    }

    @Test public void dualScreenControlsKeepChineseAndVehicleOutputLocked() {
        try (ActivityController<DualScreenActivity> controller =
                Robolectric.buildActivity(DualScreenActivity.class).setup()) {
            DualScreenActivity activity = controller.get();
            View root = activity.findViewById(android.R.id.content);
            layout(root);
            assertChineseLabels(root);
            findButton(root, "歌词").performClick();
            assertTrue(activity.primary().isLyrics());
            findButton(root, "关闭模拟仪表").performClick();
            assertEquals(activity.getString(R.string.cluster_output_stopped), activity.output().message());
            assertNotNull(findButton(root, "开启模拟仪表"));
            assertFalse(activity.output().start(null, activity.primary()));
            assertEquals(activity.getString(R.string.cluster_output_locked), activity.output().message());
            assertEquals(-1, activity.output().displayId());
        }
    }

    @Test public void offlineStatusAndAccessibilityAreChinese() throws Exception {
        Context context = RuntimeEnvironment.getApplication();
        assertEquals("离线演示", context.getString(R.string.offline));
        String waiting = context.getString(R.string.media_session_waiting);
        assertTrue(waiting.contains("QQ"));
        assertTrue(waiting.contains("网易云"));
        assertTrue(waiting.contains("椒盐"));
        assertTrue(waiting.contains("汽水"));
        StudyView preview = new StudyView(context);
        try {
            assertTrue(hasChinese(preview.getContentDescription().toString()));
            assertTrue(preview.getContentDescription().toString().contains("未接入车辆"));
        } finally { preview.dispose(); }
    }

    private static void layout(View view) {
        view.measure(View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(720, View.MeasureSpec.EXACTLY));
        view.layout(0, 0, 1920, 720);
    }

    private static boolean hasChinese(String text) {
        return text.codePoints().anyMatch(code -> Character.UnicodeScript.of(code) == Character.UnicodeScript.HAN);
    }

    private static void assertChineseLabels(View view) {
        if (view instanceof TextView) {
            String text = ((TextView) view).getText().toString();
            if (!text.isEmpty()) assertTrue("Non-Chinese UI label: " + text, hasChinese(text));
        }
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) assertChineseLabels(group.getChildAt(i));
        }
    }

    private static Button findButton(View view, String text) {
        if (view instanceof Button && text.contentEquals(((Button) view).getText())) return (Button) view;
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                Button found = findButton(group.getChildAt(i), text);
                if (found != null) return found;
            }
        }
        return null;
    }
}
