package audittools;

import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.List;
import jadx.api.DecompilationMode;
import jadx.api.JadxArgs;
import jadx.api.JadxDecompiler;

/** Static, hash-bound source export with protected packages excluded. */
public final class JadxStructured {
    public static void main(String[] args) throws Exception {
        if (args.length != 3) throw new IllegalArgumentException("normalized-dex dex2 output-dir");
        Path first = Path.of(args[0]), second = Path.of(args[1]), output = Path.of(args[2]);
        requireHash(first, "b40dd51f8446401a9d5e00946b45df76ecfea94703ea93f69855a2791485f1b9");
        requireHash(second, "e8ef9384ccd05a849fc123d8e8a538916023c6dd6252dd3fd743af575066a8ca");
        if (Files.exists(output)) throw new IllegalArgumentException("Use a new structured output directory");
        JadxArgs options = new JadxArgs();
        options.setInputFiles(List.of(first.toFile(), second.toFile()));
        options.setOutDir(output.toFile());
        options.setOutDirSrc(output.resolve("sources").toFile());
        options.setSkipResources(true);
        options.setThreadsCount(2);
        options.setInlineMethods(false);
        options.setInlineAnonymousClasses(false);
        options.setExtractFinally(false);
        options.setReplaceConsts(false);
        options.setIncludeDependencies(false);
        options.setClassFilter(name -> !name.contains(".license.")
                && !name.contains(".rt.") && !name.contains("RtGuard"));
        options.setDecompilationMode(DecompilationMode.RESTRUCTURE);
        try (JadxDecompiler decompiler = new JadxDecompiler(options)) {
            decompiler.load();
            decompiler.saveSources();
            int errors = decompiler.getErrorsCount();
            int warnings = decompiler.getWarnsCount();
            Files.writeString(output.resolve("statistics.json"),
                    "{\"target_executed\":false,\"semantic_equivalence_verified\":false,"
                    + "\"errors\":" + errors + ",\"warnings\":" + warnings + "}\n");
            System.out.println("structured_errors=" + errors + " warnings=" + warnings);
            decompiler.printErrorsReport();
        }
    }

    private static void requireHash(Path input, String expected) throws Exception {
        String actual = HexFormat.of().formatHex(
                MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(input)));
        if (!actual.equals(expected)) throw new IllegalArgumentException("Unreviewed DEX input: " + input);
    }
}
