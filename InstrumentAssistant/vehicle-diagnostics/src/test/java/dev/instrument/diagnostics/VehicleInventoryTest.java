package dev.instrument.diagnostics;

import static org.junit.Assert.*;
import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageInfo;
import android.content.pm.PermissionInfo;
import android.content.pm.ProviderInfo;
import android.content.pm.ServiceInfo;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class VehicleInventoryTest {
    @Test public void navigationServiceResolutionIncludesVersionAndPermissionWithoutBinding() throws Exception {
        Context context = RuntimeEnvironment.getApplication();
        PackageInfo pkg = fixture("com.autonavi.test");
        pkg.versionName = "test-map-9";
        pkg.versionCode = 99;
        Shadows.shadowOf(context.getPackageManager()).installPackage(pkg);
        android.content.pm.ResolveInfo match = new android.content.pm.ResolveInfo();
        match.serviceInfo = new ServiceInfo();
        match.serviceInfo.packageName = pkg.packageName;
        match.serviceInfo.name = "com.autonavi.test.JsonService";
        match.serviceInfo.applicationInfo = pkg.applicationInfo;
        match.serviceInfo.permission = "com.autonavi.test.ACCESS_JSON";
        match.serviceInfo.exported = true;
        match.serviceInfo.enabled = true;
        Shadows.shadowOf(context.getPackageManager()).addResolveInfoForIntent(
                new android.content.Intent(NavigationServiceInventory.ACTION), match);
        JSONObject result = NavigationServiceInventory.collect(context);
        JSONObject service = result.getJSONArray("services").getJSONObject(0);
        assertEquals("test-map-9", service.getString("version_name"));
        assertEquals(match.serviceInfo.permission, service.getString("required_permission"));
        assertFalse(service.getBoolean("permission_granted_to_scope"));
        assertFalse(result.getBoolean("binding_attempted"));
        assertFalse(result.getBoolean("live_navigation_connected"));
    }

    @Test public void absentNavigationActionIsNotReportedAsNoNavigationSupport() throws Exception {
        JSONObject result = NavigationServiceInventory.collect(RuntimeEnvironment.getApplication());
        assertEquals("not_resolved_not_proof_of_absence", result.getString("status"));
        assertFalse(result.getBoolean("coverage_complete"));
    }
    public static final class InitializationState { static boolean initialized; }
    public static final class MetadataOnlyApi {
        static { InitializationState.initialized = true; }
        public static int SENSOR_TYPE_CAR_SPEED = 123;
        private static int secretValue;
        public void getSensorLatestValue(int type) { throw new AssertionError("Must not be invoked"); }
    }

    @Test public void packageFilterDoesNotRetainUnrelatedApplications() {
        assertTrue(VehicleInterfaceInventory.isRelevantPackage("com.ecarx.carservice"));
        assertTrue(VehicleInterfaceInventory.isRelevantPackage("com.geely.flymelink"));
        assertTrue(VehicleInterfaceInventory.isRelevantPackage("com.xiaoba.launcher"));
        assertTrue(VehicleInterfaceInventory.isRelevantPackage("com.autonavi.amapauto"));
        assertFalse(VehicleInterfaceInventory.isRelevantPackage("com.example.bank"));
        assertFalse(VehicleInterfaceInventory.isRelevantPackage("com.geelyfake.account"));
        assertFalse(VehicleInterfaceInventory.isRelevantPackage(null));
    }

    @Test public void unknownTrafficHelperCanBeSelectedByPublicLabel() throws Exception {
        assertTrue(VehicleInterfaceInventory.isRelevantLabel("安卓红绿灯助手"));
        assertTrue(VehicleInterfaceInventory.isRelevantLabel("原车导航"));
        assertFalse(VehicleInterfaceInventory.isRelevantLabel("邮箱"));
        Context context = RuntimeEnvironment.getApplication();
        PackageInfo traffic = fixture("dev.example.signalhelper");
        traffic.applicationInfo.nonLocalizedLabel = "安卓红绿灯助手";
        Shadows.shadowOf(context.getPackageManager()).installPackage(traffic);
        JSONArray packages = new JSONObject(DiagnosticReport.collect(context))
                .getJSONObject("vehicle_interfaces").getJSONArray("related_packages");
        assertEquals(1, packages.length());
        assertEquals(traffic.packageName, packages.getJSONObject(0).getString("package"));
    }

    @Test public void publicMetadataProbeDoesNotInitializeOrInvokeVehicleClass() throws Exception {
        InitializationState.initialized = false;
        JSONObject probe = VehicleInterfaceInventory.probe(
                VehicleInventoryTest.class.getName() + "$MetadataOnlyApi", "测试公开元信息",
                getClass().getClassLoader());
        assertEquals("visible_metadata_only", probe.getString("status"));
        assertFalse(InitializationState.initialized);
        assertFalse(probe.getBoolean("methods_invoked"));
        assertFalse(probe.getBoolean("class_initialized"));
        assertTrue(probe.isNull("usable"));
        assertTrue(probe.getJSONArray("public_methods").toString().contains("getSensorLatestValue"));
        assertTrue(probe.getJSONArray("public_field_names").toString().contains("SENSOR_TYPE_CAR_SPEED"));
        assertFalse(probe.toString().contains("secretValue"));
        assertFalse(probe.toString().contains("123"));
    }

    @Test public void missingApiIsVisibilityUnknownNotProvenUnsupported() throws Exception {
        JSONObject probe = VehicleInterfaceInventory.probe("dev.missing.NoCarApi", "静态参考",
                getClass().getClassLoader());
        assertEquals("not_visible_in_app_classloader", probe.getString("status"));
        assertTrue(probe.isNull("usable"));
        assertFalse(probe.getBoolean("methods_invoked"));
    }

    @Test public void exportedServicesAndPermissionRequirementsAreMetadataOnly() throws Exception {
        Context context = RuntimeEnvironment.getApplication();
        PackageInfo info = fixture("com.ecarx.testvehicle");
        ServiceInfo service = new ServiceInfo();
        service.name = "com.ecarx.testvehicle.SensorService";
        service.packageName = info.packageName;
        service.applicationInfo = info.applicationInfo;
        service.exported = true;
        service.enabled = true;
        service.permission = "com.ecarx.permission.READ_TEST_SENSOR";
        info.services = new ServiceInfo[] {service};
        PermissionInfo permission = new PermissionInfo();
        permission.name = service.permission;
        permission.packageName = info.packageName;
        permission.protectionLevel = PermissionInfo.PROTECTION_SIGNATURE;
        info.permissions = new PermissionInfo[] {permission};
        Shadows.shadowOf(context.getPackageManager()).installPackage(info);
        Shadows.shadowOf(context.getPackageManager()).installPackage(fixture("dev.example.personalapp"));
        JSONArray packages = VehicleInterfaceInventory.collect(context).getJSONArray("related_packages");
        assertEquals(1, packages.length());
        JSONObject component = packages.getJSONObject(0).getJSONArray("services").getJSONObject(0);
        assertEquals(service.name, component.getString("name"));
        assertEquals(service.permission, component.getString("required_permission"));
        assertTrue(component.getBoolean("exported"));
        assertFalse(component.getBoolean("connection_attempted"));
        assertFalse(component.getBoolean("permission_granted_to_diagnostic"));
        assertEquals(PermissionInfo.PROTECTION_SIGNATURE, packages.getJSONObject(0)
                .getJSONArray("declared_permissions").getJSONObject(0).getInt("protection_level"));
    }

    @Test public void interfaceInventoryExplicitlyReportsUnverifiedCoverage() throws Exception {
        JSONObject inventory = VehicleInterfaceInventory.collect(RuntimeEnvironment.getApplication());
        assertFalse(inventory.getBoolean("vehicle_connected"));
        assertFalse(inventory.getBoolean("live_signals_read"));
        assertFalse(inventory.getBoolean("integration_ready"));
        assertTrue(inventory.getString("class_visibility_limit").contains("不代表"));
        assertEquals(16, inventory.getJSONArray("api_reference_probes").length());
        assertTrue(inventory.getJSONArray("signal_references").toString().contains("SENSOR_TYPE_RPM"));
        assertTrue(inventory.getJSONArray("unavailable_collections").length() >= 4);
    }

    @Test public void excessivePackageListsAreCappedAndMarkedIncomplete() throws Exception {
        Context context = RuntimeEnvironment.getApplication();
        for (int i = 0; i < 140; i++) {
            Shadows.shadowOf(context.getPackageManager()).installPackage(fixture("com.ecarx.test" + i));
        }
        JSONObject inventory = VehicleInterfaceInventory.collect(context);
        assertEquals(140, inventory.getInt("matched_package_count"));
        assertEquals(128, inventory.getJSONArray("related_packages").length());
        assertTrue(inventory.getBoolean("package_list_truncated"));
    }

    @Test public void reportedVehiclePackageCountFitsNewBound() throws Exception {
        Context context = RuntimeEnvironment.getApplication();
        for (int i = 0; i < 86; i++)
            Shadows.shadowOf(context.getPackageManager()).installPackage(fixture("com.ecarx.fixture" + i));
        JSONObject inventory = VehicleInterfaceInventory.collect(context);
        assertEquals(86, inventory.getInt("retained_package_count"));
        assertFalse(inventory.getBoolean("package_list_truncated"));
    }

    @Test public void targetAppsAndUnknownTrafficHelperSurviveCrowdedInventory() throws Exception {
        Context context = RuntimeEnvironment.getApplication();
        for (int i = 0; i < 160; i++)
            Shadows.shadowOf(context.getPackageManager()).installPackage(fixture("com.ecarx.aaa" + i));
        for (String name : new String[] {"com.xiaoba.launcher", "com.netease.cloudmusic.iot",
                "com.geely.navigation", "dev.instrument.embracestudy"})
            Shadows.shadowOf(context.getPackageManager()).installPackage(fixture(name));
        PackageInfo traffic = fixture("zz.example.helper");
        traffic.applicationInfo.nonLocalizedLabel = "红绿灯助手";
        Shadows.shadowOf(context.getPackageManager()).installPackage(traffic);
        JSONArray packages = VehicleInterfaceInventory.collect(context).getJSONArray("related_packages");
        String json = packages.toString();
        assertEquals(128, packages.length());
        for (String name : new String[] {"com.xiaoba.launcher", "com.netease.cloudmusic.iot",
                "com.geely.navigation", "dev.instrument.embracestudy", "zz.example.helper"})
            assertTrue(name, json.contains(name));
    }

    @Test public void targetedFieldsAreMetadataAndNeverReadValues() throws Exception {
        InitializationState.initialized = false;
        JSONObject probe = VehicleInterfaceInventory.targetedProbe(
                VehicleInventoryTest.class.getName() + "$MetadataOnlyApi",
                new String[] {"SENSOR_TYPE_CAR_SPEED"}, getClass().getClassLoader());
        assertFalse(InitializationState.initialized);
        assertFalse(probe.getBoolean("field_values_read"));
        JSONObject field = probe.getJSONArray("target_fields").getJSONObject(0);
        assertEquals("visible_metadata_only", field.getString("status"));
        assertEquals("int", field.getString("type"));
        assertFalse(field.getBoolean("value_read"));
        assertFalse(probe.toString().contains("123"));
    }

    @Test public void targetFieldMissingIsNotConfusedWithClassVisibility() throws Exception {
        JSONObject missingField = VehicleInterfaceInventory.targetedProbe(
                VehicleInventoryTest.class.getName() + "$MetadataOnlyApi",
                new String[] {"SENSOR_TYPE_RPM"}, getClass().getClassLoader());
        assertEquals("not_found_in_visible_class",
                missingField.getJSONArray("target_fields").getJSONObject(0).getString("status"));
        JSONObject missingClass = VehicleInterfaceInventory.targetedProbe(
                "dev.missing.VirtualSensor", new String[] {"TYPE_INS_FUEL_CONSUMPTION"}, getClass().getClassLoader());
        assertEquals("not_visible_in_app_classloader", missingClass.getString("status"));
        assertTrue(missingClass.isNull("usable"));
    }

    @Test public void supplementIncludesVirtualSensorAndExplicitPriorityQueries() throws Exception {
        JSONObject inventory = VehicleInterfaceInventory.collect(RuntimeEnvironment.getApplication());
        assertFalse(inventory.getBoolean("signal_references_are_observations"));
        assertEquals(9, inventory.getJSONArray("targeted_api_probes").length());
        assertTrue(inventory.getJSONArray("targeted_api_probes").toString().contains("IVirtualSensor"));
        assertTrue(inventory.getJSONArray("targeted_api_probes").toString().contains("TYPE_INS_FUEL_CONSUMPTION"));
        JSONArray queries = inventory.getJSONArray("priority_package_queries");
        assertEquals("com.xiaoba.launcher", queries.getJSONObject(0).getString("package"));
        assertEquals("not_visible_or_not_installed", queries.getJSONObject(0).getString("status"));
    }

    @Test public void requestedPermissionStateIsScopedToEachTargetApplication() throws Exception {
        Context context = RuntimeEnvironment.getApplication();
        PackageInfo info = fixture("com.xiaoba.launcher");
        info.requestedPermissions = new String[] {"android.permission.SYSTEM_ALERT_WINDOW"};
        Shadows.shadowOf(context.getPackageManager()).installPackage(info);
        JSONObject state = VehicleInterfaceInventory.collect(context).getJSONArray("related_packages")
                .getJSONObject(0).getJSONArray("requested_permission_states").getJSONObject(0);
        assertEquals("com.xiaoba.launcher", state.getString("scope_package"));
        assertEquals("android.permission.SYSTEM_ALERT_WINDOW", state.getString("name"));
        assertTrue(state.has("granted"));
    }

    @Test public void verbosePackageMetadataCannotExhaustReportBackupLimit() throws Exception {
        Context context = RuntimeEnvironment.getApplication();
        for (int i = 0; i < 40; i++) {
            PackageInfo info = fixture("com.ecarx.large" + i);
            info.services = new ServiceInfo[24];
            for (int j = 0; j < 24; j++) {
                ServiceInfo service = new ServiceInfo();
                service.name = info.packageName + "." + "x".repeat(1600) + j;
                service.applicationInfo = info.applicationInfo;
                info.services[j] = service;
            }
            Shadows.shadowOf(context.getPackageManager()).installPackage(info);
        }
        String report = DiagnosticReport.collect(context);
        JSONObject inventory = new JSONObject(report).getJSONObject("vehicle_interfaces");
        assertTrue(inventory.getBoolean("package_list_truncated"));
        assertTrue(inventory.getInt("retained_package_count") < 40);
        assertTrue(DiagnosticFiles.bytes(report).length < DiagnosticFiles.MAX_BYTES);
    }

    @Test public void flymeLinkAndUnknownInterconnectionLabelsAreRelevant() {
        assertTrue(VehicleInterfaceInventory.isRelevantPackage("com.geely.flymelink"));
        assertTrue(VehicleInterfaceInventory.isRelevantPackage("com.meizu.flymelink"));
        assertTrue(VehicleInterfaceInventory.isRelevantPackage("com.flyme.linkUnion.connect"));
        assertTrue(VehicleInterfaceInventory.isRelevantLabel("无界互联"));
        assertTrue(VehicleInterfaceInventory.isRelevantLabel("Flyme Link"));
        assertFalse(VehicleInterfaceInventory.isRelevantPackage("com.example.flymelinkfake"));
        assertFalse(VehicleInterfaceInventory.isRelevantLabel("社交聊天"));
    }

    @Test public void flymeLinkInventoryIncludesComponentsLibrariesAndPermissionDefinitions() throws Exception {
        Context context = RuntimeEnvironment.getApplication();
        PackageInfo info = fixture("com.geely.flymelink");
        info.applicationInfo.nonLocalizedLabel = "无界互联";
        info.applicationInfo.sharedLibraryFiles = new String[] {"/system/framework/flyme-link.jar"};
        ActivityInfo activity = new ActivityInfo();
        activity.name = info.packageName + ".MainActivity";
        activity.applicationInfo = info.applicationInfo;
        activity.exported = true;
        info.activities = new ActivityInfo[] {activity};
        PermissionInfo permission = new PermissionInfo();
        permission.name = "com.flymelink.permission.MSG_TRANSFER_SERVICE";
        permission.packageName = info.packageName;
        permission.protectionLevel = PermissionInfo.PROTECTION_SIGNATURE;
        info.permissions = new PermissionInfo[] {permission};
        ServiceInfo service = new ServiceInfo();
        service.name = "com.flyme.linkUnion.connect.MsgTransferService";
        service.applicationInfo = info.applicationInfo;
        service.exported = true;
        service.permission = permission.name;
        info.services = new ServiceInfo[] {service};
        ProviderInfo provider = new ProviderInfo();
        provider.name = "com.flyme.linkUnion.connect.provider.LinkUnionBaseProvider";
        provider.applicationInfo = info.applicationInfo;
        provider.authority = info.packageName + ".LinkUnionBaseProvider";
        provider.readPermission = permission.name;
        provider.writePermission = permission.name;
        info.providers = new ProviderInfo[] {provider};
        Shadows.shadowOf(context.getPackageManager()).installPackage(info);
        JSONObject inventory = VehicleInterfaceInventory.collect(context);
        JSONObject details = inventory.getJSONArray("related_packages").getJSONObject(0);
        assertEquals(1, details.getInt("activity_count"));
        assertEquals(activity.name, details.getJSONArray("activities").getJSONObject(0).getString("name"));
        assertTrue(details.getJSONArray("shared_library_files").toString().contains("flyme-link.jar"));
        JSONObject servicePermission = details.getJSONArray("services").getJSONObject(0)
                .getJSONObject("required_permission_metadata");
        assertEquals(permission.name, servicePermission.getString("name"));
        assertEquals(PermissionInfo.PROTECTION_SIGNATURE, servicePermission.getInt("protection_level"));
        assertEquals(context.getPackageName(), servicePermission.getString("scope_package"));
        JSONObject providerMetadata = details.getJSONArray("providers").getJSONObject(0);
        assertFalse(providerMetadata.getBoolean("records_read"));
        assertEquals(permission.name, providerMetadata.getJSONObject("read_permission_metadata").getString("name"));
        JSONObject link = inventory.getJSONObject("phone_interconnection");
        assertEquals("com.geely.flymelink", link.getJSONArray("packages").getJSONObject(0).getString("package"));
        assertFalse(link.getBoolean("connection_attempted"));
        assertFalse(link.getBoolean("provider_records_read"));
        assertFalse(link.getBoolean("integration_ready"));
        assertFalse(inventory.getBoolean("all_vehicle_interfaces_enumerated"));
    }

    @Test public void flymeLinkAndCarlinkSurvivePackageBudgetPriority() throws Exception {
        Context context = RuntimeEnvironment.getApplication();
        for (int i = 0; i < 160; i++)
            Shadows.shadowOf(context.getPackageManager()).installPackage(fixture("com.ecarx.aaa" + i));
        Shadows.shadowOf(context.getPackageManager()).installPackage(fixture("com.geely.flymelink"));
        Shadows.shadowOf(context.getPackageManager()).installPackage(fixture("com.geely.carlink"));
        JSONObject inventory = VehicleInterfaceInventory.collect(context);
        String json = inventory.getJSONObject("phone_interconnection").getJSONArray("packages").toString();
        assertTrue(json.contains("com.geely.flymelink"));
        assertTrue(json.contains("com.geely.carlink"));
        assertTrue(inventory.getJSONArray("priority_package_queries").toString().contains("com.geely.flymelink"));
        assertTrue(inventory.getBoolean("package_list_truncated"));
    }

    @Test public void additionalCarManagerProbesRemainMetadataOnly() throws Exception {
        JSONArray probes = VehicleInterfaceInventory.collect(RuntimeEnvironment.getApplication())
                .getJSONArray("targeted_api_probes");
        assertEquals(9, probes.length());
        assertTrue(probes.toString().contains("IRoadPath"));
        assertTrue(probes.toString().contains("IUserProfile"));
        for (int i = 0; i < probes.length(); i++) {
            assertFalse(probes.getJSONObject(i).getBoolean("methods_invoked"));
            assertFalse(probes.getJSONObject(i).getBoolean("class_initialized"));
            assertTrue(probes.getJSONObject(i).isNull("usable"));
        }
    }

    @Test public void largerComponentLimitStillMarksIncompleteMetadata() throws Exception {
        Context context = RuntimeEnvironment.getApplication();
        PackageInfo info = fixture("com.geely.flymelink");
        info.services = new ServiceInfo[70];
        for (int i = 0; i < info.services.length; i++) {
            ServiceInfo service = new ServiceInfo();
            service.name = info.packageName + ".Service" + i;
            service.applicationInfo = info.applicationInfo;
            info.services[i] = service;
        }
        Shadows.shadowOf(context.getPackageManager()).installPackage(info);
        JSONObject details = VehicleInterfaceInventory.collect(context).getJSONArray("related_packages").getJSONObject(0);
        assertEquals(70, details.getInt("service_count"));
        assertEquals(64, details.getJSONArray("services").length());
        assertTrue(details.getBoolean("details_truncated"));
    }

    private static PackageInfo fixture(String name) {
        PackageInfo info = new PackageInfo();
        info.packageName = name;
        info.versionName = "test";
        info.versionCode = 1;
        info.applicationInfo = new ApplicationInfo();
        info.applicationInfo.packageName = name;
        info.applicationInfo.enabled = true;
        info.applicationInfo.targetSdkVersion = 28;
        return info;
    }
}
