package dev.instrument.diagnostics;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** Audited public names only. No initialization, field values, objects or Binder calls. */
public final class ConnectionGapInventory {
    private static final int LIMIT = 256;
    private static final String[] SIGNAL_FIELDS = {
        "SignalId_VehSpdIndcdVehSpdIndcd", "SignalId_SIVehSpdIndcd",
        "SignalId_EngSpdDispd", "SignalId_EngNSafeEngN", "SignalId_GearLvrIndcn", "SignalId_PtGearAct"
    };
    private static final String[] NAMES = {
        "ecarx.car.hardware.signal.CarSignalManager",
        "ecarx.car.hardware.signal.CarSignalManager$CarSignalEventCallback",
        "ecarx.car.hardware.signal.SignalFilter",
        "ecarx.car.hardware.ECarXCarPropertyValue",
        "ecarx.car.ECarXCar", "ecarx.car.IECarXCar",
        "com.ecarx.xui.adaptapi.diminteraction.DimInteraction",
        "com.ecarx.xui.adaptapi.diminteraction.IDimMenuInteraction",
        "com.ecarx.xui.adaptapi.diminteraction.IDimMenuInteraction$IDimMenuInteractionCallback",
        "com.ecarx.xui.adaptapi.diminteraction.INaviInteraction",
        "com.ecarx.xui.adaptapi.diminteraction.DimInteraction$IInteractionCallback",
        "ecarx.dimprotocol.DIMProtocolManager"
    };

    private ConnectionGapInventory() {}

    public static JSONObject collect(ClassLoader loader) throws JSONException {
        JSONArray probes = new JSONArray();
        for (String name : NAMES) probes.put(probe(name, loader));
        return new JSONObject().put("probes", probes).put("member_limit_per_kind", LIMIT)
                .put("vehicle_methods_invoked", false).put("dim_writes_attempted", false)
                .put("car_signal_adapter_implemented", false).put("light_sdk_adapter_implemented", false)
                .put("coverage_limit", "Public app-classloader metadata only; visibility is not permission or connectivity");
    }

    public static JSONObject probe(String name, ClassLoader loader) throws JSONException {
        JSONObject out = new JSONObject().put("class", name).put("class_initialized", false)
                .put("methods_invoked", false).put("field_values_read", false).put("usable", JSONObject.NULL);
        boolean carSignal = "ecarx.car.hardware.signal.CarSignalManager".equals(name);
        if (carSignal) out.put("requested_field_names", new JSONArray(java.util.Arrays.asList(SIGNAL_FIELDS)))
                .put("requested_fields_are_observations", false);
        try {
            Class<?> type = Class.forName(name, false, loader);
            if (carSignal) {
                JSONArray targets = new JSONArray();
                for (String field : SIGNAL_FIELDS) {
                    JSONObject target = new JSONObject().put("name", field).put("value_read", false);
                    try {
                        Field member = type.getField(field);
                        target.put("status", "visible_metadata_only").put("type", member.getType().getName())
                                .put("static", java.lang.reflect.Modifier.isStatic(member.getModifiers()));
                    } catch (NoSuchFieldException absent) {
                        target.put("status", "not_found_in_visible_class");
                    }
                    targets.put(target);
                }
                out.put("target_fields", targets);
            }
            List<String> methods = new ArrayList<>(), fields = new ArrayList<>(), constructors = new ArrayList<>();
            for (Method member : type.getMethods()) {
                if (member.getDeclaringClass() != Object.class) methods.add(member.toGenericString());
            }
            for (Field member : type.getFields()) fields.add(member.getType().getName() + " " + member.getName());
            for (Constructor<?> member : type.getConstructors()) constructors.add(member.toGenericString());
            out.put("status", "visible_metadata_only").put("is_interface", type.isInterface())
                    .put("is_abstract", java.lang.reflect.Modifier.isAbstract(type.getModifiers()))
                    .put("public_methods", bounded(methods)).put("public_method_count", methods.size())
                    .put("public_field_names", bounded(fields)).put("public_field_count", fields.size())
                    .put("public_constructors", bounded(constructors))
                    .put("members_truncated", methods.size() > LIMIT || fields.size() > LIMIT || constructors.size() > LIMIT);
        } catch (ClassNotFoundException missing) {
            out.put("status", "not_visible_in_app_classloader");
        } catch (LinkageError | RuntimeException unavailable) {
            out.put("status", "metadata_unavailable").put("error_type", unavailable.getClass().getSimpleName());
        }
        return out;
    }

    private static JSONArray bounded(List<String> values) {
        Collections.sort(values);
        return new JSONArray(values.subList(0, Math.min(values.size(), LIMIT)));
    }
}
