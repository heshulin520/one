package dev.instrument.recovered;

import java.util.Arrays;
import java.util.Random;

/** JVM checks only; Android Canvas is compiled but never simulated by this test. */
public final class RecoveryChecks {
    private static int checks;

    private static void near(float actual, float expected) {
        if (Math.abs(actual - expected) > .001f) {
            throw new AssertionError(actual + " != " + expected);
        }
    }

    private static void check(boolean condition) {
        if (!condition) throw new AssertionError("Unexpected recovery result");
    }

    private static void geometryEndpoints() {
        for (EmbraceGeometry geometry : new EmbraceGeometry[] {
                EmbraceGeometry.STANDARD, EmbraceGeometry.INSET, EmbraceGeometry.COMPACT}) {
            near(geometry.y(0, 0, false), geometry.bottomY);
            near(geometry.y(1, 0, false), geometry.topY);
            near(geometry.y(0, 0, true), geometry.bottomY);
            near(geometry.y(1, 0, true), geometry.topY);
            near(geometry.x(.5f, 0, false), geometry.leftX);
            near(geometry.x(.5f, 0, true), geometry.rightX);
            near(geometry.x(0, 0, false), geometry.leftX + geometry.depth);
            near(geometry.x(0, 0, true), geometry.rightX - geometry.depth);
        }
        checks++;
    }

    private static void symmetricCoordinates() {
        for (EmbraceGeometry geometry : new EmbraceGeometry[] {
                EmbraceGeometry.STANDARD, EmbraceGeometry.INSET, EmbraceGeometry.COMPACT}) {
            for (int i = 0; i <= 100; i++) {
                float fraction = i / 100f;
                near(geometry.x(fraction, 0, false) + geometry.x(fraction, 0, true), 1920);
                near(geometry.y(fraction, 0, false), geometry.y(fraction, 0, true));
            }
        }
        checks++;
    }

    private static void originalGapSplit() {
        EmbraceGeometry geometry = EmbraceGeometry.STANDARD;
        float[][] right = geometry.segments(0, 1, true);
        check(right.length == 2);
        near(right[0][0], 0);
        near(right[0][1], 1f - (252f - 100f) / 440f);
        near(right[1][0], 1f - (185f - 100f) / 440f);
        near(right[1][1], 1);
        check(geometry.segments(0, 1, false).length == 1);
        check(EmbraceGeometry.INSET.segments(0, 1, true).length == 1);
        checks++;
    }

    private static void intervalsEntirelyInGap() {
        check(EmbraceGeometry.STANDARD.segments(.7f, .8f, true).length == 0);
        check(EmbraceGeometry.STANDARD.segments(.8f, .7f, false).length == 0);
        check(EmbraceGeometry.STANDARD.segments(.8f, .8f, false).length == 0);
        checks++;
    }

    private static void gapHidesOnlyRightNeedle() {
        check(EmbraceGeometry.STANDARD.hidesPoint(.75f, true));
        check(!EmbraceGeometry.STANDARD.hidesPoint(.75f, false));
        check(!EmbraceGeometry.INSET.hidesPoint(.75f, true));
        check(!EmbraceGeometry.STANDARD.hidesPoint(0, true));
        check(!EmbraceGeometry.STANDARD.hidesPoint(1, true));
        checks++;
    }

    private static void originalEntranceStages() {
        near(EmbraceGeometry.reveal(0, 0, .35f), 0);
        near(EmbraceGeometry.reveal(.175f, 0, .35f), .5f);
        near(EmbraceGeometry.reveal(.35f, 0, .35f), 1);
        near(EmbraceGeometry.reveal(.25f, .25f, .3f), 0);
        near(EmbraceGeometry.reveal(.4f, .25f, .3f), .5f);
        near(EmbraceGeometry.reveal(.55f, .25f, .3f), 1);
        near(EmbraceGeometry.reveal(1, .35f, .3f), 1);
        checks++;
    }

    private static void startupSweepBounds() {
        near(EmbraceGeometry.startupSweep(.3f), 0);
        near(EmbraceGeometry.startupSweep(.38f), 0);
        near(EmbraceGeometry.startupSweep(.61f), 1);
        near(EmbraceGeometry.startupSweep(.84f), 0);
        near(EmbraceGeometry.startupSweep(.95f), 0);
        near(EmbraceGeometry.startupSweep(1), -1);
        for (int i = 0; i < 1000; i++) {
            float value = EmbraceGeometry.startupSweep(i / 1000f);
            check(value >= 0 && value <= 1);
        }
        checks++;
    }

    private static void backgroundOriginalMotion() {
        float[] start = EmbraceGeometry.backgroundRect(0);
        near(start[0], 890 - 1200 * 1.02f);
        near(start[1], 340 - 850 * 1.02f);
        float[] peak = EmbraceGeometry.backgroundRect(22000);
        near(peak[0], 1040 - 1200 * 1.14f);
        near(peak[1], 390 - 850 * 1.14f);
        check(Arrays.equals(start, EmbraceGeometry.backgroundRect(44000)));
        check(Arrays.equals(EmbraceGeometry.backgroundRect(11000),
                EmbraceGeometry.backgroundRect(33000)));
        checks++;
    }

    private static void blurUniformAndInputOwnership() {
        int[] input = new int[4096];
        Arrays.fill(input, 0xff777777);
        int[] expected = input.clone();
        int[] output = CoverPixels.blurredBackground(input);
        check(output != input && Arrays.equals(input, expected) && Arrays.equals(output, expected));
        checks++;
    }

    private static void blurMatchesDetachedOriginalHelper() {
        Random random = new Random(0x454d4252L);
        for (int sample = 0; sample < 24; sample++) {
            int[] input = new int[4096];
            for (int i = 0; i < input.length; i++) input[i] = random.nextInt();
            int[] expected = input.clone();
            int[] scratch = new int[64];
            for (int pass = 0; pass < 3; pass++) {
                for (int row = 0; row < 64; row++) OriginalPixelHelper.IlOl(row * 64, 1, expected, scratch);
                for (int column = 0; column < 64; column++) OriginalPixelHelper.IlOl(column, 64, expected, scratch);
            }
            for (int i = 0; i < expected.length; i++) {
                int pixel = expected[i];
                float r = (pixel >> 16) & 255;
                float g = (pixel >> 8) & 255;
                float b = pixel & 255;
                float l = .114f * b + .587f * g + .299f * r;
                expected[i] = (pixel & 0xff000000)
                        | (OriginalPixelHelper.IIlO((((r - l) * 1.25f) + l) / 255f) << 16)
                        | (OriginalPixelHelper.IIlO((((g - l) * 1.25f) + l) / 255f) << 8)
                        | OriginalPixelHelper.IIlO((((b - l) * 1.25f) + l) / 255f);
            }
            check(Arrays.equals(CoverPixels.blurredBackground(input), expected));
        }
        checks++;
    }

    private static void blurRejectsWrongDimensions() {
        for (int[] bad : new int[][] {null, new int[0], new int[4095], new int[4097]}) {
            boolean rejected = false;
            try {
                CoverPixels.blurredBackground(bad);
            } catch (IllegalArgumentException expected) {
                rejected = true;
            }
            check(rejected);
        }
        checks++;
    }

    private static void blurEdgeAndTransparency() {
        int[] input = new int[4096];
        input[0] = 0xffffffff;
        int[] output = CoverPixels.blurredBackground(input);
        for (int pixel : output) check((pixel >>> 24) == 255);
        check((output[0] & 255) > 0);
        check(output[4095] == 0xff000000);
        checks++;
    }

    public static void main(String[] args) {
        geometryEndpoints();
        symmetricCoordinates();
        originalGapSplit();
        intervalsEntirelyInGap();
        gapHidesOnlyRightNeedle();
        originalEntranceStages();
        startupSweepBounds();
        backgroundOriginalMotion();
        blurUniformAndInputOwnership();
        blurMatchesDetachedOriginalHelper();
        blurRejectsWrongDimensions();
        blurEdgeAndTransparency();
        System.out.println("PASS: " + checks + " offline recovery checks");
        System.out.println("24 seeded pixel fixtures matched the detached original blur helper");
        System.out.println("Android Canvas was not executed; no pixel or vehicle compatibility verdict");
    }
}
