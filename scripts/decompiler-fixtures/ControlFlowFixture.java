package decompilefixtures;

public final class ControlFlowFixture {
    public static int parseCalls;
    public static int finallyCalls;

    private ControlFlowFixture() {}

    public static float longRatio(long value, long total) {
        if (total <= 0) return Float.NaN;
        return (float) value / (float) total;
    }

    public static double arcRadius(double depth, double halfHeight) {
        if (!Double.isFinite(depth) || depth <= 0 || !Double.isFinite(halfHeight)) {
            return Double.NaN;
        }
        return (depth * depth + halfHeight * halfHeight) / (2 * depth);
    }

    public static int denseSwitch(int value) {
        switch (value) {
            case 0: return 11;
            case 1: return 23;
            case 2: return 37;
            case 3: return 41;
            default: return -1;
        }
    }

    public static int sparseSwitch(int value) {
        switch (value) {
            case -99: return 13;
            case 7: return 29;
            case 100003: return 53;
            default: return 0;
        }
    }

    public static int nestedSum(int[][] grid) {
        if (grid == null) return 0;
        int sum = 0;
        outer: for (int[] row : grid) {
            if (row == null) continue;
            for (int column = 0; column < row.length; column++) {
                int value = row[column];
                if (value < 0) break;
                if (value == 0) continue outer;
                sum += value * (column + 1);
            }
        }
        return sum;
    }

    public static int parseAndClamp(String value, int lower, int upper) {
        if (lower > upper) throw new IllegalArgumentException("Invalid range");
        try {
            return Math.max(lower, Math.min(upper, Integer.parseInt(value.trim())));
        } catch (NumberFormatException | NullPointerException exception) {
            return lower;
        } finally {
            parseCalls++;
        }
    }

    public static int finallyReturn(int value) {
        try {
            if (value < 0) throw new IllegalArgumentException("Negative input");
            if (value == 0) return 11;
            return 99 / value;
        } catch (IllegalArgumentException exception) {
            return -1;
        } finally {
            finallyCalls++;
        }
    }

    public static int rotateChecksum(byte[] data, int seed) {
        int state = seed;
        for (byte value : data) {
            state = ((state << 5) | (state >>> 27)) ^ (value & 255);
        }
        return state;
    }

    public static int contentKind(Object value) {
        if (value == null) return 0;
        if (value instanceof String) return ((String) value).length();
        if (value instanceof Number) return ((Number) value).intValue();
        if (value instanceof int[]) return ((int[]) value).length;
        return -99;
    }

    public static String joinFiltered(String[] values) {
        StringBuilder result = new StringBuilder();
        for (String value : values) {
            if (value == null || value.trim().isEmpty()) continue;
            if (result.length() > 0) result.append('|');
            result.append(value.trim());
        }
        return result.toString();
    }

    public static int stringSwitch(String value) {
        if (value == null) return -1;
        // Aa and BB have the same Java hash, but must select different branches.
        switch (value) {
            case "Aa": return 17;
            case "BB": return 29;
            case "day": return 1;
            case "night": return 2;
            default: return 0;
        }
    }

    public static float finiteBlend(float start, float end, float progress) {
        if (Float.isNaN(progress)) return start;
        float bounded = Math.max(0, Math.min(1, progress));
        return start + (end - start) * bounded;
    }
}
