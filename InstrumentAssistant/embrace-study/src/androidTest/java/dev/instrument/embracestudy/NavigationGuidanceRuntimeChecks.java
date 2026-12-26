package dev.instrument.embracestudy;

import android.app.Activity;
import android.app.Instrumentation;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.media.MediaMetadata;
import android.os.Build;
import android.os.Bundle;
import android.os.Parcel;
import android.os.SystemClock;
import android.content.Intent;
import android.widget.Button;
import dev.instrument.recovered.CoverPixels;
import com.autonavi.amapauto.aidl.IJsonProtocolReceiveInterface;
import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import org.json.JSONObject;

/** Real API28 Binder and Canvas with explicitly synthetic navigation, not an OEM service. */
final class NavigationGuidanceRuntimeChecks {
    private int checks;
    void run(Instrumentation runner) {
        try {
            require(Build.VERSION.SDK_INT == 28 && SimulatorGate.allowed(), "Owned Android9 emulator only");
            String[] delivered = {null};
            IJsonProtocolReceiveInterface receiver = new IJsonProtocolReceiveInterface.Stub() {
                @Override public void received(String json) { delivered[0] = json; }
                @Override public String receivedSync(String json) { delivered[0] = json; return null; }
            };
            Parcel in = Parcel.obtain(), out = Parcel.obtain();
            try {
                in.writeInterfaceToken("com.autonavi.amapauto.aidl.IJsonProtocolReceiveInterface");
                in.writeString("{\"protocolId\":30407,\"data\":{\"newIcon\":2,\"segRemainDistance\":500,"
                        + "\"nextRoadName\":\"合成测试道路\"}}");
                require(receiver.asBinder().transact(1, in, out, 0), "Guide callback transaction");
                out.readException();
            } finally { in.recycle(); out.recycle(); }
            long now = SystemClock.uptimeMillis();
            NavigationProtocol.Update left = NavigationProtocol.decode(delivered[0], now);
            require(left.guidanceChanged && left.guidance.turn == NavigationGuidance.Turn.LEFT
                    && left.guidance.distanceMeters == 500, "Left and distance decode");
            NavigationGuidance right = NavigationProtocol.decode(
                    "{\"protocolId\":30407,\"data\":{\"icon\":3,\"segRemainDis\":180}}", now).guidance;
            require(right.turn == NavigationGuidance.Turn.RIGHT && right.distanceMeters == 180, "Right aliases");
            require(left.guidance.visible(now + 4999) && !left.guidance.visible(now + 5000)
                    && left.guidance.distanceMeters == 500, "No local distance estimation; expiry");
            require(NavigationProtocol.decode("{\"protocolId\":30407,\"data\":{\"icon\":2}}", now)
                    .guidance.receivedAt < 0, "Missing distance does not use route total");
            require(NavigationGuidance.turnFor(999) == NavigationGuidance.Turn.UNKNOWN,
                    "Unknown icons stay neutral");
            require(NavigationProtocol.decode("{\"protocolId\":30200,\"data\":{\"autoStatus\":17}}", now)
                    .guidanceChanged, "Navigation end clears guide");
            require(!left.guidanceFields.toString().contains("合成测试道路"), "Evidence does not store road names");
            File folder = new File(runner.getTargetContext().getFilesDir(), "navigation-guide-checks");
            if (!folder.isDirectory() && !folder.mkdirs()) throw new IllegalStateException("No evidence folder");
            runner.runOnMainSync(() -> {
                StudyView source = null, cluster = null;
                try {
                    source = new StudyView(runner.getTargetContext());
                    cluster = new StudyView(runner.getTargetContext());
                    source.setNavigationGuidance(NavigationProtocol.decode(delivered[0], SystemClock.uptimeMillis()).guidance);
                    cluster.copyStateFrom(source, true);
                    require(cluster.navigationGuidance() == source.navigationGuidance()
                            && cluster.getContentDescription().toString().contains("500 米"),
                            "Guide shares both screens and accessibility");
                    snapshot(runner, folder, "导航左转.png", 2, false, 0xff2b89ca);
                    snapshot(runner, folder, "导航右转歌词.png", 3, true, 0xffe29b3c);
                } catch (Exception failure) { throw new IllegalStateException(failure); }
                finally {
                    if (source != null) source.dispose();
                    if (cluster != null) cluster.dispose();
                }
            });
            mergedAndBlurChecks();
            positionControls(runner);
            if (checks != 18) throw new AssertionError("Expected 18 checks, got " + checks);
            JSONObject facts = new JSONObject().put("android_api", 28).put("runtime_checks_passed", checks)
                    .put("input", "synthetic_30407_fixtures").put("vehicle_connected", false)
                    .put("real_navigation_verified", false).put("physical_instrument_verified", false)
                    .put("api28_guide_callback_and_canvas_verified", true)
                    .put("merged_light_turn_independent_expiry_verified", true)
                    .put("saved_card_position_ui_without_autostart_verified", true)
                    .put("native_blur_detail_and_soft_edge_verified", true)
                    .put("guidance_ttl_ms", NavigationGuidance.MAX_AGE_MS);
            try (FileOutputStream file = new FileOutputStream(new File(folder, "navigation-guide.json"))) {
                file.write(facts.toString(2).getBytes(StandardCharsets.UTF_8));
            }
            Bundle result = new Bundle();
            result.putString("stream", "\n18 navigation guide runtime checks passed; synthetic fixtures only.\n");
            runner.finish(Activity.RESULT_OK, result);
        } catch (Throwable failure) {
            java.io.StringWriter stack = new java.io.StringWriter();
            failure.printStackTrace(new java.io.PrintWriter(stack));
            Bundle result = new Bundle();
            result.putString("stream", "\nFAIL navigation guide: " + stack + "\n");
            runner.finish(Activity.RESULT_CANCELED, result);
        }
    }

    private void mergedAndBlurChecks() throws Exception {
        Bitmap image = Bitmap.createBitmap(1920, 720, Bitmap.Config.ARGB_8888);
        Bitmap blurred = null;
        ParkedBackdrop backdrop = new ParkedBackdrop();
        try {
            NavigationHudPainter hud = new NavigationHudPainter();
            NavigationCardPlacement p = NavigationCardPlacement.DEFAULT;
            NavigationGuidance guide = NavigationGuidance.decode(
                    new JSONObject().put("icon", 2).put("segRemainDis", 500), 100);
            TrafficLightCountdown light = TrafficLightCountdown.live(TrafficLightCountdown.Phase.RED, 18, 4, 100);
            hud.draw(new Canvas(image), guide, light, p, 100, 1);
            // The 820x90 content grid is scaled into the 640x70 card, so sample regions rather
            // than the old unscaled probe points.
            require(containsColor(image, p.x + 8, p.y + 8, p.x + 70, p.y + 62, 0xff8ad7f8)
                    && containsColor(image, p.x + 300, p.y + 8, p.x + 380, p.y + 62, 0xffff5b62),
                    "One panel contains turn and light");
            image.eraseColor(0);
            hud.draw(new Canvas(image), guide, light, p, 3100, 1);
            require(containsColor(image, p.x + 8, p.y + 8, p.x + 70, p.y + 62, 0xff8ad7f8)
                    && containsColor(image, p.x + 300, p.y + 8, p.x + 380, p.y + 62, 0xff939da6),
                    "Light expiry does not discard fresh turn or invent seconds");
            int[] detail = new int[4096];
            for (int y = 0; y < 64; y++) for (int x = 0; x < 64; x++)
                detail[y * 64 + x] = (x + y) % 2 == 0 ? 0xffeeeeee : 0xff222222;
            blurred = Bitmap.createBitmap(CoverPixels.blurredBackground(detail), 64, 64, Bitmap.Config.ARGB_8888);
            image.eraseColor(0);
            backdrop.update(blurred, 0xffaaaaaa, 0);
            backdrop.draw(new Canvas(image), 1000, 1);
            int inside = image.getPixel(700, 345), neighbor = image.getPixel(703, 345);
            require((inside >>> 24) > 100 && (inside & 255) < 140
                    && Math.abs((inside & 255) - (neighbor & 255)) < 10
                    && image.getPixel(419, 345) == 0 && (image.getPixel(421, 345) >>> 24) < 10,
                    "Native API28 blur removes detail and softens backdrop perimeter");
        } finally { image.recycle(); if (blurred != null) blurred.recycle(); backdrop.dispose(); }
    }

    private void positionControls(Instrumentation runner) {
        NavigationCardPlacement.DEFAULT.save(runner.getTargetContext());
        ParkedProjectionActivity page = (ParkedProjectionActivity) runner.startActivitySync(
                new Intent(runner.getTargetContext(), ParkedProjectionActivity.class)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        try {
            runner.runOnMainSync(() -> {
                ((Button) page.findViewById(R.id.navigation_position_right)).performClick();
                ((Button) page.findViewById(R.id.navigation_position_down)).performClick();
                NavigationCardPlacement saved = NavigationCardPlacement.load(page);
                require(saved.x == NavigationCardPlacement.DEFAULT.x + 20
                        && saved.y == NavigationCardPlacement.DEFAULT.y + 20
                        && !page.output().isShowing() && page.output().themeView() == null,
                        "Position UI saves without starting projection");
                ((Button) page.findViewById(R.id.navigation_position_reset)).performClick();
                saved = NavigationCardPlacement.load(page);
                require(saved.x == NavigationCardPlacement.DEFAULT.x
                        && saved.y == NavigationCardPlacement.DEFAULT.y && !page.output().isShowing(),
                        "Reset restores default without selecting any screen");
            });
        } finally {
            runner.runOnMainSync(page::finish);
            NavigationCardPlacement.DEFAULT.save(runner.getTargetContext());
        }
    }

    private void snapshot(Instrumentation runner, File folder, String name, int icon, boolean lyrics, int tint)
            throws Exception {
        StudyScene scene = new StudyScene(runner.getTargetContext().getAssets());
        Bitmap artwork = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888);
        Bitmap image = Bitmap.createBitmap(1920, 720, Bitmap.Config.ARGB_8888);
        try {
            artwork.eraseColor(tint);
            Canvas artworkCanvas = new Canvas(artwork);
            android.graphics.Paint detail = new android.graphics.Paint();
            detail.setColor(0xffeeeeee);
            for (int y = 0; y < 64; y += 16) for (int x = 0; x < 64; x += 16)
                if ((x + y) % 32 == 0) artworkCanvas.drawRect(x, y, x + 8, y + 8, detail);
            scene.setParkedPreview(true);
            scene.setParkedFit(true);
            scene.setMedia(new MediaFrame(new MediaMetadata.Builder()
                    .putString(MediaMetadata.METADATA_KEY_MEDIA_ID, "synthetic-navigation")
                    .putString(MediaMetadata.METADATA_KEY_TITLE, "合成导航测试 · 非真实路口")
                    .putString(MediaMetadata.METADATA_KEY_ARTIST, "仅用于安卓9绘制验证")
                    .putBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART, artwork)
                    .putString("android.media.metadata.LYRIC", "[00:00.00]导航卡与封面歌词独立显示").build(), null), 0);
            scene.setLyrics(lyrics, 0);
            long now = SystemClock.uptimeMillis();
            scene.setNavigationGuidance(NavigationProtocol.decode("{\"protocolId\":30407,\"data\":{\"newIcon\":"
                    + icon + ",\"segRemainDis\":500,\"nextRoadName\":\"合成测试道路\"}}", now).guidance);
            scene.setTrafficCountdown(TrafficLightCountdown.live(TrafficLightCountdown.Phase.RED, 18, 4, now));
            scene.setNavigationRoute(NavigationProtocol.decode("{\"protocolId\":30435,\"data\":{\"totalDistance\":1000,"
                    + "\"remainDistance\":600,\"tmcInfoList\":[{\"distance\":200,\"status\":1},"
                    + "{\"distance\":400,\"status\":3}]}}", now).route);
            scene.draw(new Canvas(image), 1920, 720, 12000);
            ThemeViewport viewport = ThemeViewport.of(1920, 720, true);
            require((image.getPixel(0, 0) >>> 24) == 0, "Fitted perimeter stays transparent");
            if (icon == 2) {
                // The cluster no longer draws the frosted 820x90 card: guidance is the plain
                // junction text above the compact light capsule. Scan that band instead of
                // probing a fixed pixel that belonged to the removed card.
                int x0 = Math.round(viewport.x + StudyScene.CLUSTER_LIGHT_LEFT * viewport.scale);
                int x1 = Math.round(viewport.x
                        + (StudyScene.CLUSTER_LIGHT_LEFT + 220) * viewport.scale);
                int y0 = Math.round(viewport.y + (StudyScene.CLUSTER_LIGHT_TOP - 64) * viewport.scale);
                int y1 = Math.round(viewport.y + (StudyScene.CLUSTER_LIGHT_TOP - 4) * viewport.scale);
                boolean reached = false;
                for (int y = y0; y < y1 && !reached; y++)
                    for (int x = x0; x < x1; x++) {
                        int rgb = image.getPixel(x, y) & 0xffffff;
                        if (((rgb >> 16) & 255) + ((rgb >> 8) & 255) + (rgb & 255) > 480) {
                            reached = true;
                            break;
                        }
                    }
                require(reached, "Fitted guide reaches Canvas");
            }
            try (FileOutputStream file = new FileOutputStream(new File(folder, name))) {
                if (!image.compress(Bitmap.CompressFormat.PNG, 100, file)) throw new AssertionError("PNG export");
            }
        } finally { scene.dispose(); artwork.recycle(); image.recycle(); }
    }

    private static boolean containsColor(Bitmap image, int x0, int y0, int x1, int y1, int target) {
        int tr = (target >> 16) & 255, tg = (target >> 8) & 255, tb = target & 255;
        for (int y = Math.max(0, y0); y < Math.min(image.getHeight(), y1); y++)
            for (int x = Math.max(0, x0); x < Math.min(image.getWidth(), x1); x++) {
                int rgb = image.getPixel(x, y) & 0xffffff;
                if (Math.abs(((rgb >> 16) & 255) - tr)
                        + Math.abs(((rgb >> 8) & 255) - tg)
                        + Math.abs((rgb & 255) - tb) < 30) return true;
            }
        return false;
    }

    private void require(boolean success, String message) {
        if (!success) throw new AssertionError(message);
        checks++;
    }
}
