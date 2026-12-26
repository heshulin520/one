package dev.instrument.recovered;

/** Original gk2.o0oO, IOoO accent and onDraw palette smoothing, without integrations. */
public final class CoverPalette {
    private float hue = 338;
    private float saturation = 1;
    private float targetHue = 338;
    private float targetSaturation = 1;
    private long lastFrame = -1;

    public static float[] fromPixels(int[] pixels) {
        if (pixels == null) throw new IllegalArgumentException("Missing cover pixels");
        double chromaSum = 0, sinSum = 0, cosSum = 0;
        for (int pixel : pixels) {
            float red = ((pixel >> 16) & 255) / 255f;
            float green = ((pixel >> 8) & 255) / 255f;
            float blue = (pixel & 255) / 255f;
            float maximum = Math.max(red, Math.max(green, blue));
            float chroma = maximum - Math.min(red, Math.min(green, blue));
            chromaSum += chroma;
            if (chroma >= .15f) {
                float sector = maximum == red ? (((green - blue) / chroma) % 6 + 6) % 6
                        : maximum == green ? (blue - red) / chroma + 2
                        : (red - green) / chroma + 4;
                double angle = sector * Math.PI / 3;
                double weight = chroma * (angle <= .6 || angle >= 1.4 ? 1 : .35);
                cosSum = Math.cos(angle) * weight + cosSum;
                sinSum = Math.sin(angle) * weight + sinSum;
            }
        }
        double average = chromaSum / Math.max(1, pixels.length);
        return new float[] {(float) ((Math.toDegrees(Math.atan2(sinSum, cosSum)) + 360) % 360),
                average < .06 ? 0 : (float) Math.max(.75, Math.min(1, average / .25))};
    }

    public void setTarget(float newHue, float newSaturation) {
        if (!Float.isFinite(newHue) || !Float.isFinite(newSaturation)) {
            throw new IllegalArgumentException("Palette inputs must be finite");
        }
        targetHue = (newHue % 360 + 360) % 360;
        targetSaturation = EmbraceGeometry.clamp(newSaturation, 1);
    }

    public void reset() {
        hue = 338;
        saturation = 1;
        lastFrame = -1;
    }

    public void advance(long now) {
        if (now < 0 || (lastFrame >= 0 && now < lastFrame)) {
            throw new IllegalArgumentException("Palette clock must not run backwards");
        }
        float dt = lastFrame < 0 ? 0 : Math.min(.05f, (now - lastFrame) / 1000f);
        lastFrame = now;
        float hueDelta = (targetHue - hue + 540) % 360 - 180;
        float saturationDelta = targetSaturation - saturation;
        if (Math.abs(hueDelta) > .6f || Math.abs(saturationDelta) > .01f) {
            float mix = 1 - (float) Math.exp(-dt / .28f);
            hue = (hueDelta * mix + hue + 360) % 360;
            saturation = saturationDelta * mix + saturation;
        } else {
            hue = targetHue;
            saturation = targetSaturation;
        }
    }

    public int accent() { return accent(hue, saturation); }
    public float hue() { return hue; }
    public float saturation() { return saturation; }

    public static int accent(float hue, float multiplier) {
        if (!Float.isFinite(hue) || !Float.isFinite(multiplier)) {
            throw new IllegalArgumentException("Palette inputs must be finite");
        }
        float bounded = EmbraceGeometry.clamp(multiplier, 1);
        return hsl(hue, .82f * bounded, bounded < .2f ? .9f : .58f);
    }

    private static int hsl(float hue, float saturation, float lightness) {
        float degrees = (hue % 360 + 360) % 360;
        float chroma = (1 - Math.abs(lightness * 2 - 1)) * saturation;
        float second = (1 - Math.abs((degrees / 60) % 2 - 1)) * chroma;
        float base = lightness - chroma / 2;
        float red, green, blue;
        if (degrees < 60) { red = chroma; green = second; blue = 0; }
        else if (degrees < 120) { red = second; green = chroma; blue = 0; }
        else if (degrees < 180) { red = 0; green = chroma; blue = second; }
        else if (degrees < 240) { red = 0; green = second; blue = chroma; }
        else if (degrees < 300) { red = second; green = 0; blue = chroma; }
        else { red = chroma; green = 0; blue = second; }
        return 0xff000000 | (channel(red + base) << 16)
                | (channel(green + base) << 8) | channel(blue + base);
    }

    private static int channel(float value) {
        return Math.max(0, Math.min(255, Math.round(value * 255)));
    }
}
