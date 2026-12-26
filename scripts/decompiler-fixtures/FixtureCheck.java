package decompilefixtures;

import java.util.Random;

public final class FixtureCheck {
    private static int checks;
    private static int failures;
    private static String currentMethod;

    private static void verify(boolean matches, Object expected, Object actual) {
        checks++;
        if (!matches) {
            failures++;
            System.err.println(currentMethod + ": expected " + expected + ", got " + actual);
        }
    }

    private static void run(String name, Runnable test) {
        currentMethod = name;
        int checksBefore = checks;
        int failuresBefore = failures;
        try {
            test.run();
        } catch (RuntimeException | AssertionError exception) {
            failures++;
            System.err.println(name + ": unexpected " + exception);
        }
        System.out.println("method=" + name
                + " result=" + (failures == failuresBefore ? "passed" : "failed")
                + " checks=" + (checks - checksBefore)
                + " failures=" + (failures - failuresBefore));
    }

    private static void equal(int expected, int actual) {
        verify(expected == actual, expected, actual);
    }

    private static void equal(String expected, String actual) {
        verify(expected.equals(actual), expected, actual);
    }

    private static void equal(float expected, float actual) {
        verify(Float.floatToIntBits(expected) == Float.floatToIntBits(actual), expected, actual);
    }

    private static void equal(double expected, double actual) {
        verify(Double.doubleToLongBits(expected) == Double.doubleToLongBits(actual), expected, actual);
    }

    public static void main(String[] arguments) {
        run("longRatio", () -> {
            long[] values = {0, 1, 5, -7, Long.MAX_VALUE, Long.MIN_VALUE};
            long[] totals = {0, -1, 2, 3, Long.MAX_VALUE};
            for (long value : values) {
                for (long total : totals) {
                    equal(total <= 0 ? Float.NaN : (float) value / (float) total,
                            ControlFlowFixture.longRatio(value, total));
                }
            }
        });
        run("arcRadius", () -> {
            equal(5.0, ControlFlowFixture.arcRadius(2, 4));
            equal(1.0, ControlFlowFixture.arcRadius(2, 0));
            equal(Double.NaN, ControlFlowFixture.arcRadius(0, 4));
            equal(Double.NaN, ControlFlowFixture.arcRadius(-2, 4));
            equal(Double.NaN, ControlFlowFixture.arcRadius(Double.NaN, 4));
            equal(Double.NaN, ControlFlowFixture.arcRadius(2, Double.POSITIVE_INFINITY));
            equal(Double.NaN, ControlFlowFixture.arcRadius(Double.POSITIVE_INFINITY, 2));
        });

        run("denseSwitch", () -> {
            int[] dense = {11, 23, 37, 41};
            for (int value = -3; value <= 6; value++) {
                equal(value >= 0 && value < dense.length ? dense[value] : -1,
                        ControlFlowFixture.denseSwitch(value));
            }
        });
        run("sparseSwitch", () -> {
            int[] sparse = {-99, -98, 7, 8, 100003, 100004, Integer.MIN_VALUE, Integer.MAX_VALUE};
            for (int value : sparse) {
                int expected = value == -99 ? 13 : value == 7 ? 29 : value == 100003 ? 53 : 0;
                equal(expected, ControlFlowFixture.sparseSwitch(value));
            }
        });
        run("nestedSum", () -> {
            equal(0, ControlFlowFixture.nestedSum(null));
            equal(0, ControlFlowFixture.nestedSum(new int[0][]));
            equal(0, ControlFlowFixture.nestedSum(new int[][] {{0, 9}, {-1, 8}, null}));
            equal(16, ControlFlowFixture.nestedSum(new int[][] {{1, 2, 0, 8}, {3, -1, 20}, null, {2, 3}}));
            equal(-2147483645, ControlFlowFixture.nestedSum(new int[][] {{Integer.MAX_VALUE, 2}}));
        });

        run("parseAndClamp", () -> {
            String[] text = {"-999", " 17 ", "2147483647", "oops", null, "", "101", "100"};
            int[] clamped = {0, 17, 100, 0, 0, 0, 100, 100};
            for (int index = 0; index < text.length; index++) {
                int before = ControlFlowFixture.parseCalls;
                equal(clamped[index], ControlFlowFixture.parseAndClamp(text[index], 0, 100));
                equal(before + 1, ControlFlowFixture.parseCalls);
            }
            int before = ControlFlowFixture.parseCalls;
            try {
                ControlFlowFixture.parseAndClamp("3", 10, 0);
                throw new AssertionError("Invalid range was accepted");
            } catch (IllegalArgumentException expected) {
                checks++;
            }
            equal(before, ControlFlowFixture.parseCalls);
        });
        run("finallyReturn", () -> {
            int[] inputs = {-2, -1, 0, 1, 2, 9, 100};
            int[] returns = {-1, -1, 11, 99, 49, 11, 0};
            for (int index = 0; index < inputs.length; index++) {
                int count = ControlFlowFixture.finallyCalls;
                equal(returns[index], ControlFlowFixture.finallyReturn(inputs[index]));
                equal(count + 1, ControlFlowFixture.finallyCalls);
            }
        });

        run("rotateChecksum", () -> {
            Random random = new Random(29371);
            int[] seeds = {0, 1, Integer.MIN_VALUE, Integer.MAX_VALUE};
            for (int length : new int[] {0, 1, 2, 5, 16, 31, 64, 255}) {
                byte[] bytes = new byte[length];
                random.nextBytes(bytes);
                for (int seed : seeds) {
                    int expected = seed;
                    for (byte value : bytes) expected = Integer.rotateLeft(expected, 5) ^ (value & 255);
                    equal(expected, ControlFlowFixture.rotateChecksum(bytes, seed));
                }
            }
        });
        run("contentKind", () -> {
            Object[] objects = {null, "", "sample", 42, -13L, 8.75, new int[4], new Object()};
            int[] kinds = {0, 0, 6, 42, -13, 8, 4, -99};
            for (int index = 0; index < objects.length; index++) {
                equal(kinds[index], ControlFlowFixture.contentKind(objects[index]));
            }
        });
        run("joinFiltered", () -> {
            equal("", ControlFlowFixture.joinFiltered(new String[0]));
            equal("", ControlFlowFixture.joinFiltered(new String[] {null, "", "   "}));
            equal("a|b|c", ControlFlowFixture.joinFiltered(new String[] {" a ", null, "", "b", " c"}));
        });
        run("stringSwitch", () -> {
            String[] modes = {null, "", "Aa", "BB", "day", "night", "other"};
            int[] branches = {-1, 0, 17, 29, 1, 2, 0};
            for (int index = 0; index < modes.length; index++) {
                equal(branches[index], ControlFlowFixture.stringSwitch(modes[index]));
            }
        });
        run("finiteBlend", () -> {
            float[] progress = {Float.NEGATIVE_INFINITY, -1, 0, 0.25f, 0.5f, 1, 2, Float.POSITIVE_INFINITY, Float.NaN};
            float[] blended = {2, 2, 2, 3, 4, 6, 6, 6, 2};
            for (int index = 0; index < progress.length; index++) {
                equal(blended[index], ControlFlowFixture.finiteBlend(2, 6, progress[index]));
            }
        });
        if (failures != 0) {
            throw new AssertionError(failures + " failures in " + checks + " synthetic behavior checks");
        }
        System.out.println(checks + " synthetic behavior checks passed");
    }
}
