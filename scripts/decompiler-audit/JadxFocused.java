package audittools;

import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import com.android.tools.smali.dexlib2.DexFileFactory;
import com.android.tools.smali.dexlib2.Opcodes;
import com.android.tools.smali.dexlib2.iface.Method;
import com.android.tools.smali.baksmali.Baksmali;
import com.android.tools.smali.baksmali.BaksmaliOptions;
import jadx.api.DecompilationMode;
import jadx.api.JadxArgs;
import jadx.api.JadxDecompiler;

/** Independent disassembly and diagnostic profiles, never a target class loader. */
public final class JadxFocused {
    public static void main(String[] args) throws Exception {
        if (args.length != 5) throw new IllegalArgumentException("raw normalized classes mode output");
        Path raw = Path.of(args[0]), normalized = Path.of(args[1]), output = Path.of(args[4]);
        requireHash(raw, "1448a1e6fc7e975f402fb88696530635cfb2af202b5a074dfe771405c3b01fe9");
        requireHash(normalized, "b40dd51f8446401a9d5e00946b45df76ecfea94703ea93f69855a2791485f1b9");
        Set<String> names = new TreeSet<>(Files.readAllLines(Path.of(args[2])));
        Set<String> permitted = Set.of("defpackage.qk0", "defpackage.hl0", "defpackage.ad0",
                "defpackage.aj0", "defpackage.zt0", "defpackage.nx3", "defpackage.uw3",
                "defpackage.a70", "defpackage.u42", "defpackage.ls2",
                "defpackage.i4", "defpackage.cx3", "defpackage.lk2", "defpackage.ti",
                "defpackage.ut0", "defpackage.d6", "defpackage.a6", "defpackage.b6",
                "defpackage.c6", "defpackage.ch2",
                "defpackage.zr2", "defpackage.mr2", "defpackage.nr2", "defpackage.pr",
                "defpackage.x42", "defpackage.w42",
                "com.xiaoba.launcher.screencast.ccx1va8aki6zfepw");
        if (names.isEmpty() || !permitted.containsAll(names)) {
            throw new IllegalArgumentException("Only reviewed projection/sensor classes are allowed");
        }
        if (Files.exists(output)) throw new IllegalArgumentException("Use a new output directory");
        Files.createDirectories(output);
        if (args[3].equals("disassemble")) {
            disassemble(raw, names, output);
            return;
        }
        DecompilationMode mode = switch (args[3]) {
            case "simple" -> DecompilationMode.SIMPLE;
            case "diagnostic" -> DecompilationMode.RESTRUCTURE;
            default -> throw new IllegalArgumentException("Unknown diagnostic mode");
        };
        JadxArgs options = new JadxArgs();
        options.setInputFiles(List.of(normalized.toFile()));
        options.setOutDir(output.toFile());
        options.setOutDirSrc(output.resolve("sources").toFile());
        options.setSkipResources(true);
        options.setThreadsCount(2);
        options.setInlineMethods(false);
        options.setInlineAnonymousClasses(false);
        options.setAllowInlineKotlinLambda(false);
        options.setMoveInnerClasses(false);
        options.setExtractFinally(false);
        options.setReplaceConsts(false);
        options.setIncludeDependencies(false);
        options.setClassFilter(name -> names.contains(name) || names.contains("defpackage." + name));
        options.setShowInconsistentCode(true);
        options.setDecompilationMode(mode);
        // Java that renders without a placeholder may still be inconsistent.
        try (JadxDecompiler decompiler = new JadxDecompiler(options)) {
            decompiler.load();
            Set<String> found = new TreeSet<>();
            for (var cls : decompiler.getClasses()) {
                String name = cls.getRawName();
                if (names.contains(name)) found.add(name);
                else if (names.contains("defpackage." + name)) found.add("defpackage." + name);
            }
            if (!found.equals(names)) throw new IllegalStateException("Missing requested JADX class");
            decompiler.saveSources();
            Files.writeString(output.resolve("statistics.json"),
                    "{\"mode\":" + quote(args[3]) + ",\"show_inconsistent_code\":true,"
                    + "\"requested_classes\":" + names.size() + ",\"loaded_requested_classes\":" + found.size() + ","
                    + "\"errors\":" + decompiler.getErrorsCount() + ",\"warnings\":"
                    + decompiler.getWarnsCount() + ",\"semantic_equivalence_verified\":false,"
                    + "\"target_executed\":false}\n");
            decompiler.printErrorsReport();
        }
    }

    private static void disassemble(Path raw, Set<String> names, Path output) throws Exception {
        var dex = DexFileFactory.loadDexFile(raw.toFile(), Opcodes.forApi(28));
        Set<String> descriptors = new TreeSet<>();
        for (String name : names) {
            descriptors.add("L" + name.replace("defpackage.", "").replace('.', '/') + ";");
        }
        BaksmaliOptions options = new BaksmaliOptions();
        options.apiLevel = 28;
        options.codeOffsets = true;
        options.debugInfo = false;
        options.accessorComments = false;
        options.parameterRegisters = false;
        boolean saved = Baksmali.disassembleDexFile(dex, output.resolve("smali").toFile(),
                2, options, new ArrayList<>(descriptors));
        if (!saved) throw new IllegalStateException("Baksmali did not complete");
        List<String> records = new ArrayList<>();
        Set<String> found = new TreeSet<>();
        for (var cls : dex.getClasses()) {
            if (!descriptors.contains(cls.getType())) continue;
            found.add(cls.getType());
            for (Method method : cls.getMethods()) {
                var implementation = method.getImplementation();
                if (implementation == null) continue;
                StringBuilder signature = new StringBuilder(cls.getType())
                        .append("->").append(method.getName()).append("(");
                for (var parameter : method.getParameterTypes()) signature.append(parameter);
                signature.append(")").append(method.getReturnType());
                int offset = 0;
                List<String> instructions = new ArrayList<>();
                for (var instruction : implementation.getInstructions()) {
                    int bytes = instruction.getCodeUnits() * 2;
                    instructions.add("{\"offset\":" + offset + ",\"bytes\":" + bytes
                            + ",\"opcode\":" + quote(instruction.getOpcode().name) + "}");
                    offset += bytes;
                }
                records.add("{\"signature\":" + quote(signature.toString())
                        + ",\"registers\":" + implementation.getRegisterCount()
                        + ",\"code_bytes\":" + offset + ",\"instructions\":["
                        + String.join(",", instructions) + "]}");
            }
        }
        if (!found.equals(descriptors)) throw new IllegalStateException("Missing requested DEX class");
        Files.writeString(output.resolve("independent-instructions.json"),
                "{\"parser\":\"bundled-google-dexlib2\",\"api_level\":28,\"target_executed\":false,"
                + "\"semantic_equivalence_verified\":false,\"methods\":["
                + String.join(",", records) + "]}\n");
    }

    private static String quote(String text) {
        return "\"" + text.replace("\\", "\\\\").replace("\"", "\\\"")
                .replace("\n", "\\n").replace("\r", "\\r") + "\"";
    }

    private static void requireHash(Path input, String expected) throws Exception {
        String actual = HexFormat.of().formatHex(
                MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(input)));
        if (!actual.equals(expected)) throw new IllegalArgumentException("Unreviewed DEX: " + input);
    }
}
