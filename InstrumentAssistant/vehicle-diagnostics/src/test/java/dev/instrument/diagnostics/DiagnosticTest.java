package dev.instrument.diagnostics;

import static org.junit.Assert.*;
import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.os.Looper;
import android.os.Parcel;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowActivity;
import org.robolectric.shadows.ShadowToast;
import org.robolectric.util.ReflectionHelpers;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class DiagnosticTest {
    @Test public void android9CompatibilityPackageKeepsVersionAndTargetExplicit() throws Exception {
        JSONObject app = new JSONObject(DiagnosticReport.collect(RuntimeEnvironment.getApplication()))
                .getJSONObject("own_application");
        assertEquals(28, app.getInt("target_sdk"));
        assertEquals(7, app.getInt("version_code"));
        assertEquals("0.2.4-evidence", app.getString("version_name"));
    }

    @Test public void reportContainsPublicSystemAndDisplaysButNoUniqueIdentifiers() throws Exception {
        JSONObject report = new JSONObject(DiagnosticReport.collect(RuntimeEnvironment.getApplication()));
        assertEquals(2, report.getInt("schema_version"));
        assertFalse(report.getBoolean("physical_output_attempted"));
        assertEquals(28, report.getJSONObject("system").getInt("sdk_int"));
        assertTrue(report.getJSONArray("visible_displays").length() > 0);
        assertTrue(report.getString("adb_status").contains("未知"));
        for (String key : new String[] {"serial", "vin", "android_id", "fingerprint", "imei",
                "imsi", "mac_address", "ip_address", "display_name", "unique_id"}) {
            assertFalse("Unexpected field " + key, report.toString().contains("\"" + key + "\""));
        }
        assertEquals(0, report.getJSONObject("own_application")
                .getJSONArray("requested_permissions").length());
        assertTrue(report.getJSONObject("own_permissions").getString("scope").contains("仅本诊断应用"));
        assertTrue(report.getJSONArray("visible_displays").getJSONObject(0).getString("role").contains("未知"));
    }

    @Test public void activityExposesChineseButtonsAndReport() throws Exception {
        try (ActivityController<DiagnosticActivity> controller =
                Robolectric.buildActivity(DiagnosticActivity.class).setup()) {
            DiagnosticActivity activity = controller.get();
            ready(activity);
            View root = activity.findViewById(android.R.id.content);
            assertNotNull(button(root, "刷新报告"));
            assertNotNull(button(root, "复制报告"));
            assertNotNull(button(root, "导出报告"));
            assertNotNull(button(root, activity.getString(R.string.save_local)));
            assertEquals(2, new JSONObject(activity.report()).getInt("schema_version"));
        }
    }

    @Test public void exportOnlyRequestsUserSelectedDocument() throws Exception {
        try (ActivityController<DiagnosticActivity> controller =
                Robolectric.buildActivity(DiagnosticActivity.class).setup()) {
            ready(controller.get());
            controller.get().exportReport();
            ready(controller.get());
            ShadowActivity.IntentForResult request = Shadows.shadowOf(controller.get()).getNextStartedActivityForResult();
            assertEquals(Intent.ACTION_CREATE_DOCUMENT, request.intent.getAction());
            assertEquals("application/json", request.intent.getType());
            assertTrue(request.intent.hasCategory(Intent.CATEGORY_OPENABLE));
            assertEquals("vehicle-diagnostic.json", request.intent.getStringExtra(Intent.EXTRA_TITLE));
            assertEquals(DiagnosticActivity.EXPORT_REPORT, request.requestCode);
        }
    }

    @Test public void cancelledExportDoesNotDiscardReport() throws Exception {
        try (ActivityController<DiagnosticActivity> controller =
                Robolectric.buildActivity(DiagnosticActivity.class).setup()) {
            DiagnosticActivity activity = controller.get();
            ready(activity);
            String before = activity.report();
            activity.exportReport();
            ready(activity);
            activity.onActivityResult(DiagnosticActivity.EXPORT_REPORT, Activity.RESULT_CANCELED, null);
            assertEquals(before, activity.report());
            assertEquals(activity.getString(R.string.export_cancelled), ShadowToast.getTextOfLatestToast());
        }
    }

    @Test public void missingExportUriIsHandled() throws Exception {
        try (ActivityController<DiagnosticActivity> controller =
                Robolectric.buildActivity(DiagnosticActivity.class).setup()) {
            DiagnosticActivity activity = controller.get();
            ready(activity);
            activity.exportReport();
            ready(activity);
            activity.onActivityResult(DiagnosticActivity.EXPORT_REPORT, Activity.RESULT_OK, new Intent());
            assertEquals(activity.getString(R.string.export_failed), ShadowToast.getTextOfLatestToast());
        }
    }

    @Test public void reportSnapshotSurvivesActivityRecreation() throws Exception {
        Bundle saved = new Bundle();
        String report;
        try (ActivityController<DiagnosticActivity> controller =
                Robolectric.buildActivity(DiagnosticActivity.class).setup()) {
            ready(controller.get());
            report = controller.get().report();
            controller.get().exportReport();
            ready(controller.get());
            controller.saveInstanceState(saved);
        }
        assertNull(saved.getString("pending_export"));
        assertNull(saved.getString("report"));
        assertEquals(report, new DiagnosticFiles(RuntimeEnvironment.getApplication())
                .loadPending(saved.getString("pending_export_key")));
        try (ActivityController<DiagnosticActivity> controller =
                Robolectric.buildActivity(DiagnosticActivity.class).create(saved).start().resume().visible()) {
            DiagnosticActivity activity = controller.get();
            ready(activity);
            assertEquals(report, activity.report());
            assertTrue(button(activity.findViewById(android.R.id.content),
                    activity.getString(R.string.save_local)).isEnabled());
            assertTrue(button(activity.findViewById(android.R.id.content), "复制报告").isEnabled());
            Uri uri = Uri.parse("content://diagnostic-tests/recreated");
            ByteArrayOutputStream output = new ByteArrayOutputStream();
            Shadows.shadowOf(activity.getContentResolver()).registerOutputStream(uri, output);
            Shadows.shadowOf(activity.getContentResolver()).registerInputStreamSupplier(
                    uri, () -> new ByteArrayInputStream(output.toByteArray()));
            activity.onActivityResult(DiagnosticActivity.EXPORT_REPORT, Activity.RESULT_OK, new Intent().setData(uri));
            ready(activity);
            assertEquals(report, output.toString(StandardCharsets.UTF_8));
            assertEquals(activity.getString(R.string.exported), activity.status());
        }
    }

    @Test public void exportedBytesAreUtf8AndMatchShownSnapshot() throws Exception {
        String report = DiagnosticReport.collect(RuntimeEnvironment.getApplication());
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        DiagnosticReport.write(output, report);
        assertEquals(report, output.toString(StandardCharsets.UTF_8));
        assertTrue(new JSONObject(output.toString(StandardCharsets.UTF_8)).has("visible_displays"));
    }

    @Test(expected = IOException.class) public void unavailableOutputFailsCleanly() throws Exception {
        DiagnosticReport.write(null, "{}");
    }

    @Test public void providerRuntimeFailureRetainsBackupAndLocalFallbackWorks() throws Exception {
        try (ActivityController<DiagnosticActivity> controller = Robolectric.buildActivity(DiagnosticActivity.class).setup()) {
            DiagnosticActivity activity = controller.get();
            ready(activity);
            String before = activity.report();
            Uri uri = Uri.parse("content://diagnostic-tests/unsupported");
            Shadows.shadowOf(activity.getContentResolver()).registerOutputStreamSupplier(
                    uri, () -> { throw new UnsupportedOperationException("test only"); });
            activity.exportReport();
            ready(activity);
            activity.onActivityResult(DiagnosticActivity.EXPORT_REPORT, Activity.RESULT_OK, new Intent().setData(uri));
            ready(activity);
            assertTrue(activity.status().contains("UnsupportedOperationException"));
            assertFalse(activity.busy());
            assertEquals(before, activity.report());
            assertEquals(before, new DiagnosticFiles(activity).loadLatest());
            activity.saveToAppDirectory();
            ready(activity);
            assertTrue(activity.status().contains("已保存并校验"));
        }
    }

    @Test public void closeFailureCannotBeAnnouncedAsSuccess() throws Exception {
        try (ActivityController<DiagnosticActivity> controller = Robolectric.buildActivity(DiagnosticActivity.class).setup()) {
            DiagnosticActivity activity = controller.get();
            ready(activity);
            Uri uri = Uri.parse("content://diagnostic-tests/close-failure");
            Shadows.shadowOf(activity.getContentResolver()).registerOutputStream(uri, new ByteArrayOutputStream() {
                @Override public void close() { throw new IllegalStateException("test close"); }
            });
            activity.exportReport();
            ready(activity);
            activity.onActivityResult(DiagnosticActivity.EXPORT_REPORT, Activity.RESULT_OK, new Intent().setData(uri));
            ready(activity);
            assertTrue(activity.status().contains("IllegalStateException"));
            assertNotEquals(activity.getString(R.string.exported), activity.status());
            assertNotNull(activity.report());
        }
    }

    @Test public void largeReportStaysOutOfBundleViewStateAndClipboard() throws Exception {
        try (ActivityController<DiagnosticActivity> controller = Robolectric.buildActivity(DiagnosticActivity.class).setup()) {
            DiagnosticActivity activity = controller.get();
            ready(activity);
            String large = new JSONObject().put("schema_version", 2).put("test_padding", "x".repeat(600_000)).toString();
            new DiagnosticFiles(activity).saveLatest(large);
            ReflectionHelpers.setField(activity, "report", large);
            android.widget.TextView reportView = ReflectionHelpers.getField(activity, "reportView");
            reportView.setText(large);
            assertFalse(reportView.isSaveEnabled());
            activity.copyReport();
            assertEquals(activity.getString(R.string.copy_too_large), activity.status());
            activity.exportReport();
            ready(activity);
            Bundle saved = new Bundle();
            controller.saveInstanceState(saved);
            Parcel parcel = Parcel.obtain();
            try {
                parcel.writeBundle(saved);
                assertTrue("Report duplicated into Binder state", parcel.dataSize() < 16_384);
            } finally { parcel.recycle(); }
            assertEquals(large, new DiagnosticFiles(activity).loadPending(saved.getString("pending_export_key")));
        }
    }

    @Test public void blockedDocumentWriterDoesNotBlockUiThread() throws Exception {
        CountDownLatch started = new CountDownLatch(1), release = new CountDownLatch(1);
        try (ActivityController<DiagnosticActivity> controller = Robolectric.buildActivity(DiagnosticActivity.class).setup()) {
            DiagnosticActivity activity = controller.get();
            ready(activity);
            Uri uri = Uri.parse("content://diagnostic-tests/slow");
            ByteArrayOutputStream output = new ByteArrayOutputStream();
            Shadows.shadowOf(activity.getContentResolver()).registerOutputStream(uri, new OutputStream() {
                @Override public void write(int value) { output.write(value); }
                @Override public void write(byte[] values) throws IOException {
                    assertNotSame(Looper.getMainLooper(), Looper.myLooper());
                    started.countDown();
                    try {
                        if (!release.await(5, TimeUnit.SECONDS)) throw new IOException("Test writer not released");
                    } catch (InterruptedException failure) { throw new IOException(failure); }
                    output.write(values);
                }
            });
            Shadows.shadowOf(activity.getContentResolver()).registerInputStreamSupplier(
                    uri, () -> new ByteArrayInputStream(output.toByteArray()));
            activity.exportReport();
            ready(activity);
            activity.onActivityResult(DiagnosticActivity.EXPORT_REPORT, Activity.RESULT_OK, new Intent().setData(uri));
            assertTrue(started.await(5, TimeUnit.SECONDS));
            assertTrue(activity.busy());
            assertNotNull(activity.report());
            release.countDown();
            ready(activity);
            assertFalse(activity.busy());
            assertEquals(activity.getString(R.string.exported), activity.status());
        } finally { release.countDown(); }
    }

    private static void ready(DiagnosticActivity activity) throws Exception {
        activity.awaitWorker();
        Shadows.shadowOf(Looper.getMainLooper()).idle();
    }

    private static Button button(View view, String text) {
        if (view instanceof Button && text.contentEquals(((Button) view).getText())) return (Button) view;
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                Button found = button(group.getChildAt(i), text);
                if (found != null) return found;
            }
        }
        return null;
    }
}
