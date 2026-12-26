package dev.instrument.embracestudy;

import android.Manifest;
import android.app.Activity;
import android.content.Context;
import android.content.pm.PackageManager;
import android.media.audiofx.Visualizer;

/**
 * Real audio input for the cluster equaliser.
 *
 * <p>Android MediaSession exposes metadata and playback state but no PCM stream, so the old
 * equaliser could only dance to its own clock. This source attaches a {@link Visualizer} to audio
 * session 0 (the global output mix), which is the only public path that sees what another app -
 * including QQ Music - is actually playing. It needs {@code RECORD_AUDIO} at runtime and
 * {@code MODIFY_AUDIO_SETTINGS} in the manifest; without them the visualizer refuses to construct
 * and the spectrum falls back to a low idle row rather than pretending to analyse audio.
 *
 * <p>QQ Music's own player visualizer uses a private audio-session id from its player SDK, which a
 * third-party display cannot obtain. Session 0 is source-agnostic and therefore works for every
 * player on this head unit. The FFT is reduced to the same 16 log-spaced bands the reference
 * spectrum shaders consume.
 */
final class AudioSpectrumSource {
    /** Number of source bands in the QQ Music spectrum shaders ({@code spectrumArray[16]}). */
    static final int BAND_COUNT = 16;
    static final int REQUEST_RECORD_AUDIO = 2209;
    private static final long DATA_TIMEOUT_MS = 1500L;
    private static final float SMOOTH_DECAY = 0.82f;
    private static final float PEAK_DECAY = 0.965f;
    private static final float MIN_HZ = 40f;
    private static final float MAX_HZ = 16000f;

    private static final AudioSpectrumSource INSTANCE = new AudioSpectrumSource();
    static AudioSpectrumSource get() { return INSTANCE; }

    private final Object lock = new Object();
    private final float[] bands = new float[BAND_COUNT];
    private final float[] peaks = new float[BAND_COUNT];
    private Context app;
    private volatile Visualizer visualizer;
    private volatile boolean wanted;
    private volatile long lastAttemptAt;
    private volatile long lastDataAt;
    private volatile String status = "未启用";

    private AudioSpectrumSource() { }

    void bind(Context context) {
        if (context == null) return;
        Context next = context.getApplicationContext();
        if (next != null) app = next;
    }

    boolean permissionGranted() {
        return app != null && app.checkSelfPermission(Manifest.permission.RECORD_AUDIO)
                == PackageManager.PERMISSION_GRANTED;
    }

    void requestPermission(Activity activity) {
        if (activity == null || permissionGranted()) return;
        try {
            activity.requestPermissions(
                    new String[] {Manifest.permission.RECORD_AUDIO}, REQUEST_RECORD_AUDIO);
            status = "正在请求录音权限";
        } catch (RuntimeException unavailable) {
            status = "无法请求录音权限";
        }
    }

    /** Re-evaluates the runtime grant after the permission dialog closes. */
    void permissionChanged() {
        boolean wasWanted = wanted;
        wanted = false;
        if (wasWanted) setActive(true);
    }

    /**
     * Returns the current 16 bands while music is playing and the mix capture is live, otherwise
     * {@code null}. A null result means the renderer must hold a low idle row, not invent motion.
     */
    float[] bands(boolean playing) {
        setActive(playing);
        if (!playing || !available()) return null;
        synchronized (lock) {
            float[] copy = new float[BAND_COUNT];
            System.arraycopy(bands, 0, copy, 0, BAND_COUNT);
            return copy;
        }
    }

    /** Peak values with a slower decay, for the bright caps above each bar. */
    float[] peaks() {
        synchronized (lock) {
            float[] copy = new float[BAND_COUNT];
            System.arraycopy(peaks, 0, copy, 0, BAND_COUNT);
            return copy;
        }
    }

    boolean available() {
        return visualizer != null && System.currentTimeMillis() - lastDataAt < DATA_TIMEOUT_MS;
    }

    String status() { return status; }

    void setActive(boolean active) {
        if (wanted == active) {
            if (active && visualizer == null && permissionGranted()
                    && System.currentTimeMillis() - lastAttemptAt > 4000L) attach();
            return;
        }
        wanted = active;
        if (active) {
            if (!permissionGranted()) {
                status = "未授权录音：频谱不跳动";
                return;
            }
            attach();
        } else {
            release();
            status = "已暂停";
        }
    }

    private void attach() {
        lastAttemptAt = System.currentTimeMillis();
        Visualizer created = null;
        try {
            created = new Visualizer(0); // the global output mix, independent of the player app
            int[] range = Visualizer.getCaptureSizeRange();
            int size = 1024;
            if (range != null && range.length == 2) {
                size = Math.max(range[0], Math.min(1024, range[1]));
            }
            created.setCaptureSize(size);
            created.setScalingMode(Visualizer.SCALING_MODE_NORMALIZED);
            int rate = Math.min(20000, Visualizer.getMaxCaptureRate());
            if (rate <= 0) rate = 20000;
            created.setDataCaptureListener(capture, rate, false, true);
            created.setEnabled(true);
            visualizer = created;
            status = "跟随音乐输出（16 频段）";
        } catch (SecurityException denied) {
            releaseQuietly(created);
            status = "录音权限被拒绝：频谱不跳动";
        } catch (RuntimeException | LinkageError unavailable) {
            releaseQuietly(created);
            status = "车机不提供混音频谱：频谱不跳动";
        }
    }

    private void release() {
        Visualizer current = visualizer;
        visualizer = null;
        releaseQuietly(current);
        synchronized (lock) {
            for (int i = 0; i < BAND_COUNT; i++) { bands[i] = 0f; peaks[i] = 0f; }
        }
    }

    private static void releaseQuietly(Visualizer value) {
        if (value == null) return;
        try {
            value.setEnabled(false);
            value.setDataCaptureListener(null, 0, false, false);
            value.release();
        } catch (RuntimeException ignored) { }
    }

    private final Visualizer.OnDataCaptureListener capture = new Visualizer.OnDataCaptureListener() {
        @Override public void onWaveFormDataCapture(Visualizer visualizer, byte[] waveform,
                int samplingRate) { }

        @Override public void onFftDataCapture(Visualizer visualizer, byte[] fft,
                int samplingRate) {
            if (fft == null || fft.length < 8) return;
            float[] next = bandsFromFft(fft, samplingRate > 0 ? samplingRate : 48000);
            synchronized (lock) {
                for (int i = 0; i < BAND_COUNT; i++) {
                    float value = next[i];
                    bands[i] = Math.max(value, bands[i] * SMOOTH_DECAY);
                    peaks[i] = Math.max(bands[i], peaks[i] * PEAK_DECAY);
                }
            }
            lastDataAt = System.currentTimeMillis();
        }
    };

    /**
     * Maps raw Visualizer FFT bytes onto the 16 log-spaced source bands used by QQ Music's shaders.
     * Package-private so the mapping can be verified without a real audio device.
     */
    static float[] bandsFromFft(byte[] fft, int sampleRate) {
        float[] out = new float[BAND_COUNT];
        if (fft == null || fft.length < 8 || sampleRate <= 0) return out;
        float nyquist = sampleRate / 2f;
        float top = Math.min(MAX_HZ, nyquist * 0.98f);
        if (top <= MIN_HZ) return out;
        float ratio = top / MIN_HZ;
        int bins = fft.length / 2; // N real bytes describe N/2 complex FFT bins
        for (int band = 0; band < BAND_COUNT; band++) {
            float low = MIN_HZ * (float) Math.pow(ratio, band / (double) BAND_COUNT);
            float high = MIN_HZ * (float) Math.pow(ratio, (band + 1) / (double) BAND_COUNT);
            int from = Math.max(1, (int) Math.floor(low * fft.length / sampleRate));
            int to = Math.min(bins - 1, (int) Math.ceil(high * fft.length / sampleRate));
            float peak = 0f;
            for (int bin = from; bin <= to; bin++) {
                int real = fft[bin * 2] & 0xff;
                int imag = fft[bin * 2 + 1] & 0xff;
                // Visualizer returns signed 8-bit real/imaginary parts centred on zero.
                float re = real > 127 ? real - 256 : real;
                float im = imag > 127 ? imag - 256 : imag;
                peak = Math.max(peak, (float) Math.sqrt(re * re + im * im) / 181f);
            }
            float raw = peak;
            // Gentle high-frequency lift and perceptual curve, like the reference's source bands.
            float tilt = 1f + band * 0.025f;
            out[band] = Math.max(0f, Math.min(1f, (float) Math.pow(raw * tilt, 0.78)));
        }
        return out;
    }
}
