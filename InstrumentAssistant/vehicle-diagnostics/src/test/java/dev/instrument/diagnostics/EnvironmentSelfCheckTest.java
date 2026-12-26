package dev.instrument.diagnostics;

import static org.junit.Assert.*;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

/** Pure-logic tests: the evaluator must never call a static all-met result "usable". */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class EnvironmentSelfCheckTest {
    private static JSONObject item(JSONArray items, String id) {
        for (int i = 0; i < items.length(); i++) {
            JSONObject it = items.optJSONObject(i);
            if (it != null && id.equals(it.optString("id"))) return it;
        }
        return null;
    }

    private static JSONObject baseReport() throws Exception {
        JSONObject report = new JSONObject();
        report.put("system", new JSONObject()
                .put("sdk_int", 28).put("manufacturer", "QUALCOMM").put("model", "CS11")
                .put("supported_abis", new JSONArray().put("arm64-v8a")));
        report.put("own_permissions", new JSONObject().put("can_draw_overlays", true));
        report.put("vehicle_interfaces", new JSONObject()
                .put("matched_package_count", 3).put("package_list_truncated", false));
        report.put("visible_displays", new JSONArray().put(new JSONObject().put("display_id", 2)));
        report.put("navigation_service_resolution", new JSONObject()
                .put("explicit_osn_service", new JSONObject()
                        .put("status", "visible_metadata_only")
                        .put("permission_granted_to_scope", true)));
        return report;
    }

    @Test public void fullyMetStaticFactsStillContainAlwaysVerifyItems() throws Exception {
        JSONObject out = EnvironmentSelfCheck.evaluate(baseReport());
        JSONObject summary = out.getJSONObject("summary");
        assertTrue(summary.getInt("待验证") >= 3);
        assertTrue(out.getBoolean("all_met_is_not_usable"));
        assertTrue(out.getBoolean("read_only"));
        assertEquals("none", out.getString("side_effects"));

        JSONArray groups = out.getJSONArray("groups");
        for (int g = 0; g < groups.length(); g++) {
            String groupState = groups.getJSONObject(g).getString("state");
            // 每组都有实时待验证项，所以没有一组会是"已满足"。
            assertEquals(EnvironmentSelfCheck.VERIFY, groupState);
        }
        JSONObject nav = groups.getJSONObject(2);
        assertEquals(EnvironmentSelfCheck.VERIFY,
                item(nav.getJSONArray("items"), "live_nav_data").getString("state"));
    }

    @Test public void missingFactsAreUnverifiedNeverGuessedPass() throws Exception {
        JSONObject out = EnvironmentSelfCheck.evaluate(new JSONObject());
        assertEquals(0, out.getJSONObject("summary").getInt("已满足"));
        for (int g = 0; g < out.getJSONArray("groups").length(); g++) {
            JSONArray items = out.getJSONArray("groups").getJSONObject(g).getJSONArray("items");
            for (int i = 0; i < items.length(); i++)
                assertEquals(EnvironmentSelfCheck.VERIFY, items.getJSONObject(i).getString("state"));
        }
    }

    @Test public void wrongPlatformAndDeniedPermissionBecomeActionRequired() throws Exception {
        JSONObject report = baseReport();
        report.getJSONObject("system").put("sdk_int", 30).put("model", "PIXEL");
        report.getJSONObject("navigation_service_resolution")
                .getJSONObject("explicit_osn_service").put("permission_granted_to_scope", false);
        report.put("own_permissions", new JSONObject().put("can_draw_overlays", false));
        JSONObject out = EnvironmentSelfCheck.evaluate(report);
        JSONArray groups = out.getJSONArray("groups");
        assertEquals(EnvironmentSelfCheck.ACTION, groups.getJSONObject(0).getString("state"));
        assertEquals(EnvironmentSelfCheck.ACTION, groups.getJSONObject(2).getString("state"));
        assertEquals(EnvironmentSelfCheck.ACTION,
                item(groups.getJSONObject(0).getJSONArray("items"), "osn_platform").getString("state"));
    }

    @Test public void missingDisplay2IsActionNotSilentDegrade() throws Exception {
        JSONObject report = baseReport();
        report.put("visible_displays", new JSONArray().put(new JSONObject().put("display_id", 1)));
        JSONObject out = EnvironmentSelfCheck.evaluate(report);
        JSONObject display2 = item(out.getJSONArray("groups").getJSONObject(2)
                .getJSONArray("items"), "display2");
        assertEquals(EnvironmentSelfCheck.ACTION, display2.getString("state"));
        assertTrue(display2.getString("detail").contains("不降级"));
    }

    @Test public void groupRollupPriorityActionOverVerifyOverMet() throws Exception {
        JSONObject report = baseReport();
        report.put("visible_displays", new JSONArray()); // display2 ACTION, others still VERIFY
        JSONObject out = EnvironmentSelfCheck.evaluate(report);
        assertEquals(EnvironmentSelfCheck.ACTION,
                out.getJSONArray("groups").getJSONObject(2).getString("state"));
        assertEquals(1, out.getJSONObject("summary").getInt("需处理"));
    }

    @Test public void signatureCanNeverBeClaimedFromStaticReport() throws Exception {
        JSONObject out = EnvironmentSelfCheck.evaluate(baseReport());
        JSONObject sig = item(out.getJSONArray("groups").getJSONObject(0)
                .getJSONArray("items"), "upgrade_signature");
        assertEquals(EnvironmentSelfCheck.VERIFY, sig.getString("state"));
        assertTrue(sig.getString("detail").contains("apksigner"));
    }
}
