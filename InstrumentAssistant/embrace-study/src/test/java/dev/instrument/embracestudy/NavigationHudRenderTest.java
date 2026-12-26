package dev.instrument.embracestudy;

import static org.junit.Assert.*;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Shader;
import android.media.MediaMetadata;
import android.media.session.PlaybackState;
import android.os.Looper;
import android.os.SystemClock;
import java.io.File;
import java.io.FileOutputStream;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

/**
 * Renders the cluster with live navigation data, so the navigation card can be judged on a picture
 * instead of on the "waiting for guidance" placeholder. The payload goes through the production
 * decoder ({@link NavigationGuidance#decode}) and the production traffic-light model, so what is
 * rendered here is exactly what a real 30407 / traffic-light frame produces on the head unit.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class NavigationHudRenderTest {
    private final Context context = RuntimeEnvironment.getApplication();

    @Test public void navigationCardAndTrafficLightAppearOnTheCluster() throws Exception {
        StudyScene scene = new StudyScene(context.getAssets());
        try {
            Bitmap art = albumArt();
            scene.setParkedPreview(true);
            scene.setOpaqueFill(true);
            scene.setMedia(fixture(art), 3000);

            JSONObject payload = new JSONObject()
                    .put("type", 1)
                    .put("icon", 3)                        // right turn
                    .put("segRemainDistance", 280)
                    .put("carDirection", 87)
                    .put("nextRoadName", "文一西路");
            NavigationGuidance guidance = NavigationGuidance.decode(payload, 1);
            System.out.println("[nav] turn=" + guidance.turn + " distance=" + guidance.distanceMeters
                    + " road=" + guidance.nextRoad);
            assertEquals("Payload must decode to a right turn", NavigationGuidance.Turn.RIGHT,
                    guidance.turn);
            assertEquals(280, guidance.distanceMeters);
            assertEquals("文一西路", guidance.nextRoad);

            scene.setNavigationGuidance(guidance);
            scene.setTrafficCountdown(
                    TrafficLightCountdown.live(TrafficLightCountdown.Phase.GREEN, 12, 1, 1));
            scene.setLyrics(false, 3000);

            Bitmap frame = settle(scene, 3000, 5200);
            System.out.println("[nav] cover: lit=" + lit(frame) + " holes=" + holes(frame));
            assertTrue("The navigation card must paint something", lit(frame) > 1500);
            assertEquals("The cluster frame must stay opaque", 0, holes(frame));
            save(frame, "cluster-song-nav-cover.png");
            frame.recycle();

            scene.setLyrics(true, 5200);
            Bitmap lyrics = settle(scene, 5200, 7600);
            System.out.println("[nav] lyrics: lit=" + lit(lyrics) + " holes=" + holes(lyrics));
            assertEquals("Lyrics frame must stay opaque", 0, holes(lyrics));
            save(lyrics, "cluster-song-nav-lyrics.png");
            lyrics.recycle();
            art.recycle();
        } finally {
            scene.dispose();
        }
    }

    /**
     * On the head unit the traffic-light badge must be a compact badge beside the speed readout
     * (reference shots 2026-12-15), not a wide banner on the far-left bezel and not in the turn
     * card. The turn card keeps only guidance. Coordinates here are design space (1920x720); the
     * test renders at 1440x540 so scale = .75.
     */
    @Test public void clusterPutsCompactTrafficLightBesideSpeedAndTurnCardKeepsOnlyGuidance() throws Exception {
        StudyScene scene = new StudyScene(context.getAssets());
        try {
            scene.setParkedPreview(true);
            scene.setOpaqueFill(true);
            scene.setNavigationGuidance(NavigationGuidance.decode(new JSONObject()
                    .put("type", 1).put("icon", 3)
                    .put("segRemainDistance", 280).put("nextRoadName", "文一西路"), 1));
            scene.setTrafficCountdown(
                    TrafficLightCountdown.live(TrafficLightCountdown.Phase.GREEN, 12, 1, 1));
            scene.setLyrics(false, 3000);
            Bitmap frame = settle(scene, 3000, 5200);
            try {
                float s = frame.getWidth() / 1920f;
                // Freeze the reported phase to GREEN by rendering inside the 12s hold window.
                // The compact capsule's arrow + countdown are inked in the signal colour beside
                // the speed number; scan that region for a green-tinted pixel (a probe point would
                // be brittle now that the badge draws an arrow and digits, not a single dot).
                int signal = TrafficLightBadge.signalColor(TrafficLightCountdown.Phase.GREEN);
                boolean greenFound = false;
                for (int y = Math.round((StudyScene.CLUSTER_LIGHT_TOP + 6) * s);
                        y < Math.round((StudyScene.CLUSTER_LIGHT_TOP + 66) * s); y++) {
                    for (int x = Math.round((StudyScene.CLUSTER_LIGHT_LEFT + 6) * s);
                            x < Math.round((StudyScene.CLUSTER_LIGHT_LEFT + 118) * s); x++) {
                        int px = frame.getPixel(x, y) & 0xffffff;
                        int target = signal & 0xffffff;
                        int dist = Math.abs(((px >> 16) & 255) - ((target >> 16) & 255))
                                + Math.abs(((px >> 8) & 255) - ((target >> 8) & 255))
                                + Math.abs((px & 255) - (target & 255));
                        if (dist < 60) { greenFound = true; break; }
                    }
                }
                assertTrue("left capsule must show the green arrow/countdown", greenFound);

                // The old in-card light dot used to sit at content x=390+40; mapped into the
                // 560-wide card that is cardLeft + (430)*560/820. It must no longer be green.
                NavigationCardPlacement p = NavigationCardPlacement.DEFAULT;
                float cardScale = NavigationCardPlacement.WIDTH / 820f;
                int oldX = Math.round((p.x + (390 - TrafficLightBadge.LEFT + 40) * cardScale) * s);
                int oldY = Math.round((p.y + 35 * cardScale) * s);
                assertNotEquals("turn card must not keep the light badge in its right half",
                        TrafficLightBadge.colorFor(TrafficLightCountdown.Phase.GREEN),
                        frame.getPixel(oldX, oldY));

                // The old far-left banner (design x=40, y=150) must be gone: no signal dot there.
                int oldDotX = Math.round((40 + 40) * s), oldDotY = Math.round((150 + 35) * s);
                assertNotEquals("far-left banner must be removed",
                        TrafficLightBadge.colorFor(TrafficLightCountdown.Phase.GREEN),
                        frame.getPixel(oldDotX, oldDotY));
                save(frame, "cluster-light-beside-speed.png");
            } finally { frame.recycle(); }
        } finally { scene.dispose(); }
    }

    /**
     * The parked float keeps the mojoxing "Honglvdeng Linghang" lamp art: a gradient disc +
     * white turn arrow + glowing digital countdown per direction (left bends left, straight points
     * up), with the distance/"米" column removed and the capsule backdrop transparent (v0.6.190)
     * so the cover and lyrics behind it remain visible.
     */
    @Test public void parkedReferenceFloatMatchesMojoNightStyle() throws Exception {
        StudyScene scene = new StudyScene(context.getAssets());
        try {
            scene.setParkedPreview(true);
            scene.setOpaqueFill(true);
            scene.setNavigationGuidance(NavigationGuidance.decode(new JSONObject()
                    .put("type", 1).put("icon", 3)
                    .put("segRemainDistance", 386).put("nextRoadName", "文一西路"), 1));
            java.util.List<TrafficLightCountdown.Slot> slots = new java.util.ArrayList<>();
            slots.add(new TrafficLightCountdown.Slot(TrafficLightCountdown.Phase.RED, 97, 1));
            slots.add(new TrafficLightCountdown.Slot(TrafficLightCountdown.Phase.GREEN, 24, 2));
            scene.setTrafficCountdown(TrafficLightCountdown.liveSlots(slots, 1));
            scene.setLyrics(false, 3000);
            Bitmap frame = settle(scene, 3000, 4400);
            try {
                save(frame, "cluster-light-reference-float.png");
                float s = frame.getWidth() / 1920f;
                int left = StudyScene.CLUSTER_LIGHT_LEFT;
                // The distance/"米" column is omitted (driver request 2026-12-24); its absence is
                // pinned on a pure-black canvas by CompactTrafficBadgeTest, since this full scene
                // has cover-tinted backdrop pixels in the same rectangle.
                // Red left slot then green straight slot, each with its own phase colour.
                // The night gradient disc is mostly deep red; about 29 px sit within the
                // signal-red tolerance, so a painted disc clears this lower floor.
                assertTrue("red left disc must be painted",
                        signalPixels(frame, Math.round((left + 72) * s),
                                Math.round((StudyScene.CLUSTER_LIGHT_TOP + 8) * s),
                                Math.round((left + 112) * s),
                                Math.round((StudyScene.CLUSTER_LIGHT_TOP + 56) * s),
                                TrafficLightBadge.SIGNAL_RED) > 12);
                assertTrue("green straight disc must be painted",
                        signalPixels(frame, Math.round((left + 150) * s),
                                Math.round((StudyScene.CLUSTER_LIGHT_TOP + 8) * s),
                                Math.round((left + 190) * s),
                                Math.round((StudyScene.CLUSTER_LIGHT_TOP + 56) * s),
                                TrafficLightBadge.SIGNAL_GREEN) > 30);
                // The reference float carries no Chinese direction captions under the capsule.
                assertEquals("no direction captions below the reference float", 0,
                        brightPixels(frame, Math.round(left * s),
                                Math.round((StudyScene.CLUSTER_LIGHT_TOP + 68) * s),
                                Math.round((left + 272) * s),
                                Math.round((StudyScene.CLUSTER_LIGHT_TOP + 96) * s)));
            } finally { frame.recycle(); }
        } finally { scene.dispose(); }
    }

    /**
     * A three-direction report keeps the single transparent float but draws a bending left arrow, a
     * straight-up arrow and a bending right arrow, each with its own phase colour and countdown.
     */
    @Test public void parkedThreeDirectionsShowBendingTurnArrows() throws Exception {
        StudyScene scene = new StudyScene(context.getAssets());
        try {
            scene.setParkedPreview(true);
            scene.setOpaqueFill(true);
            java.util.List<TrafficLightCountdown.Slot> slots = new java.util.ArrayList<>();
            slots.add(new TrafficLightCountdown.Slot(TrafficLightCountdown.Phase.RED, 97,
                    TrafficLightBadge.DIR_LEFT));
            slots.add(new TrafficLightCountdown.Slot(TrafficLightCountdown.Phase.GREEN, 24,
                    TrafficLightBadge.DIR_STRAIGHT));
            slots.add(new TrafficLightCountdown.Slot(TrafficLightCountdown.Phase.YELLOW, 5,
                    TrafficLightBadge.DIR_RIGHT));
            scene.setTrafficCountdown(TrafficLightCountdown.liveSlots(slots, 1));
            scene.setLyrics(false, 3000);
            Bitmap frame = settle(scene, 3000, 4400);
            try {
                save(frame, "cluster-light-turn-arrows.png");
                float s = frame.getWidth() / 1920f;
                int left = StudyScene.CLUSTER_LIGHT_LEFT;
                int top = StudyScene.CLUSTER_LIGHT_TOP;
                int[] centres = {66, 144, 222};
                int[] colours = {TrafficLightBadge.SIGNAL_RED, TrafficLightBadge.SIGNAL_GREEN,
                        TrafficLightBadge.SIGNAL_YELLOW};
                for (int i = 0; i < 3; i++) {
                    assertTrue("direction " + i + " must keep its own phase colour",
                            signalPixels(frame, Math.round((left + centres[i] - 12) * s),
                                    Math.round((top + 6) * s),
                                    Math.round((left + centres[i] + 12) * s),
                                    Math.round((top + 58) * s), colours[i]) > 15);
                }
            } finally { frame.recycle(); }
        } finally { scene.dispose(); }
    }

    /**
     * The junction line must carry every lane direction reported by 80194, not only the single
     * 30407 turn, while the lamps below keep one uniform size. This fixture renders the real
     * three-direction payload as a visual regression image for the cluster review.
     */
    @Test public void junctionInfoPrintsEveryReportedDirectionAboveUniformLights() throws Exception {
        StudyScene scene = new StudyScene(context.getAssets());
        try {
            scene.setParkedPreview(true);
            scene.setOpaqueFill(true);
            scene.setNavigationGuidance(NavigationGuidance.decode(new JSONObject()
                    .put("type", 1).put("icon", 3)
                    .put("segRemainDistance", 386).put("nextRoadName", "文一西路"), 1));
            java.util.List<TrafficLightCountdown.Slot> slots = new java.util.ArrayList<>();
            slots.add(new TrafficLightCountdown.Slot(TrafficLightCountdown.Phase.RED, 97,
                    TrafficLightBadge.DIR_LEFT));
            slots.add(new TrafficLightCountdown.Slot(TrafficLightCountdown.Phase.GREEN, 24,
                    TrafficLightBadge.DIR_STRAIGHT));
            slots.add(new TrafficLightCountdown.Slot(TrafficLightCountdown.Phase.YELLOW, 5,
                    TrafficLightBadge.DIR_RIGHT));
            scene.setTrafficCountdown(TrafficLightCountdown.liveSlots(slots, 1));
            scene.setLyrics(false, 3000);
            Bitmap frame = settle(scene, 3000, 4400);
            try {
                save(frame, "cluster-junction-multi-directions.png");
                float s = frame.getWidth() / 1920f;
                assertTrue("multi-direction junction text must be inked above the capsule",
                        brightPixels(frame,
                                Math.round(StudyScene.CLUSTER_LIGHT_LEFT * s),
                                Math.round((StudyScene.CLUSTER_LIGHT_TOP - 64) * s),
                                Math.round((StudyScene.CLUSTER_LIGHT_LEFT + 284) * s),
                                Math.round((StudyScene.CLUSTER_LIGHT_TOP - 4) * s)) > 180);
            } finally { frame.recycle(); }
        } finally { scene.dispose(); }
    }

    /**
     * On the parked cluster the turn guidance is printed as plain text directly above the
     * traffic-light capsule - no frosted card frame and no arrow icon (the arrow is inside the
     * signal disc). This test keeps the navigation payload fresh so the text is actually drawn,
     * then checks the band above the capsule carries bright glyphs on a mostly black background.
     */
    @Test public void parkedGuidanceIsPlainTextAboveTheCapsuleWithNoCardFrame() throws Exception {
        StudyScene scene = new StudyScene(context.getAssets());
        try {
            scene.setParkedPreview(true);
            scene.setOpaqueFill(true);
            scene.setNavigationGuidance(NavigationGuidance.decode(new JSONObject()
                    .put("type", 1).put("icon", 3)
                    .put("segRemainDistance", 280).put("nextRoadName", "文一西路"), 1));
            scene.setTrafficCountdown(TrafficLightCountdown.live(
                    TrafficLightCountdown.Phase.GREEN, 12, 1, 1));
            scene.setLyrics(false, 3000);
            // The scene renders guidance against SystemClock.uptimeMillis(), so keep the payload
            // receivedAt small (as the other rendering tests do) to stay inside the 5000ms window.
            Bitmap frame = settle(scene, 3000, 4400);
            try {
                float s = frame.getWidth() / 1920f;
                save(frame, "cluster-plain-guidance-above-capsule.png");
                int x0 = Math.round((StudyScene.CLUSTER_LIGHT_LEFT) * s);
                int x1 = Math.round((StudyScene.CLUSTER_LIGHT_LEFT + 92) * s); // left of cover stage
                int y0 = Math.round((StudyScene.CLUSTER_LIGHT_TOP - 74) * s);
                int y1 = Math.round((StudyScene.CLUSTER_LIGHT_TOP - 8) * s);
                int bright = 0, total = 0;
                for (int y = y0; y < y1; y++) {
                    for (int x = x0; x < x1; x++) {
                        int rgb = frame.getPixel(x, y) & 0xffffff;
                        int sum = ((rgb >> 16) & 255) + ((rgb >> 8) & 255) + (rgb & 255);
                        if (sum > 420) bright++;
                        total++;
                    }
                }
                assertTrue("plain guidance text must be inked above the capsule (bright=" + bright + ")",
                        bright > 30);

                // No frosted card: the old card sat at (698,250) and its lit rim/text made a
                // bright band there. With the card removed that same strip now only carries the
                // dim artwork glow, so it must be markedly darker than the new plain-text band.
                int oldX0 = Math.round((NavigationCardPlacement.DEFAULT.x + 30) * s);
                int oldX1 = Math.round((NavigationCardPlacement.DEFAULT.x + 260) * s);
                int oldY0 = Math.round((NavigationCardPlacement.DEFAULT.y + 8) * s);
                int oldY1 = Math.round((NavigationCardPlacement.DEFAULT.y + 54) * s);
                int oldBright = 0, oldTotal = 0;
                for (int y = oldY0; y < oldY1; y++) {
                    for (int x = oldX0; x < oldX1; x++) {
                        int rgb = frame.getPixel(x, y) & 0xffffff;
                        int sum = ((rgb >> 16) & 255) + ((rgb >> 8) & 255) + (rgb & 255);
                        if (sum > 420) oldBright++;
                        oldTotal++;
                    }
                }
                assertTrue("old frosted card must be gone (oldBright=" + oldBright
                        + ", newBright=" + bright + ")", oldBright < bright);
            } finally { frame.recycle(); }
        } finally { scene.dispose(); }
    }

    /**
     * 30407 pushes are much sparser than the light feed and their own visibility is only five
     * seconds. The last source-reported junction must stay visible through a whole approach, even
     * when the 80194 light expires first. It is cleared only by an explicit navigation-end (or by
     * the bounded hold window), never merely because the light went quiet.
     */
    @Test public void heldJunctionInfoSurvivesGuidanceAndLightExpiryUntilNavigationEnds() throws Exception {
        StudyScene scene = new StudyScene(context.getAssets());
        Bitmap liveLight = null, expiredLight = null, cleared = null;
        try {
            long reportedAt = SystemClock.uptimeMillis();
            NavigationGuidance stale = NavigationGuidance.decode(new JSONObject()
                    .put("type", 1).put("icon", 3)
                    .put("segRemainDistance", 386).put("nextRoadName", "文一西路"), reportedAt);
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(6000));
            long now = SystemClock.uptimeMillis();
            assertFalse("30407 really expired", stale.visible(now));
            scene.setParkedPreview(true);
            scene.setOpaqueFill(true);
            scene.setNavigationGuidance(stale);
            scene.setLyrics(false, now);
            scene.setTrafficCountdown(TrafficLightCountdown.live(
                    TrafficLightCountdown.Phase.GREEN, 12, 2, now - 1000));
            liveLight = settle(scene, now, now + 200);
            save(liveLight, "cluster-junction-held.png");

            // The old behaviour lost the text here: it required a live 80194 lamp. The hold window
            // must keep the same 30407 snapshot until navigation explicitly ends.
            scene.setTrafficCountdown(TrafficLightCountdown.live(
                    TrafficLightCountdown.Phase.GREEN, 12, 2, now - 13000));
            expiredLight = settle(scene, now, now + 200);
            scene.setNavigationGuidance(NavigationGuidance.waiting());
            cleared = settle(scene, now, now + 200);

            float s = liveLight.getWidth() / 1920f;
            int x0 = Math.round(StudyScene.CLUSTER_LIGHT_LEFT * s);
            int x1 = Math.round((StudyScene.CLUSTER_LIGHT_LEFT + 284) * s);
            int y0 = Math.round((StudyScene.CLUSTER_LIGHT_TOP - 64) * s);
            int y1 = Math.round((StudyScene.CLUSTER_LIGHT_TOP - 4) * s);
            int liveText = brightPixels(liveLight, x0, y0, x1, y1);
            int expiredText = brightPixels(expiredLight, x0, y0, x1, y1);
            int clearedText = brightPixels(cleared, x0, y0, x1, y1);
            System.out.println("[junction] live=" + liveText + " expired=" + expiredText
                    + " cleared=" + clearedText);
            assertTrue("junction text must stay behind a live light", liveText > 60);
            assertTrue("junction text must survive a brief light dropout (live=" + liveText
                    + ", expired=" + expiredText + ")", expiredText > 60);
            assertTrue("explicit navigation end must clear the held junction",
                    clearedText * 3 < expiredText);
            int badgeArrow = brightPixels(expiredLight,
                    Math.round((StudyScene.CLUSTER_LIGHT_LEFT + 10) * s),
                    Math.round(StudyScene.CLUSTER_LIGHT_TOP * s),
                    Math.round((StudyScene.CLUSTER_LIGHT_LEFT + 70) * s),
                    Math.round((StudyScene.CLUSTER_LIGHT_TOP + 58) * s));
            assertTrue("the compact capsule keeps its own signal art while the text is held",
                    badgeArrow > 20);
        } finally {
            if (liveLight != null) liveLight.recycle();
            if (expiredLight != null) expiredLight.recycle();
            if (cleared != null) cleared.recycle();
            scene.dispose();
        }
    }

    /**
     * v0.6.172 mapped the navigation-position control onto the whole parked navigation block.
     * v0.6.175: the driver reported the traffic-light capsule had been moved off its confirmed
     * spot, so the capsule is pinned at x=450/y=188 again and the control moves only the turn
     * guidance text.
     */
    @Test public void navigationPositionMovesOnlyJunctionTextWhileTrafficCapsuleStaysPinned()
            throws Exception {
        assertEquals(450, StudyScene.navigationBlockLeft(NavigationCardPlacement.DEFAULT));
        assertEquals(188, StudyScene.navigationBlockTop(NavigationCardPlacement.DEFAULT));
        assertEquals(StudyScene.NAV_BLOCK_MARGIN,
                StudyScene.navigationBlockLeft(new NavigationCardPlacement(0, 0)));
        assertEquals(1112,
                StudyScene.navigationBlockLeft(new NavigationCardPlacement(
                        NavigationCardPlacement.MAX_X, 0)));
        assertEquals(StudyScene.NAV_BLOCK_MARGIN + StudyScene.NAV_TEXT_HEADROOM,
                StudyScene.navigationBlockTop(new NavigationCardPlacement(0, 0)));
        assertEquals(720 - StudyScene.NAV_BLOCK_MARGIN - TrafficLightBadge.COMPACT_H,
                StudyScene.navigationBlockTop(new NavigationCardPlacement(
                        0, NavigationCardPlacement.MAX_Y)));

        StudyScene scene = new StudyScene(context.getAssets());
        Bitmap base = null, moved = null;
        try {
            scene.setParkedPreview(true);
            scene.setOpaqueFill(true);
            scene.setNavigationGuidance(NavigationGuidance.decode(new JSONObject()
                    .put("type", 1).put("icon", 3)
                    .put("segRemainDistance", 386).put("nextRoadName", "文一西路"), 1));
            scene.setTrafficCountdown(
                    TrafficLightCountdown.live(TrafficLightCountdown.Phase.GREEN, 12, 1, 1));
            scene.setLyrics(false, 3000);
            base = settle(scene, 3000, 3400);
            float s = base.getWidth() / 1920f;
            assertTrue("default capsule must show the green signal at its pinned 450/188 anchor",
                    signalPixels(base, Math.round(450 * s), Math.round(188 * s),
                            Math.round(738 * s), Math.round(288 * s),
                            TrafficLightBadge.SIGNAL_GREEN) > 15);
            assertEquals("default guidance text sits above the capsule, nothing left of it",
                    0, brightPixels(base, Math.round(410 * s), Math.round(52 * s),
                            Math.round(438 * s), Math.round(128 * s)));

            scene.setNavigationCardPlacement(new NavigationCardPlacement(
                    NavigationCardPlacement.DEFAULT.x - 40,
                    NavigationCardPlacement.DEFAULT.y - 40));
            moved = settle(scene, 3000, 3400);
            assertEquals("the traffic-light capsule must stay byte-identical at 450/188 "
                            + "when the navigation position changes",
                    0, diffPixels(base, moved, Math.round(450 * s), Math.round(188 * s),
                            Math.round(738 * s), Math.round(288 * s)));
            assertTrue("pinned capsule must still paint green at 450/188",
                    signalPixels(moved, Math.round(450 * s), Math.round(188 * s),
                            Math.round(738 * s), Math.round(288 * s),
                            TrafficLightBadge.SIGNAL_GREEN) > 15);
            assertEquals("no green lamp may appear left of the pinned capsule",
                    0, signalPixels(moved, Math.round(400 * s), Math.round(140 * s),
                            Math.round(449 * s), Math.round(260 * s),
                            TrafficLightBadge.SIGNAL_GREEN));
            assertTrue("moved guidance text must be inked left of the pinned capsule",
                    brightPixels(moved, Math.round(410 * s), Math.round(52 * s),
                            Math.round(438 * s), Math.round(128 * s)) > 10);
            save(moved, "navigation-position-traffic-pinned-1440x540.png");
        } finally {
            if (base != null) base.recycle();
            if (moved != null) moved.recycle();
            scene.dispose();
        }
    }

    private static MediaFrame fixture(Bitmap cover) {
        MediaMetadata metadata = new MediaMetadata.Builder()
                .putString(MediaMetadata.METADATA_KEY_MEDIA_ID, "local-test-nav")
                .putString(MediaMetadata.METADATA_KEY_TITLE, "夜行")
                .putString(MediaMetadata.METADATA_KEY_ARTIST, "测试歌手")
                .putString("android.media.metadata.LYRIC", "[00:00.00]风吹过这条街\n[00:04.00]路灯把影子拉长\n")
                .build();
        PlaybackState state = new PlaybackState.Builder()
                .setState(PlaybackState.STATE_PLAYING, 0, 1f)
                .build();
        return new MediaFrame(metadata, state, cover, "dev.instrument.testplayer", "测试播放器");
    }

    /** Album-art lookalike: diagonal gradient plus a bright ring, drawn at runtime. */
    private static Bitmap albumArt() {
        Bitmap art = Bitmap.createBitmap(320, 320, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(art);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setShader(new LinearGradient(0, 0, 320, 320,
                new int[] {Color.rgb(20, 40, 120), Color.rgb(30, 110, 220), Color.rgb(230, 90, 140)},
                new float[] {0f, 0.55f, 1f}, Shader.TileMode.CLAMP));
        canvas.drawRect(0, 0, 320, 320, paint);
        Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG);
        ring.setStyle(Paint.Style.STROKE);
        ring.setStrokeWidth(10);
        ring.setColor(0xccffffff);
        canvas.drawCircle(160, 170, 92, ring);
        ring.setStyle(Paint.Style.FILL);
        canvas.drawCircle(160, 170, 26, ring);
        return art;
    }

    private static Bitmap settle(StudyScene scene, long from, long to) {
        Bitmap last = null;
        for (long at = from; at <= to; at += 200) {
            Bitmap frame = Bitmap.createBitmap(1440, 540, Bitmap.Config.ARGB_8888);
            frame.eraseColor(0);
            scene.draw(new Canvas(frame), 1440, 540, at);
            if (last != null) last.recycle();
            last = frame;
        }
        return last;
    }

    private static int lit(Bitmap frame) {
        int count = 0;
        for (int y = 0; y < frame.getHeight(); y += 2) {
            for (int x = 0; x < frame.getWidth(); x += 2) {
                int rgb = frame.getPixel(x, y) & 0xffffff;
                if (((rgb >> 16) & 255) + ((rgb >> 8) & 255) + (rgb & 255) > 120) count++;
            }
        }
        return count;
    }

    private static int holes(Bitmap frame) {
        int count = 0;
        for (int y = 0; y < frame.getHeight(); y += 2) {
            for (int x = 0; x < frame.getWidth(); x += 2) {
                if ((frame.getPixel(x, y) >>> 24) < 250) count++;
            }
        }
        return count;
    }

    private static int brightPixels(Bitmap image, int x0, int y0, int x1, int y1) {
        int count = 0;
        for (int y = Math.max(0, y0); y < Math.min(image.getHeight(), y1); y++)
            for (int x = Math.max(0, x0); x < Math.min(image.getWidth(), x1); x++) {
                int rgb = image.getPixel(x, y) & 0xffffff;
                if (((rgb >> 16) & 255) + ((rgb >> 8) & 255) + (rgb & 255) > 480) count++;
            }
        return count;
    }

    private static int diffPixels(Bitmap first, Bitmap second, int x0, int y0, int x1, int y1) {
        int count = 0;
        for (int y = Math.max(0, y0); y < Math.min(first.getHeight(), y1); y++)
            for (int x = Math.max(0, x0); x < Math.min(first.getWidth(), x1); x++)
                if (first.getPixel(x, y) != second.getPixel(x, y)) count++;
        return count;
    }

    private static int signalPixels(Bitmap image, int x0, int y0, int x1, int y1, int signal) {
        int count = 0;
        int target = signal & 0xffffff;
        for (int y = Math.max(0, y0); y < Math.min(image.getHeight(), y1); y++)
            for (int x = Math.max(0, x0); x < Math.min(image.getWidth(), x1); x++) {
                int rgb = image.getPixel(x, y) & 0xffffff;
                int dist = Math.abs(((rgb >> 16) & 255) - ((target >> 16) & 255))
                        + Math.abs(((rgb >> 8) & 255) - ((target >> 8) & 255))
                        + Math.abs((rgb & 255) - (target & 255));
                if (dist < 90) count++;
            }
        return count;
    }

    private static void save(Bitmap bitmap, String name) throws Exception {
        File folder = new File(System.getProperty("study.screenshots"));
        if (!folder.isDirectory() && !folder.mkdirs()) throw new IllegalStateException("No screenshot folder");
        try (FileOutputStream output = new FileOutputStream(new File(folder, name))) {
            assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG, 100, output));
        }
    }
}
