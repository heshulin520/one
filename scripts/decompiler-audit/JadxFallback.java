package audittools;

import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Set;
import jadx.api.DecompilationMode;
import jadx.api.JadxArgs;
import jadx.api.JadxDecompiler;
import jadx.api.JavaClass;

/** Emits analysis text only. No target classes are loaded into the JVM. */
public final class JadxFallback {
    private static final String DEX1 =
            "1448a1e6fc7e975f402fb88696530635cfb2af202b5a074dfe771405c3b01fe9";
    public static void main(String[] args) throws Exception {
        if (args.length != 4) throw new IllegalArgumentException("dex1 dex2 class-list output-dir");
        Path first = Path.of(args[0]), second = Path.of(args[1]), output = Path.of(args[3]);
        requireHash(first, DEX1);
        requireHash(second, "e8ef9384ccd05a849fc123d8e8a538916023c6dd6252dd3fd743af575066a8ca");
        Set<String> wanted = new HashSet<>(Files.readAllLines(Path.of(args[2])));
        wanted.removeIf(name -> name.isBlank() || name.contains(".license.") || name.contains(".rt."));
        if (wanted.isEmpty()) throw new IllegalArgumentException("No reviewed analysis classes");
        if (Files.exists(output)) throw new IllegalArgumentException("Use a new fallback output directory");
        Files.createDirectories(output);
        JadxArgs options = new JadxArgs();
        options.setInputFiles(List.of(first.toFile(), second.toFile()));
        options.setOutDir(output.toFile());
        options.setSkipResources(true);
        options.setThreadsCount(2);
        options.setInlineMethods(false);
        options.setInlineAnonymousClasses(false);
        options.setDecompilationMode(DecompilationMode.FALLBACK);
        Set<String> found = new HashSet<>();
        try (JadxDecompiler decompiler = new JadxDecompiler(options)) {
            decompiler.load();
            for (JavaClass cls : decompiler.getClassesWithInners()) {
                String raw = cls.getRawName();
                String selected = wanted.contains(raw) ? raw : cls.getFullName();
                if (!wanted.contains(selected) && wanted.contains("defpackage." + raw)) {
                    selected = "defpackage." + raw;
                }
                if (!wanted.contains(selected)) continue;
                Path target = output.resolve(selected.replace('.', '/') + ".java");
                Files.createDirectories(target.getParent());
                Files.writeString(target, cls.getCode());
                found.add(selected);
                System.out.println("fallback_class=" + selected + " raw=" + raw);
            }
            System.out.println("fallback_errors=" + decompiler.getErrorsCount());
        }
        wanted.removeAll(found);
        Files.write(output.resolve("missing-classes.txt"), wanted.stream().sorted().toList());
        System.out.println("fallback_written=" + found.size() + " missing=" + wanted.size());
        if (!wanted.isEmpty()) throw new IllegalStateException("Some requested classes were not found");
    }

    private static void requireHash(Path input, String expected) throws Exception {
        String actual = HexFormat.of().formatHex(
                MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(input)));
        if (!actual.equals(expected)) throw new IllegalArgumentException("Unreviewed DEX input: " + input);
    }
}
