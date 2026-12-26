package dev.instrument.testplayer;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Shader;

/** Original generated audio/artwork fixtures, not downloaded music or theme assets. */
final class DemoTracks {
    static final int RATE = 16000;
    static final int SECONDS = 30;
    static final String[] TITLES = {"蓝色地平线", "琥珀黄昏", "霓虹都市", "青竹林"};
    /** Two-tone palettes, one per track; the artwork is generated, never downloaded. */
    private static final int[][] PALETTES = {
            {0xff083c91, 0xff1ac7ee},   // blue horizon
            {0xff96300a, 0xffffb12b},   // amber dusk
            {0xff6a0a6e, 0xfff23cae},   // neon city
            {0xff06513c, 0xff37d9a0}    // bamboo grove
    };
    /** Melody note sets and bass roots, kept distinct so adjacent covers are easy to tell apart. */
    private static final int[][] NOTES = {
            {60, 64, 67, 72, 69, 67, 64, 62},
            {57, 60, 64, 67, 65, 64, 60, 55},
            {62, 65, 69, 74, 71, 69, 65, 60},
            {59, 62, 66, 71, 67, 66, 62, 57}
    };
    private static final double[] BASS_HZ = {130.8128, 110, 146.8324, 98};
    private static final double[] BEATS = {.375, .625, .5, .75};
    static final String LRC_KEY = "dev.instrument.testplayer.LRC";

    static Bitmap cover(int index) {
        int safe = index % TITLES.length;
        Bitmap result = Bitmap.createBitmap(384, 384, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(result);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        int[] colors = PALETTES[safe];
        paint.setShader(new LinearGradient(0, 0, 384, 384, colors, null, Shader.TileMode.CLAMP));
        canvas.drawRect(0, 0, 384, 384, paint);
        paint.setShader(null);
        paint.setColor(Color.WHITE);
        paint.setAlpha(70);
        for (int i = 0; i < 5; i++) canvas.drawCircle(192, 195, 35 + i * 30, paint);
        paint.setAlpha(255);
        paint.setTextSize(30);
        paint.setTextAlign(Paint.Align.CENTER);
        canvas.drawText(TITLES[safe].substring(0, 2), 192, 340, paint);
        return result;
    }

    static String lyrics(int index) {
        return "[00:00.00]" + TITLES[index % TITLES.length] + "\n"
                + "[00:05.00]原创纯音乐播放测试\n"
                + "[00:10.00]仪表颜色跟随歌曲封面\n"
                + "[00:15.00]演示文字跟随音乐进度\n"
                + "[00:20.00]暂停音乐时文字保持不动\n"
                + "[00:25.00]切换歌曲改变主题配色";
    }

    static short[] audio(int index) {
        int safe = index % TITLES.length;
        short[] pcm = new short[RATE * SECONDS];
        int[] notes = NOTES[safe];
        double beat = BEATS[safe];
        for (int i = 0; i < pcm.length; i++) {
            double time = i / (double) RATE;
            int note = notes[(int) (time / beat) % notes.length];
            double local = time % beat;
            double frequency = 440 * Math.pow(2, (note - 69) / 12.0);
            double envelope = Math.min(1, local / .015) * Math.min(1, (beat - local) / .04)
                    * Math.exp(-local * 1.8);
            double melody = Math.sin(2 * Math.PI * frequency * time)
                    + .2 * Math.sin(4 * Math.PI * frequency * time);
            double bass = Math.sin(2 * Math.PI * BASS_HZ[safe] * time);
            double edge = Math.min(1, time / .06) * Math.min(1, (SECONDS - time) / .06);
            pcm[i] = (short) (32767 * .12 * edge * (melody * envelope * .7 + bass * .15));
        }
        return pcm;
    }
}
