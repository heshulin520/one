package dev.instrument.embracestudy;

import static org.junit.Assert.*;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.widget.Button;
import java.util.List;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowActivity;
import static org.robolectric.Shadows.shadowOf;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class UnifiedEntryTest {
    @Test public void originalPackageHasExactlyOneUnifiedLauncher() {
        android.app.Application app = RuntimeEnvironment.getApplication();
        assertEquals("dev.instrument.embracestudy", app.getPackageName());
        List<ResolveInfo> entries = app.getPackageManager().queryIntentActivities(
                new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
                        .setPackage(app.getPackageName()), 0);
        assertEquals(1, entries.size());
        assertEquals(SceneAssistantActivity.class.getName(), entries.get(0).activityInfo.name);
    }

    @Test public void launchDoesNotInventMusicOrVehicleData() {
        try (ActivityController<SceneAssistantActivity> page =
                Robolectric.buildActivity(SceneAssistantActivity.class).setup()) {
            assertEquals("parked-no-song", page.get().preview().mediaFrame().id);
            assertFalse(page.get().engine().active());
            assertFalse(page.get().preview().vehicleReference().hasSpeed(0));
            assertTrue(page.get().preview().isInset());
            // v0.6.133: description + media status + traffic note flow left-to-right in a
            // WrapRowLayout and wrap onto a second line when they do not fit — no horizontal
            // scroller any more. Segments are no longer forced single-line.
            WrapRowLayout notice = page.get().themeNotice();
            assertNotNull("theme notice row must exist", notice);
            assertEquals("flow notice has 5 segments (text/dot/status/dot/text)",
                    5, notice.getChildCount());
            // A narrow measure must push children onto more than one row; a wide measure must
            // keep them on one. This locks the "wrap to second line" behaviour without pixels.
            int count = notice.getChildCount();
            for (int i = 0; i < count; i++) {
                android.view.ViewGroup.LayoutParams p = notice.getChildAt(i).getLayoutParams();
                p.width = 120;
                p.height = 24;
            }
            int measureWidth = android.view.View.MeasureSpec.makeMeasureSpec(300,
                    android.view.View.MeasureSpec.EXACTLY);
            int measureHeight = android.view.View.MeasureSpec.makeMeasureSpec(0,
                    android.view.View.MeasureSpec.UNSPECIFIED);
            notice.measure(measureWidth, measureHeight);
            assertTrue("narrow width must wrap notice onto a second row",
                    notice.rowCount() > 1);
            // v0.6.193: all theme-skin cards and design-plugin controls are removed.
            String homeText = collectText(page.get().getWindow().getDecorView());
            for (String banned : new String[] {"主题皮肤", "设计插件", "明日香二号姬",
                    "自动适配", "节日盛装", "运动撞色", "极简留白",
                    "媒体连接", "重新识别播放器", "断开音乐",
                    "授权读取媒体信息", "音频律动授权"}) {
                assertFalse("home must not show removed label: " + banned,
                        homeText.contains(banned));
            }
        }
    }

    private static String collectText(android.view.View view) {
        StringBuilder out = new StringBuilder();
        if (view instanceof android.widget.TextView) {
            out.append(((android.widget.TextView) view).getText()).append('\n');
        }
        if (view instanceof android.view.ViewGroup) {
            android.view.ViewGroup group = (android.view.ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                out.append(collectText(group.getChildAt(i)));
            }
        }
        return out.toString();
    }

    @Test public void projectionAndDataButtonsStayInsideTheInstrumentApp() {
        try (ActivityController<SceneAssistantActivity> page =
                Robolectric.buildActivity(SceneAssistantActivity.class).setup()) {
            page.get().show(2);
            ShadowActivity activity = shadowOf(page.get());
            // The link tab no longer carries a second copy of these entries.
            assertNull(page.get().findViewById(R.id.scene_parked));
            assertNull(page.get().findViewById(R.id.scene_direct_projection));
            assertNull(page.get().findViewById(R.id.scene_diagnostic));
            assertNull("diagnosis is no longer a separate home button",
                    page.get().findViewById(R.id.scene_home_dim_diagnostic));
            // v0.6.143: three channels, each opens the same page with a distinct mode extra.
            ((Button) page.get().findViewById(R.id.scene_home_direct_projection)).performClick();
            android.content.Intent direct = activity.getNextStartedActivity();
            assertEquals(OneTapProjectionActivity.class.getName(),
                    direct.getComponent().getClassName());
            assertEquals("official direct sets the direct mode",
                    OneTapProjectionActivity.MODE_DIRECT,
                    direct.getStringExtra(OneTapProjectionActivity.EXTRA_PROJECTION_MODE));
            ((Button) page.get().findViewById(R.id.scene_home_projection)).performClick();
            android.content.Intent dim = activity.getNextStartedActivity();
            assertEquals(OneTapProjectionActivity.class.getName(),
                    dim.getComponent().getClassName());
            assertEquals("Xiaoba DIM sets the dim mode",
                    OneTapProjectionActivity.MODE_XIAOBA_DIM,
                    dim.getStringExtra(OneTapProjectionActivity.EXTRA_PROJECTION_MODE));
            ((Button) page.get().findViewById(R.id.scene_home_light_projection)).performClick();
            android.content.Intent light = activity.getNextStartedActivity();
            assertEquals(OneTapProjectionActivity.class.getName(),
                    light.getComponent().getClassName());
            assertEquals("light DIM sets the light mode",
                    OneTapProjectionActivity.MODE_LIGHT,
                    light.getStringExtra(OneTapProjectionActivity.EXTRA_PROJECTION_MODE));
            assertFalse(page.get().engine().active());
        }
    }

    @Test public void homeCommandDeckGroupsUniqueEntriesWithoutDuplicates() {
        try (ActivityController<SceneAssistantActivity> page =
                Robolectric.buildActivity(SceneAssistantActivity.class).setup()) {
            int[] uniqueIds = {R.id.scene_home_projection, R.id.scene_home_direct_projection,
                    R.id.scene_home_light_projection,
                    R.id.scene_tab_theme, R.id.scene_tab_tasks, R.id.scene_tab_link};
            assertNull("diagnosis lives inside the projection page",
                    page.get().findViewById(R.id.scene_home_dim_diagnostic));
            // v0.6.136: simulation/debug entries are gone from the home deck.
            assertNull("no dual-screen simulation entry",
                    page.get().findViewById(R.id.scene_home_second_window));
            // v0.6.143: all three channels are real home buttons, not debug entries.
            assertNotNull("official direct channel is back",
                    page.get().findViewById(R.id.scene_home_direct_projection));
            assertNotNull("light DIM channel is present",
                    page.get().findViewById(R.id.scene_home_light_projection));
            for (int id : uniqueIds) assertNotNull("home deck lost id " + id,
                    page.get().findViewById(id));
            // v0.6.140: preview switches and projection share one first card, split left/right.
            android.view.View cover = page.get().findViewById(R.id.scene_cover);
            android.view.ViewGroup quickRow = (android.view.ViewGroup) cover.getParent().getParent();
            android.view.ViewGroup quickCard = (android.view.ViewGroup) quickRow.getParent();
            android.view.ViewGroup root = (android.view.ViewGroup) quickCard.getParent();
            assertEquals("only the title and notice precede the combined card",
                    2, root.indexOfChild(quickCard));
            android.view.ViewGroup projectionGroup = (android.view.ViewGroup)
                    page.get().findViewById(R.id.scene_home_projection).getParent();
            assertSame("preview and projection must be in the same row",
                    quickRow, projectionGroup.getParent());
            assertEquals("two logical groups in the combined card", 2, quickRow.getChildCount());
            assertEquals("cover/lyrics share the left group",
                    2, ((android.view.ViewGroup) cover.getParent()).getChildCount());
            assertEquals("three channels share the right group",
                    3, projectionGroup.getChildCount());
            assertSame("all channels sit in the right group",
                    projectionGroup, page.get().findViewById(R.id.scene_home_direct_projection)
                            .getParent());
            assertSame("light channel sits in the right group",
                    projectionGroup, page.get().findViewById(R.id.scene_home_light_projection)
                            .getParent());
            assertFalse("the gated rehearsal-material chip must not be on any tab",
                    hasButtonText(root, "加载演练素材"));
            android.view.ViewGroup tabs = (android.view.ViewGroup)
                    page.get().findViewById(R.id.scene_tab_theme).getParent();
            assertEquals("功能分区只有主题/任务/接口联调三页", 3, tabs.getChildCount());
            page.get().show(2);
            assertNull("projection must not be duplicated in the link tab",
                    page.get().findViewById(R.id.scene_parked));
            assertNull("diagnostic must not be duplicated in the link tab",
                    page.get().findViewById(R.id.scene_diagnostic));
            assertNotNull(page.get().findViewById(R.id.scene_car_info));
            assertNotNull(page.get().findViewById(R.id.scene_wallpaper_next));
        }
    }

    @Test public void commandDeckChipsFillTheCardWidthWithoutCenteredGutters() {
        try (ActivityController<SceneAssistantActivity> page =
                Robolectric.buildActivity(SceneAssistantActivity.class).setup()) {
            int[] ids = {R.id.scene_tab_theme, R.id.scene_tab_tasks, R.id.scene_tab_link};
            for (int id : ids) {
                Button chip = page.get().findViewById(id);
                android.widget.LinearLayout.LayoutParams params =
                        (android.widget.LinearLayout.LayoutParams) chip.getLayoutParams();
                assertEquals("fixed-width chip leaves dead side space", 0, params.width);
                assertEquals("chip must share the row evenly", 1f, params.weight, 0.001f);
            }
            // v0.6.127 compact captions: captions keep an 11sp floor and 2dp vertical padding
            // so description text steals less deck height from the live preview.
            int twoDp = Math.round(2f * page.get().getResources().getDisplayMetrics().density);
            Button projection = page.get().findViewById(R.id.scene_home_projection);
            // v0.6.143: three equal-weight channel chips, no fixed-width bounded chip + hint.
            android.widget.LinearLayout.LayoutParams projectionParams =
                    (android.widget.LinearLayout.LayoutParams) projection.getLayoutParams();
            assertEquals("projection channels fill the group evenly",
                    1f, projectionParams.weight, 0.001f);
            assertEquals("projection channel keeps no fixed width", 0, projectionParams.width);
            Button direct = page.get().findViewById(R.id.scene_home_direct_projection);
            android.widget.LinearLayout.LayoutParams directParams =
                    (android.widget.LinearLayout.LayoutParams) direct.getLayoutParams();
            assertEquals("direct and full DIM share equal weight",
                    projectionParams.weight, directParams.weight, 0.001f);
            Button light = page.get().findViewById(R.id.scene_home_light_projection);
            android.widget.LinearLayout.LayoutParams lightParams =
                    (android.widget.LinearLayout.LayoutParams) light.getLayoutParams();
            assertEquals("light DIM shares equal weight with the other channels",
                    projectionParams.weight, lightParams.weight, 0.001f);
            assertEquals("light DIM keeps no fixed width", 0, lightParams.width);
            android.view.ViewGroup projectionRow = (android.view.ViewGroup) projection.getParent();
            assertEquals("the three projection channels share the row",
                    3, projectionRow.getChildCount());
            assertSame("direct chip sits next to the DIM chip", projectionRow, direct.getParent());
            assertSame("light chip sits in the same row", projectionRow, light.getParent());
            android.widget.LinearLayout.LayoutParams projectionGroupParams =
                    (android.widget.LinearLayout.LayoutParams) projectionRow.getLayoutParams();
            assertEquals("right group shares the combined row instead of stretching full width",
                    0, projectionGroupParams.width);
            assertTrue("right group needs a positive weight", projectionGroupParams.weight > 0f);

            // v0.6.128 slimmer chips: equal weight/MATCH_PARENT stays, but gutters widen to
            // 10dp and the row is inset 12dp so each button takes a smaller width share.
            int tenDp = Math.round(10f * page.get().getResources().getDisplayMetrics().density);
            int twelveDp = Math.round(12f * page.get().getResources().getDisplayMetrics().density);
            assertEquals("chip horizontal gutter must be 10dp",
                    tenDp, ((android.widget.LinearLayout.LayoutParams)
                            page.get().findViewById(R.id.scene_home_projection)
                                    .getLayoutParams()).leftMargin);
            android.view.ViewGroup quickRow = (android.view.ViewGroup) projectionRow.getParent();
            assertEquals("combined row must be inset 12dp on each side",
                    twelveDp, ((android.widget.LinearLayout.LayoutParams)
                            quickRow.getLayoutParams()).leftMargin);
            assertEquals(twelveDp, ((android.widget.LinearLayout.LayoutParams)
                    quickRow.getLayoutParams()).rightMargin);

            // v0.6.131 clean card base: the card must be a solid neutral near-black so busy
            // wallpaper colours cannot bleed through behind the chips and text.
            android.view.View cardView = (android.view.View) quickRow.getParent();
            android.graphics.drawable.GradientDrawable cardSurface =
                    (android.graphics.drawable.GradientDrawable) cardView.getBackground();
            int cardColour = cardSurface.getColor().getDefaultColor();
            assertEquals("card base must be fully opaque", 0xff,
                    android.graphics.Color.alpha(cardColour));
            assertTrue("card base must be near-black",
                    android.graphics.Color.red(cardColour) <= 16
                            && android.graphics.Color.green(cardColour) <= 16
                            && android.graphics.Color.blue(cardColour) <= 16);
            assertEquals("card base must be neutral (no colour cast)",
                    android.graphics.Color.red(cardColour),
                    android.graphics.Color.blue(cardColour));

            // v0.6.141 compact control deck: chips are 40dp (down from 44) and the card chrome
            // is 2dp top/bottom with a 2dp inter-card gap, so the elastic preview keeps more of
            // the panel. Horizontal gutter/inset and the 11sp caption floor stay untouched.
            int fortyDp = Math.round(40f * page.get().getResources().getDisplayMetrics().density);
            assertEquals("chip height compacted to 40dp", fortyDp,
                    projection.getLayoutParams().height);
            assertEquals("card vertical padding compacted to 2dp", twoDp, cardView.getPaddingTop());
            assertEquals("card vertical padding compacted to 2dp", twoDp,
                    cardView.getPaddingBottom());
            assertEquals("inter-card gap compacted to 2dp", twoDp,
                    ((android.widget.LinearLayout.LayoutParams) cardView.getLayoutParams()).bottomMargin);

            // The instrument preview is the only elastic view in the theme tab: it keeps a
            // zero fixed height and a positive weight so every reclaimed dp becomes picture.
            StudyView preview = page.get().findViewById(R.id.scene_preview);
            assertNotNull(preview);
            android.widget.LinearLayout.LayoutParams previewParams =
                    (android.widget.LinearLayout.LayoutParams) preview.getLayoutParams();
            assertEquals("preview keeps no fixed height", 0, previewParams.height);
            assertTrue("preview takes all reclaimed panel height", previewParams.weight > 0f);

            // v0.6.132 pure-black backdrop: the wallpaper scrim must be fully opaque black so
            // the title area and the gaps between cards carry no wallpaper hue.
            int scrim = ((WallpaperDrawable) page.get().backdrop()).scrim();
            assertEquals("backdrop scrim must be fully opaque", 0xff,
                    android.graphics.Color.alpha(scrim));
            assertEquals("backdrop scrim must be pure black", 0xff000000, scrim);
        }
    }

    @Test public void oldPreviewIsInternalAndUpgradeCodeIncreases() throws Exception {
        android.app.Application app = RuntimeEnvironment.getApplication();
        PackageManager manager = app.getPackageManager();
        // Bumped with the 2026-12-22 build: all three projection channels are now independent
        // home buttons — official direct (classic Presentation), Xiaoba DIM full and Xiaoba DIM
        // light — each opening the same confirmation page with a mode extra. Build 141 compacted
        // the control deck vertically.
        assertEquals(205, manager.getPackageInfo(app.getPackageName(), 0).versionCode);
        assertFalse(manager.getActivityInfo(new android.content.ComponentName(app, StudyActivity.class), 0).exported);
        assertEquals("仪表助手（测试）", app.getString(R.string.app_name));
    }
    @Test public void homeProjectionEntryDoesNotAutostartOrGuessDisplayAndRetainsManualConfirmation() throws Exception {
        try (ActivityController<SceneAssistantActivity> page =
                Robolectric.buildActivity(SceneAssistantActivity.class).setup()) {
            Button button = page.get().findViewById(R.id.scene_home_projection);
            assertNotNull(button);
            assertEquals("DIM 投屏", button.getText().toString());
            // v0.6.188: no legacy app name in any instrument/projection UI string.
            android.app.Application app = RuntimeEnvironment.getApplication();
            assertEquals("DIM 投屏", app.getString(R.string.one_tap_title_xiaoba_dim));
            assertEquals("DIM 完整通道", app.getString(R.string.one_tap_confirm_xiaoba_dim));
            assertTrue(app.getString(R.string.one_tap_notice_xiaoba_dim).startsWith("DIM 完整通道"));
            assertTrue(app.getString(R.string.projection_mode_official).startsWith("DIM·完整"));
            assertTrue(app.getString(R.string.projection_mode_dim_light).startsWith("DIM·轻量"));
            for (java.io.File xml : new java.io.File[] {
                    new java.io.File("src/main/res/values/strings.xml"),
                    new java.io.File("../scene-assistant/src/main/res/values/scene_strings.xml"),
                    new java.io.File("../vehicle-diagnostics/src/main/res/values/strings.xml")}) {
                String content = new String(java.nio.file.Files.readAllBytes(xml.toPath()),
                        java.nio.charset.StandardCharsets.UTF_8);
                assertFalse("No legacy name in UI resources: " + xml, content.contains("小八"));
            }
            assertNull(shadowOf(page.get()).getNextStartedActivity());
            button.performClick();
            Intent intent = shadowOf(page.get()).getNextStartedActivity();
            // The DIM channel opens the minimal confirmation page with a mode extra — never the
            // debug config matrix, and never a channel/display override beyond the mode itself.
            assertEquals(OneTapProjectionActivity.class.getName(), intent.getComponent().getClassName());
            assertEquals("DIM chip selects the Xiaoba DIM channel",
                    OneTapProjectionActivity.MODE_XIAOBA_DIM,
                    intent.getStringExtra(OneTapProjectionActivity.EXTRA_PROJECTION_MODE));
            assertFalse(page.get().engine().active());
        }
    }

    @Test public void simulationEntriesAreNotOnTheHomeDeck() {
        try (ActivityController<SceneAssistantActivity> page =
                Robolectric.buildActivity(SceneAssistantActivity.class).setup()) {
            assertNull("no dual-screen simulation entry",
                    page.get().findViewById(R.id.scene_home_second_window));
            // v0.6.143: all three channels are real projection buttons, not debug entries.
            assertNotNull("official direct channel is back",
                    page.get().findViewById(R.id.scene_home_direct_projection));
            assertNotNull("light DIM channel is back",
                    page.get().findViewById(R.id.scene_home_light_projection));
            assertNull(shadowOf(page.get()).getNextStartedActivity());
            page.get().show(2);
            assertNull("no simulator demo entry in the link tab",
                    page.get().findViewById(R.id.scene_simulator));
            assertFalse(page.get().engine().active());
        }
    }

    @Test public void oneTapPageStartsOfficialDimProjectionWithoutConfirmation() {
        try (ActivityController<OneTapProjectionActivity> page =
                Robolectric.buildActivity(OneTapProjectionActivity.class).setup()) {
            OneTapProjectionActivity activity = page.get();
            assertNotNull(activity.findViewById(R.id.one_tap_status));
            assertNotNull(activity.findViewById(R.id.one_tap_stop));
            assertNotNull("DIM diagnosis is integrated on the same page",
                    activity.findViewById(R.id.one_tap_dim_diagnostic));
            assertNull("no experiment button", activity.findViewById(R.id.projection_experiment));
            assertNull("no channel radios", activity.findViewById(R.id.projection_mode_official));
            assertNull("no parked confirmation dialog", activity.confirmation());
            assertEquals(ParkedProjectionOutput.MODE_OFFICIAL_DIM, activity.output().activationMode());
            // v0.6.144: the three controls the driver asked back are on the projection page itself,
            // not behind a config submenu. Cover/lyrics switch, and the navigation-card position
            // (turn banner + traffic light), which is the instrument position adjustment.
            assertNotNull("cover/lyrics switch on projection page",
                    activity.findViewById(R.id.one_tap_lyrics_toggle));
            assertNotNull("navigation card X slider", activity.findViewById(R.id.navigation_position_x));
            assertNotNull("navigation card Y slider", activity.findViewById(R.id.navigation_position_y));
            assertNotNull("navigation card move buttons", activity.findViewById(R.id.navigation_position_left));
            assertNotNull("navigation card reset", activity.findViewById(R.id.navigation_position_reset));
            assertNotNull("navigation position label", activity.findViewById(R.id.one_tap_navigation_position));
        }
        // v0.6.143: the light DIM extra selects the light activation chain on the same page.
        Intent lightIntent = new Intent(RuntimeEnvironment.getApplication(),
                OneTapProjectionActivity.class)
                .putExtra(OneTapProjectionActivity.EXTRA_PROJECTION_MODE,
                        OneTapProjectionActivity.MODE_LIGHT);
        try (ActivityController<OneTapProjectionActivity> lightPage =
                Robolectric.buildActivity(OneTapProjectionActivity.class, lightIntent).setup()) {
            assertEquals(ParkedProjectionOutput.MODE_DIM_LIGHT,
                    lightPage.get().activationMode());
            assertNull("light mode starts without confirmation",
                    lightPage.get().confirmation());
        }
    }

    @Test public void projectionPageControlsAdjustCoverAndInstrumentPosition() {
        android.content.Context context = RuntimeEnvironment.getApplication();
        context.getSharedPreferences(NavigationCardPlacement.PREFERENCES, 0).edit().clear().commit();
        ProjectionSession.resetForTest();
        try (ActivityController<OneTapProjectionActivity> page =
                Robolectric.buildActivity(OneTapProjectionActivity.class).setup()) {
            OneTapProjectionActivity activity = page.get();
            if (activity.confirmation() != null) activity.confirmation().dismiss();
            ParkedProjectionOutput output = activity.output();

            // Navigation-card move buttons persist a new position even before projecting.
            Button right = activity.findViewById(R.id.navigation_position_right);
            right.performClick();
            assertEquals(NavigationCardPlacement.DEFAULT.x + 20,
                    NavigationCardPlacement.load(context).x);
            Button down = activity.findViewById(R.id.navigation_position_down);
            down.performClick();
            assertEquals(NavigationCardPlacement.DEFAULT.y + 20,
                    NavigationCardPlacement.load(context).y);
            Button reset = activity.findViewById(R.id.navigation_position_reset);
            reset.performClick();
            assertEquals(NavigationCardPlacement.DEFAULT.x, NavigationCardPlacement.load(context).x);
            assertEquals(NavigationCardPlacement.DEFAULT.y, NavigationCardPlacement.load(context).y);

            // Cover/lyrics switch must toggle both ways even without a projection window
            // (isLyricsLive() stays false with no themeView and must not make it one-way).
            Button lyrics = activity.findViewById(R.id.one_tap_lyrics_toggle);
            assertNotNull(lyrics);
            assertFalse(output.isLyricsLive());
            lyrics.performClick();
            assertTrue("first click must select lyrics", output.isLyricsTarget());
            assertEquals(activity.getString(R.string.projection_lyrics_to_cover),
                    lyrics.getText().toString());
            lyrics.performClick();
            assertFalse("second click must switch back to cover", output.isLyricsTarget());
            assertEquals(activity.getString(R.string.projection_lyrics_to_lyrics),
                    lyrics.getText().toString());
            assertFalse("controls must not start a projection", output.isActive());
            assertNull(shadowOf(activity).getNextStartedActivity());
        } finally {
            NavigationCardPlacement.DEFAULT.save(context);
            ProjectionSession.resetForTest();
        }
    }

    @Test public void projectionPageShowsSimulatedInstrumentThatMirrorsTheRealRecipe() {
        android.content.Context context = RuntimeEnvironment.getApplication();
        context.getSharedPreferences(NavigationCardPlacement.PREFERENCES, 0).edit().clear().commit();
        ProjectionSession.resetForTest();
        try (ActivityController<OneTapProjectionActivity> page =
                Robolectric.buildActivity(OneTapProjectionActivity.class).setup()) {
            OneTapProjectionActivity activity = page.get();
            if (activity.confirmation() != null) activity.confirmation().dismiss();
            StudyView preview = activity.findViewById(R.id.one_tap_simulation_preview);
            assertNotNull("simulator page must render a projection-instrument preview", preview);
            assertTrue("preview must use the parked projection scene", preview.isParkedPreview());
            assertEquals("preview must follow the locked GAUGE_OUTSIDE placement",
                    StudyScene.GAUGE_OUTSIDE, preview.parkedGaugeMode());
            assertEquals("preview artwork band must stay at the calibrated 440", 440f,
                    preview.artworkBandLeft(), 0f);
            int[] box = preview.contentBox();
            assertNotNull("preview must reuse the 1920x720 anchor recipe", box);
            assertEquals("anchor must stay at x=0", 0, box[0]);
            assertTrue("anchor y must keep the fixed y=40 proportion", box[1] > 0 && box[1] < 40);

            // Cover/lyrics switch and navigation-card movement must update the preview live.
            Button lyrics = activity.findViewById(R.id.one_tap_lyrics_toggle);
            assertTrue("cover/lyrics switch must stay tappable while previewing",
                    lyrics.isEnabled());
            lyrics.performClick();
            assertTrue("preview must show lyrics after the first switch", preview.isLyrics());
            lyrics.performClick();
            assertFalse("preview must switch back to cover", preview.isLyrics());
            Button right = activity.findViewById(R.id.navigation_position_right);
            right.performClick();
            assertEquals(NavigationCardPlacement.DEFAULT.x + 20,
                    preview.navigationCardPlacement().x);
            Button reset = activity.findViewById(R.id.navigation_position_reset);
            reset.performClick();
            assertEquals(NavigationCardPlacement.DEFAULT.x,
                    preview.navigationCardPlacement().x);

            // Preview is not a projection: no window, no active session, preview stays visible.
            assertFalse("simulator preview must not report an active projection",
                    activity.output().isActive());
            assertEquals(android.view.View.VISIBLE, preview.getVisibility());
        } finally {
            NavigationCardPlacement.DEFAULT.save(context);
            ProjectionSession.resetForTest();
        }
    }

    @Test public void projectionPageControlsStayScrollReachableOnShortScreens() {
        ProjectionSession.resetForTest();
        try (ActivityController<OneTapProjectionActivity> page =
                Robolectric.buildActivity(OneTapProjectionActivity.class).setup()) {
            OneTapProjectionActivity activity = page.get();
            if (activity.confirmation() != null) activity.confirmation().dismiss();
            android.view.View content = activity.findViewById(android.R.id.content);
            android.view.View top = ((android.view.ViewGroup) content).getChildAt(0);
            assertTrue("projection page must be scrollable so controls never drop below the fold",
                    top instanceof android.widget.ScrollView);
            android.widget.ScrollView scroll = (android.widget.ScrollView) top;
            // Simulate the short head-unit viewport (~960x360dp): with the live status text the
            // page is taller than the screen, so the controls must be reachable by scrolling.
            int width = 960, height = 360;
            scroll.measure(android.view.View.MeasureSpec.makeMeasureSpec(width,
                            android.view.View.MeasureSpec.EXACTLY),
                    android.view.View.MeasureSpec.makeMeasureSpec(height,
                            android.view.View.MeasureSpec.EXACTLY));
            scroll.layout(0, 0, width, height);
            android.view.ViewGroup body = (android.view.ViewGroup) scroll.getChildAt(0);
            assertTrue("page content should exceed a short viewport, height=" + body.getHeight(),
                    body.getHeight() > height);
            assertTrue("page must be able to scroll down to the controls",
                    scroll.canScrollVertically(1));
            scroll.scrollTo(0, body.getHeight());
            assertTrue("reset control must still be inside the scrollable page",
                    scroll.findViewById(R.id.navigation_position_reset) != null);
        }
    }

    @Test public void uprightGuardLocksRotationSwitchesAndDegradesSafely() throws Exception {
        // InstrumentAssistantApplication.enforceAsync() runs a daemon that may still be writing
        // 0/0, and watch() registers a process-static ContentObserver that corrects rotation
        // switches back to 0/0. Drain the daemon and unregister leaked observers before writing
        // the 1/2 state, otherwise their delayed enforce() races with this test.
        for (Thread thread : Thread.getAllStackTraces().keySet()) {
            if ("screen-upright-guard".equals(thread.getName()) && thread != Thread.currentThread()) {
                try { thread.join(2000); } catch (InterruptedException ignored) {
                    Thread.currentThread().interrupt();
                }
            }
        }
        android.content.Context context = RuntimeEnvironment.getApplication();
        java.lang.reflect.Field observer = ScreenUprightGuard.class.getDeclaredField("observer");
        observer.setAccessible(true);
        Object existing = observer.get(null);
        if (existing instanceof android.database.ContentObserver) {
            context.getContentResolver().unregisterContentObserver(
                    (android.database.ContentObserver) existing);
        }
        observer.set(null, null);
        android.provider.Settings.System.putInt(context.getContentResolver(),
                android.provider.Settings.System.ACCELEROMETER_ROTATION, 1);
        android.provider.Settings.System.putInt(context.getContentResolver(),
                android.provider.Settings.System.USER_ROTATION, 2);
        assertFalse("auto-rotation + rotated user state must not read as upright",
                ScreenUprightGuard.isUpright(context));
        boolean wrote = ScreenUprightGuard.enforce(context);
        if (wrote) {
            assertTrue("enforce must lock both switches to 0/0",
                    ScreenUprightGuard.isUpright(context));
            assertFalse("already upright must not write again",
                    ScreenUprightGuard.enforce(context));
        } else {
            // Without WRITE_SETTINGS the guard must stay silent instead of throwing or lying.
            assertFalse(ScreenUprightGuard.canWrite(context));
            assertFalse(ScreenUprightGuard.isUpright(context));
        }
    }

    @Test public void dimDiagnosticEntryOpensReadOnlyConnectionProbe() {
        try (ActivityController<OneTapProjectionActivity> page =
                Robolectric.buildActivity(OneTapProjectionActivity.class).setup()) {
            OneTapProjectionActivity activity = page.get();
            if (activity.confirmation() != null) activity.confirmation().dismiss();
            Button diagnostic = activity.findViewById(R.id.one_tap_dim_diagnostic);
            assertNotNull("diagnosis must stay on the single projection entry", diagnostic);
            assertEquals("DIM 诊断", diagnostic.getText().toString());
            diagnostic.performClick();
            Intent intent = shadowOf(activity).getNextStartedActivity();
            assertEquals(DataConnectionActivity.class.getName(), intent.getComponent().getClassName());
            assertTrue(intent.getBooleanExtra(DataConnectionActivity.EXTRA_DIM_DIAGNOSTIC, false));
        }
    }

    private static boolean hasButtonText(android.view.ViewGroup group, String expected) {
        for (int i = 0; i < group.getChildCount(); i++) {
            android.view.View child = group.getChildAt(i);
            if (child instanceof Button && expected.contentEquals(((Button) child).getText())) {
                return true;
            }
            if (child instanceof android.view.ViewGroup
                    && hasButtonText((android.view.ViewGroup) child, expected)) {
                return true;
            }
        }
        return false;
    }
}
