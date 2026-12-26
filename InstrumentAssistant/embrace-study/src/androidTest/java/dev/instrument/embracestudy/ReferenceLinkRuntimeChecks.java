package dev.instrument.embracestudy;

import android.app.Activity;
import android.app.Instrumentation;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.media.MediaMetadata;
import android.os.Binder;
import android.os.Build;
import android.os.Bundle;
import android.os.Parcel;
import android.os.SystemClock;
import com.autonavi.amapauto.aidl.IJsonProtocolInterface;
import com.autonavi.amapauto.aidl.IJsonProtocolReceiveInterface;
import dev.instrument.recovered.EmbraceGeometry;
import java.io.File;
import java.io.FileOutputStream;
import java.nio.charset.StandardCharsets;
import org.json.JSONArray;
import org.json.JSONObject;

/** Real API28 Binder/Canvas, but synthetic telemetry. Does not install a fake OEM service. */
final class ReferenceLinkRuntimeChecks {
    private int checks;
    void run(Instrumentation runner) {
        try {
            require(Build.VERSION.SDK_INT == 28 && SimulatorGate.allowed(), "Owned Android9 emulator only");
            int[] registrations = {0};
            IJsonProtocolReceiveInterface receiver = new IJsonProtocolReceiveInterface.Stub() {
                public void received(String json) {}
                public String receivedSync(String json) { return null; }
            };
            Binder wire = new Binder() {
                @Override protected boolean onTransact(int code, Parcel in, Parcel out, int flags) {
                    if (code != 2 && code != 3) throw new AssertionError("Unexpected request");
                    in.enforceInterface(NavigationJsonBridge.DESCRIPTOR);
                    if (!"our-fixture-client".equals(in.readString()) || in.readStrongBinder() != receiver.asBinder())
                        throw new AssertionError("Wire layout mismatch");
                    registrations[0]++;
                    out.writeNoException();
                    return true;
                }
            };
            IJsonProtocolInterface client = IJsonProtocolInterface.Stub.asInterface(wire);
            client.registerReceive("our-fixture-client", receiver);
            client.unregisterCallback("our-fixture-client", receiver);
            require(registrations[0] == 2, "Observed Binder transaction order on API28");
            String[] delivered = {null};
            IJsonProtocolReceiveInterface callback = new IJsonProtocolReceiveInterface.Stub() {
                public void received(String json) { delivered[0] = json; }
                public String receivedSync(String json) { delivered[0] = json; return null; }
            };
            for (int code : new int[] {1, 2}) {
                Parcel in = Parcel.obtain(), out = Parcel.obtain();
                try {
                    in.writeInterfaceToken("com.autonavi.amapauto.aidl.IJsonProtocolReceiveInterface");
                    in.writeString("fixture");
                    if (!callback.asBinder().transact(code, in, out, 0)) throw new AssertionError("Callback rejected");
                    out.readException();
                    if (code == 2 && out.readString() != null) throw new AssertionError("Sync reply should be null");
                } finally { in.recycle(); out.recycle(); }
            }
            require("fixture".equals(delivered[0]), "Both callback transactions work");
            long now = SystemClock.uptimeMillis();
            NavigationProtocol.Update red = NavigationProtocol.decode(
                    "{\"protocolId\":80189,\"data\":{\"trafficLightStatus\":2,\"dir\":0,\"redLightCountDownSeconds\":18}}", now);
            require(red.light.read(now).seconds == 18 && red.light.read(now + 3000).seconds == -1,
                    "Source seconds expire without inventing the next phase");
            NavigationProtocol.Update multi = NavigationProtocol.decode(
                    "{\"protocolId\":80194,\"data\":{\"data\":[{},{}]}}", now);
            require(multi.lightChanged && multi.light.mode == TrafficLightCountdown.Mode.WAITING,
                    "Ambiguous direction remains unknown");
            NavigationRoute route = NavigationProtocol.decode(
                    "{\"protocolId\":30435,\"data\":{\"totalDistance\":1000,\"remainDistance\":600,"
                            + "\"tmcInfoList\":[{\"distance\":200,\"status\":1},{\"distance\":400,\"status\":3}]}}", now).route;
            require(route.mode == NavigationRoute.Mode.LIVE && route.visible(now) && !route.visible(now + 15000),
                    "Route snapshot and expiry");
            long received = SystemClock.elapsedRealtime();
            JSONObject report = new JSONObject().put("sensor_manager_created", true).put("signals", new JSONArray()
                    .put(sample("SENSOR_TYPE_CAR_SPEED", 10, received))
                    .put(sample("SENSOR_TYPE_CAR_SPEED_FROM_IPK", 20, received))
                    .put(sample("SENSOR_TYPE_RPM", 900, received)));
            VehicleReferenceFrame values = VehicleReferenceFrame.fromProbe(report, received);
            require(values.speed.value == 72 && values.rpm.value == 900
                    && !values.hasSpeed(received + 2000), "Reference conversion, IPK precedence and expiry");
            JSONObject rejected = sample("SENSOR_TYPE_RPM", 900, received).put("subscription_status", "registration_rejected");
            VehicleReferenceFrame missing = VehicleReferenceFrame.fromProbe(new JSONObject()
                    .put("sensor_manager_created", true).put("signals", new JSONArray().put(rejected)), received);
            require(!missing.hasRpm(received), "Rejected subscription cannot reach gauges");
            NavigationProtocol.Update green = NavigationProtocol.decode(
                    "{\"protocolId\":80189,\"data\":{\"trafficLightStatus\":5,"
                            + "\"greenLightCountDownSeconds\":0,\"greenLightLastSecond\":9}}", now);
            require(green.light.read(now).seconds == 9, "Green zero uses source last-second fallback");
            NavigationProtocol.Update filtered = NavigationProtocol.decode(
                    "{\"protocolId\":30435,\"data\":{\"totalDistance\":1000,\"remainDistance\":600,"
                            + "\"tmcInfoList\":[null,{\"distance\":0,\"status\":1},{\"distance\":400,\"status\":3}]}}", now);
            require(filtered.route.mode == NavigationRoute.Mode.LIVE && filtered.route.count() == 1,
                    "Invalid TMC segments do not erase valid source segments");
            JSONObject extended = new JSONObject().put("sensor_manager_created", true)
                    .put("public_event_constants", new JSONObject().put("IGNITION_STATE_OFF", 16_777_217)
                            .put("GEAR_PARK", 123).put("GEAR_DRIVE", 126))
                    .put("signals", new JSONArray().put(sample("SENSOR_TYPE_RPM", 900, received))
                            .put(event("SENSOR_TYPE_IGNITION_STATE", 16_777_217, received))
                            .put(event("SENSOR_TYPE_GEAR", 126, received))
                            .put(sample("TYPE_INS_FUEL_CONSUMPTION", 7.3, received))
                            .put(sample("TYPE_AVG_FUEL_CONSUMPTION", 8.4, received))
                            .put(sample("TYPE_AVG_FUEL_CONSUMPTION_ONE_IGNITION", 6.2, received)));
            VehicleReferenceFrame expanded = VehicleReferenceFrame.fromProbe(extended, received);
            require(expanded.ignition.value == 16_777_217 && expanded.rpm.value == 0
                            && expanded.contradictsParking(received),
                    "Exact integer event enums filter RPM and detect known nonpark gear");
            require(Math.abs(expanded.fuel.current(true, received).value - 6.2) < .01
                            && expanded.fuel.current(false, received).unit == FuelConsumption.Unit.RAW_REFERENCE,
                    "Ignition-average priority keeps fuel units uncalibrated");
            JSONObject conflict = new JSONObject(extended.toString());
            conflict.getJSONArray("signals").getJSONObject(2).getJSONObject("callback").put("raw_value", 123);
            conflict.getJSONArray("signals").put(sample("SENSOR_TYPE_CAR_SPEED", 1, received))
                    .put(sample("SENSOR_TYPE_CAR_SPEED_FROM_IPK", 0, received));
            VehicleReferenceFrame moving = VehicleReferenceFrame.fromProbe(conflict, received);
            require(expanded.fuel.current(true, received + 2000) == null
                            && !expanded.contradictsParking(received + 2000)
                            && moving.speed.value == 0 && moving.contradictsParking(received)
                            && !moving.contradictsParking(received + 2000),
                    "Parking guard uses either fresh speed source, never expired signals");
            File folder = new File(runner.getTargetContext().getFilesDir(), "reference-link-checks");
            if (!folder.isDirectory() && !folder.mkdirs()) throw new IllegalStateException("No evidence folder");
            runner.runOnMainSync(() -> {
                try {
                    StudyScene scene = new StudyScene(runner.getTargetContext().getAssets());
                    Bitmap image = Bitmap.createBitmap(1920, 720, Bitmap.Config.ARGB_8888);
                    try {
                        scene.setParkedPreview(true);
                        scene.setMedia(new MediaFrame(new MediaMetadata.Builder()
                                .putString(MediaMetadata.METADATA_KEY_MEDIA_ID, "parked-no-song")
                                .putString(MediaMetadata.METADATA_KEY_TITLE, "合成接口测试 / 非真实车辆").build(), null), 0);
                        long time = SystemClock.elapsedRealtime();
                        scene.setVehicleReference(VehicleReferenceFrame.fromProbe(new JSONObject()
                                .put("sensor_manager_created", true).put("signals", new JSONArray()
                                        .put(sample("SENSOR_TYPE_CAR_SPEED", 20, time))
                                        .put(sample("SENSOR_TYPE_RPM", 900, time))), time));
                        scene.setTrafficCountdown(red.light);
                        scene.setNavigationRoute(route);
                        scene.draw(new Canvas(image), 1920, 720, 4000);
                        require((image.getPixel(0, 0) >>> 24) == 0, "Canvas keeps transparent perimeter");
                        EmbraceGeometry geometry = EmbraceGeometry.INSET;
                        require(whiteMarker(image, geometry, false, 72f / 260)
                                && whiteMarker(image, geometry, true, 900f / 8000),
                                "Reference inputs reach both recovered indicators");
                        try (FileOutputStream out = new FileOutputStream(new File(folder, "reference-fixture.png"))) {
                            if (!image.compress(Bitmap.CompressFormat.PNG, 100, out)) throw new AssertionError("Image failed");
                        }
                    } finally { scene.dispose(); image.recycle(); }
                } catch (Exception failure) { throw new IllegalStateException(failure); }
            });
            verifyOptIn(runner);
            JSONObject facts = new JSONObject().put("android_api", 28).put("runtime_checks_passed", checks)
                    .put("telemetry_input", "synthetic_numeric_fixtures").put("vehicle_connected", false)
                    .put("real_navigation_verified", false).put("physical_instrument_verified", false)
                    .put("binder_wire_api28_verified", true).put("reference_gauge_canvas_verified", true)
                    .put("parked_opt_in_missing_endpoints_verified", true);
            if (checks != 17) throw new AssertionError("Check count mismatch: " + checks);
            try (FileOutputStream out = new FileOutputStream(new File(folder, "reference.json"))) {
                out.write(facts.toString(2).getBytes(StandardCharsets.UTF_8));
            }
            Bundle result = new Bundle();
            result.putString("stream", "\n17 reference link runtime checks passed; synthetic fixtures only, no vehicle.\n");
            runner.finish(Activity.RESULT_OK, result);
        } catch (Throwable failure) {
            Bundle result = new Bundle();
            java.io.StringWriter stack = new java.io.StringWriter();
            failure.printStackTrace(new java.io.PrintWriter(stack));
            result.putString("stream", "\nFAIL reference link: " + stack + "\n");
            runner.finish(Activity.RESULT_CANCELED, result);
        }
    }
    private void verifyOptIn(Instrumentation runner) throws Exception {
        ParkedProjectionActivity[] page = {null};
        android.media.ImageReader[] reader = {null};
        android.hardware.display.VirtualDisplay[] display = {null};
        boolean[] complete = {false};
        java.util.concurrent.atomic.AtomicReference<Throwable> failure = new java.util.concurrent.atomic.AtomicReference<>();
        try {
            runner.runOnMainSync(() -> {
                try {
                    reader[0] = android.media.ImageReader.newInstance(1920, 1080,
                            android.graphics.PixelFormat.RGBA_8888, 2);
                    reader[0].setOnImageAvailableListener(source -> {
                        try (android.media.Image image = source.acquireLatestImage()) {
                            // Drain the fixture surface without retaining compositor frames.
                        }
                    }, new android.os.Handler(android.os.Looper.getMainLooper()));
                    display[0] = runner.getTargetContext().getSystemService(android.hardware.display.DisplayManager.class)
                            .createVirtualDisplay("owned-reference-opt-in", 1920, 1080, 320,
                                    reader[0].getSurface(),
                                    android.hardware.display.DisplayManager.VIRTUAL_DISPLAY_FLAG_PRESENTATION);
                    if (display[0] == null) throw new AssertionError("Owned display was not created");
                } catch (Throwable problem) { failure.set(problem); }
            });
            if (failure.get() != null) throw new AssertionError(failure.get());
            // Finish display initialization before the production safety listener is attached.
            runner.waitForIdleSync();
            SystemClock.sleep(300);
            runner.waitForIdleSync();
            page[0] = (ParkedProjectionActivity) runner.startActivitySync(
                    new android.content.Intent(runner.getTargetContext(), ParkedProjectionActivity.class)
                            .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK));
            runner.runOnMainSync(() -> {
                try {
                    if (!page[0].output().start(display[0].getDisplay().getDisplayId(),
                            true, true, true, false, false, true, true))
                        throw new AssertionError("Reference mode did not start: " + page[0].output().message());
                    android.view.WindowManager.LayoutParams attrs = page[0].output().attributes();
                    require(attrs.width == 1920 && attrs.height == 720 && attrs.x == 0 && attrs.y == 0
                                    && attrs.type == 2037,
                            "Full-width origin geometry on owned 320dpi virtual display");
                } catch (Throwable problem) { failure.set(problem); }
            });
            if (failure.get() != null) throw new AssertionError(failure.get());
            long end = SystemClock.uptimeMillis() + 5000;
            while (!complete[0] && SystemClock.uptimeMillis() < end) {
                runner.runOnMainSync(() -> {
                    complete[0] = page[0].output().dataStatus().contains("api_not_visible")
                            && page[0].output().dataStatus().contains("service_missing");
                });
                if (!complete[0]) SystemClock.sleep(50);
            }
            runner.runOnMainSync(() -> {
                StudyView view = page[0].output().themeView();
                if (view == null || view.vehicleReference().hasSpeed(SystemClock.elapsedRealtime())
                        || view.vehicleReference().hasRpm(SystemClock.elapsedRealtime())
                        || view.trafficCountdown().mode != TrafficLightCountdown.Mode.WAITING)
                    failure.set(new AssertionError("Missing OEM endpoints produced readings"));
                if (!complete[0]) failure.set(new AssertionError("Missing endpoint status: "
                        + page[0].output().dataStatus() + "; output: " + page[0].output().message()));
                page[0].output().stop();
            });
            if (failure.get() != null) throw new AssertionError(failure.get());
            require(complete[0] && failure.get() == null, "Opt-in missing endpoints stay empty and stoppable");
        } finally {
            runner.runOnMainSync(() -> {
                if (page[0] != null) page[0].output().close();
                if (display[0] != null) display[0].release();
                if (reader[0] != null) reader[0].close();
                if (page[0] != null) page[0].finish();
            });
        }
    }
    private void require(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
        checks++;
    }
    private static JSONObject sample(String field, double value, long received) throws Exception {
        return new JSONObject().put("field", field).put("support", "active")
                .put("subscription_status", "accepted_waiting_callback")
                .put("callback", new JSONObject().put("raw_value", value)
                        .put("status", "callback_received_unverified").put("received_elapsed_ms", received));
    }
    private static JSONObject event(String field, int value, long received) throws Exception {
        JSONObject sample = sample(field, value, received);
        sample.getJSONObject("callback").put("kind", "event").put("raw_value", value);
        return sample;
    }
    private static boolean whiteMarker(Bitmap image, EmbraceGeometry geometry, boolean right, float fraction) {
        int cx = Math.round(geometry.x(fraction, 0, right)), cy = Math.round(geometry.y(fraction, 0, right));
        for (int y = cy - 4; y <= cy + 4; y++)
            for (int x = cx - 4; x <= cx + 4; x++)
                if (x >= 0 && x < image.getWidth() && y >= 0 && y < image.getHeight()
                        && image.getPixel(x, y) == 0xffffffff) return true;
        return false;
    }
}
