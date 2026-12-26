package decompilefixtures;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.security.MessageDigest;
import jadx.api.DecompilationMode;
import jadx.api.JadxArgs;
import jadx.api.JadxDecompiler;

public final class FixtureJadx {
    private static final String FIXTURE_DEX_SHA256 =
            "9949971b776f316ed38571357ecb0b85a0a251d2035e01f1f8fe87f64fa413e8";

    public static void main(String[] arguments) throws Exception {
        if (arguments.length != 2) {
            throw new IllegalArgumentException("Expected the synthetic fixture DEX and output directory");
        }
        Path input = Paths.get(arguments[0]);
        byte[] digest = MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(input));
        StringBuilder hex = new StringBuilder();
        for (byte value : digest) hex.append(String.format("%02x", value & 255));
        if (!FIXTURE_DEX_SHA256.equals(hex.toString())) {
            throw new IllegalArgumentException("This experiment only accepts the reviewed self-authored fixture");
        }

        JadxArgs options = new JadxArgs();
        options.setInputFile(input.toFile());
        options.setOutDir(Paths.get(arguments[1]).toFile());
        options.setSkipResources(true);
        options.setThreadsCount(2);
        options.setDecompilationMode(DecompilationMode.RESTRUCTURE);
        options.setInlineMethods(false);
        options.setInlineAnonymousClasses(false);
        options.setExtractFinally(false);
        // Preserve the fixture's numeric casts instead of simplifying them away.
        options.getDisabledPasses().add("SimplifyVisitor");
        try (JadxDecompiler decompiler = new JadxDecompiler(options)) {
            decompiler.load();
            decompiler.save();
            if (decompiler.getErrorsCount() != 0) {
                decompiler.printErrorsReport();
                throw new IllegalStateException("JADX reported decompilation errors");
            }
        }
    }
}
