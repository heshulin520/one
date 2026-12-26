package dev.instrument.embracestudy;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/**
 * Read-only weather lookup for the parked date/weather stamp.
 *
 * <p>One HTTPS GET to wttr.in JSON (no API key, no account, no vehicle interface); the response is
 * reduced to a Chinese condition label and the current temperature. Refreshed in the background
 * at most every {@link #FRESH_MS}, retried no sooner than {@link #RETRY_MS} when offline, and
 * cached in SharedPreferences so the last good reading survives a restart. A failed or missing
 * lookup never fabricates weather: the stamp keeps its waiting placeholder until a real answer
 * arrives. This is the only reason the app requests INTERNET.
 */
final class WeatherBridge {
    static final String PREFS = "weather_v1";
    static final String ENDPOINT = "https://wttr.in/?format=j1&lang=zh";
    static final long FRESH_MS = 30 * 60 * 1000L;
    static final long RETRY_MS = 5 * 60 * 1000L;
    private static final int CONNECT_TIMEOUT_MS = 5000;
    private static final int READ_TIMEOUT_MS = 6000;
    private static final int MAX_RESPONSE_BYTES = 262144;
    private static final Object LOCK = new Object();
    private static long lastAttempt;
    private static boolean fetching;
    private static WeatherReport cached;

    private WeatherBridge() { }

    /** Last cached reading, loaded once from preferences. Never performs network I/O. */
    static WeatherReport cached(Context context) {
        synchronized (LOCK) {
            if (cached != null) return cached;
        }
        SharedPreferences prefs = context.getApplicationContext()
                .getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        String condition = prefs.getString("condition", "");
        int temperature = prefs.getInt("temperature", 0);
        long fetchedAt = prefs.getLong("fetched_at", 0L);
        WeatherReport loaded = fetchedAt > 0L && !condition.isEmpty()
                ? new WeatherReport(condition, temperature, fetchedAt) : WeatherReport.NONE;
        synchronized (LOCK) {
            if (cached == null) cached = loaded;
            return cached;
        }
    }

    /**
     * Starts one background lookup when the cached value is missing or older than
     * {@link #FRESH_MS}. {@code onChanged} runs on the main thread only after a successful update,
     * so callers can push the new reading into the visible view.
     */
    static void refreshIfStale(Context context, Runnable onChanged) {
        final Context app = context.getApplicationContext();
        WeatherReport current = cached(app);
        long now = System.currentTimeMillis();
        if (current.valid() && now - current.fetchedAtMillis < FRESH_MS) return;
        synchronized (LOCK) {
            if (fetching) return;
            if (lastAttempt > 0L && now - lastAttempt >= 0L && now - lastAttempt < RETRY_MS) return;
            fetching = true;
            lastAttempt = now;
        }
        final Handler main = new Handler(Looper.getMainLooper());
        Thread worker = new Thread(() -> {
            WeatherReport fresh = null;
            try {
                fresh = parse(fetch(ENDPOINT));
            } catch (IOException | RuntimeException ignored) {
                // Offline or malformed answer: keep the cached value, the stamp shows its age.
            }
            if (fresh != null && fresh.valid()) {
                store(app, fresh);
                synchronized (LOCK) { cached = fresh; }
            }
            synchronized (LOCK) { fetching = false; }
            if (fresh != null && fresh.valid() && onChanged != null) {
                main.post(onChanged);
            }
        }, "weather-lookup");
        worker.setDaemon(true);
        worker.start();
    }

    private static String fetch(String endpoint) throws IOException {
        HttpURLConnection connection = (HttpURLConnection) new URL(endpoint).openConnection();
        try {
            connection.setConnectTimeout(CONNECT_TIMEOUT_MS);
            connection.setReadTimeout(READ_TIMEOUT_MS);
            connection.setRequestMethod("GET");
            connection.setRequestProperty("Accept", "application/json");
            connection.setRequestProperty("User-Agent", "InstrumentAssistant-Weather");
            connection.setUseCaches(false);
            int code = connection.getResponseCode();
            if (code != HttpURLConnection.HTTP_OK) throw new IOException("HTTP " + code);
            try (InputStream input = connection.getInputStream();
                 ByteArrayOutputStream output = new ByteArrayOutputStream()) {
                byte[] buffer = new byte[4096];
                int read;
                while ((read = input.read(buffer)) > 0) {
                    output.write(buffer, 0, read);
                    if (output.size() > MAX_RESPONSE_BYTES) {
                        throw new IOException("Weather response too large");
                    }
                }
                return output.toString("UTF-8");
            }
        } finally {
            connection.disconnect();
        }
    }

    /** Extracts condition + temperature from wttr.in JSON; null when there is no usable reading. */
    static WeatherReport parse(String body) {
        if (body == null || body.isEmpty()) return null;
        try {
            JSONObject root = new JSONObject(body);
            JSONArray current = root.optJSONArray("current_condition");
            if (current == null || current.length() == 0) return null;
            JSONObject condition = current.optJSONObject(0);
            if (condition == null) return null;
            String rawTemp = condition.optString("temp_C", "");
            if (rawTemp.isEmpty()) return null;
            int temperature = Math.round(Float.parseFloat(rawTemp));
            String label = labelFor(condition.optInt("weatherCode", -1));
            if (label.isEmpty()) return null;
            return new WeatherReport(label, temperature, System.currentTimeMillis());
        } catch (JSONException | NumberFormatException failure) {
            return null;
        }
    }

    /** WorldWeatherOnline weatherCode to a short Chinese label; unknown codes give "". */
    static String labelFor(int code) {
        switch (code) {
            case 113: return "晴";
            case 116: return "多云";
            case 119: case 122: return "阴";
            case 143: return "薄雾";
            case 176: return "零星小雨";
            case 179: return "零星小雪";
            case 182: case 185: return "雨夹雪";
            case 200: return "雷阵雨";
            case 227: return "吹雪";
            case 230: return "暴雪";
            case 248: return "雾";
            case 260: return "冻雾";
            case 263: case 266: case 293: case 296: return "小雨";
            case 281: case 311: return "冻雨";
            case 284: case 314: return "强冻雨";
            case 299: case 302: return "中雨";
            case 305: case 308: return "大雨";
            case 317: case 320: return "雨夹雪";
            case 323: case 326: return "小雪";
            case 329: case 332: return "中雪";
            case 335: case 338: return "大雪";
            case 350: case 374: case 377: return "冰粒";
            case 353: return "阵雨";
            case 356: case 359: return "暴雨";
            case 362: case 365: return "阵性雨夹雪";
            case 368: return "阵雪";
            case 371: return "强阵雪";
            case 386: return "雷阵雨";
            case 389: return "强雷雨";
            case 392: case 395: return "雷阵雪";
            default: return "";
        }
    }

    private static void store(Context context, WeatherReport report) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putString("condition", report.condition)
                .putInt("temperature", report.temperatureC)
                .putLong("fetched_at", report.fetchedAtMillis)
                .apply();
    }

    /** Test seam: store a reading without touching the network. */
    static void saveForTest(Context context, WeatherReport report) {
        store(context, report);
    }

    /** Test seam: forget the in-memory cache and retry timer (preferences are left untouched). */
    static void resetForTest() {
        synchronized (LOCK) {
            cached = null;
            fetching = false;
            lastAttempt = 0L;
        }
    }
}
