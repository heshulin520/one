package dev.instrument.diagnostics;

import static org.junit.Assert.*;
import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageInfo;
import android.content.pm.ServiceInfo;
import java.nio.file.Files;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class EvidenceInventoryTest {
    public static final class State { static boolean initialized; }
    public static abstract class PublicCallback {
        static { State.initialized = true; }
        public static int SignalId_SPEED = 73458;
        public abstract void onChangeEvent(int number);
        public static void getInstance() { throw new AssertionError("Not allowed to invoke"); }
    }

    @Test public void callbackShapeAndConstructorsDoNotInitializeOrReadValues() throws Exception {
        State.initialized = false;
        JSONObject out = ConnectionGapInventory.probe(getClass().getName() + "$PublicCallback", getClass().getClassLoader());
        assertTrue(out.getBoolean("is_abstract"));
        assertFalse(out.getBoolean("is_interface"));
        assertTrue(out.getJSONArray("public_constructors").length() > 0);
        assertFalse(State.initialized);
        assertFalse(out.getBoolean("methods_invoked"));
        assertFalse(out.getBoolean("field_values_read"));
        assertFalse(out.toString().contains("73458"));
        assertTrue(out.isNull("usable"));
    }

    @Test public void identityUsesRandomReportIdsAndNoPersistentVehicleIdentity() throws Exception {
        Context context = RuntimeEnvironment.getApplication();
        JSONObject first = ReportIdentity.create(context), second = ReportIdentity.create(context);
        assertNotEquals(first.getString("report_id"), second.getString("report_id"));
        assertTrue(first.getJSONObject("device_family").has("build_display"));
        assertTrue(first.getJSONObject("installed_test_apps").has("dev.instrument.embracestudy"));
        assertFalse(first.getBoolean("automatic_upload_enabled"));
        for (String name : new String[] {"serial", "vin", "android_id", "ip_address", "fingerprint"})
            assertFalse(first.toString().contains("\"" + name + "\""));
    }

    @Test public void gapInventoryIncludesAuditedDimAndCarSignalAndNoWrites() throws Exception {
        JSONObject report = new JSONObject(DiagnosticReport.collect(RuntimeEnvironment.getApplication()));
        JSONObject gaps = report.getJSONObject("vehicle_interfaces").getJSONObject("connection_gap_inventory");
        assertEquals(12, gaps.getJSONArray("probes").length());
        assertEquals(6, gaps.getJSONArray("probes").getJSONObject(0).getJSONArray("requested_field_names").length());
        assertFalse(gaps.getJSONArray("probes").getJSONObject(0).getBoolean("requested_fields_are_observations"));
        assertTrue(gaps.toString().contains("CarSignalManager"));
        assertTrue(gaps.toString().contains("DIMProtocolManager"));
        assertFalse(gaps.getBoolean("dim_writes_attempted"));
        assertFalse(report.getJSONObject("collection_checklist").getBoolean("vehicle_integration_verified"));
    }

    @Test public void explicitServiceMetadataCanExistWithoutMatchingIntentAction() throws Exception {
        Context context = RuntimeEnvironment.getApplication();
        PackageInfo pkg = new PackageInfo();
        pkg.packageName = "com.geely.map";
        pkg.applicationInfo = new ApplicationInfo();
        pkg.applicationInfo.packageName = pkg.packageName;
        pkg.applicationInfo.enabled = true;
        ServiceInfo service = new ServiceInfo();
        service.name = "com.autonavi.amapauto.protocol.service.JsonProtocolService";
        service.packageName = pkg.packageName;
        service.applicationInfo = pkg.applicationInfo;
        service.enabled = true;
        service.exported = true;
        pkg.services = new ServiceInfo[] {service};
        Shadows.shadowOf(context.getPackageManager()).installPackage(pkg);
        JSONObject inventory = NavigationServiceInventory.collect(context);
        assertEquals("visible_metadata_only", inventory.getJSONObject("explicit_osn_service").getString("status"));
        assertFalse(inventory.getBoolean("binding_attempted"));
        assertEquals(0, inventory.getJSONArray("services").length());
    }

    @Test public void permissionScopeDoesNotBorrowAssistantOrDiagnosticPrivileges() throws Exception {
        Context context = RuntimeEnvironment.getApplication();
        PackageInfo helper = new PackageInfo();
        helper.packageName = "dev.instrument.embracestudy";
        helper.applicationInfo = new ApplicationInfo();
        helper.applicationInfo.packageName = helper.packageName;
        Shadows.shadowOf(context.getPackageManager()).installPackage(helper);
        PackageInfo vendor = new PackageInfo();
        vendor.packageName = "com.geely.test";
        vendor.applicationInfo = new ApplicationInfo();
        vendor.applicationInfo.packageName = vendor.packageName;
        ServiceInfo service = new ServiceInfo();
        service.name = vendor.packageName + ".DimService";
        service.applicationInfo = vendor.applicationInfo;
        service.permission = "com.geely.permission.TEST_DIM";
        vendor.services = new ServiceInfo[] {service};
        Shadows.shadowOf(context.getPackageManager()).installPackage(vendor);
        JSONObject state = VehicleInterfaceInventory.collect(context).getJSONArray("related_packages")
                .getJSONObject(1).getJSONArray("services").getJSONObject(0)
                .getJSONObject("required_permission_metadata").getJSONObject("assistant_permission_state");
        assertEquals(helper.packageName, state.getString("scope_package"));
        assertFalse(state.getBoolean("granted"));
        assertFalse(state.getBoolean("app_op_checked"));
        assertFalse(state.getBoolean("component_access_verified"));
    }

    @Test public void localOutputKeepsPreviousSessionArchiveWhenLatestChanges() throws Exception {
        Context context = RuntimeEnvironment.getApplication();
        DiagnosticFiles files = new DiagnosticFiles(context);
        JSONObject first = new JSONObject().put("schema_version", 2).put("report_identity", ReportIdentity.create(context));
        java.io.File output = files.saveToAppDirectory(first.toString());
        java.io.File archive = new java.io.File(new java.io.File(output.getParentFile(), "history"),
                first.getJSONObject("report_identity").getString("report_id") + ".json");
        files.saveToAppDirectory(new JSONObject().put("schema_version", 2)
                .put("report_identity", ReportIdentity.create(context)).toString());
        assertEquals(first.toString(), new String(Files.readAllBytes(archive.toPath()), java.nio.charset.StandardCharsets.UTF_8));
        assertNotEquals(first.toString(), new String(Files.readAllBytes(output.toPath()), java.nio.charset.StandardCharsets.UTF_8));
    }
}
