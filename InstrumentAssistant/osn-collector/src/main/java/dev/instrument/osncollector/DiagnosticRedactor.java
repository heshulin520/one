package dev.instrument.osncollector;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Field-aware redaction for read-only dumpsys text.
 *
 * <p>Lesson from the LYNK OS N CarPlay adapter: a case-insensitive "contains sensitive word"
 * filter that drops the WHOLE LINE also deletes safety metadata (e.g. a field named
 * {@code wirelessSsidPresent} carries only a presence flag, not the SSID). Here a secret is
 * redacted by replacing ONLY its value; the key, presence flags, source categories and failure
 * codes survive. Firmware version strings (Build.DISPLAY style) are never mistaken for IPs.
 */
final class DiagnosticRedactor {
    private DiagnosticRedactor() {}

    // 精确键名边界匹配；只替换紧跟其后的值，保留 key 与所在行。
    private static final Pattern SECRET_KEY_VALUE = Pattern.compile(
            "(?i)(\\b(serial(no)?|vin|imei|meid|iccid|android_?id|device_?id|"
                    + "mac_?address|wifi_?mac|bt_?mac|bssid|ssid|pass(word)?|passphrase|psk|"
                    + "token|secret|private_?key|api_?key)\\b\\s*[:=]\\s*)([^\\s,;]+)");
    private static final Pattern MAC_ADDRESS = Pattern.compile(
            "(?i)\\b(?:[0-9a-f]{2}:){5}[0-9a-f]{2}\\b");
    private static final Pattern IPV4 = Pattern.compile(
            "\\b(?:\\d{1,3}\\.){3}\\d{1,3}\\b");
    // 版本/固件行不是网络地址：出现这些键时跳过 IP 替换，避免误伤 23.01.10.30531 之类。
    private static final Pattern VERSION_CONTEXT = Pattern.compile(
            "(?i)\\b(build|firmware|version|patch|sdk|release|incremental|display|ro\\.build)\\b");

    static String redact(String text) {
        if (text == null || text.isEmpty()) return text;
        String[] lines = text.split("\\r?\\n", -1);
        StringBuilder safe = new StringBuilder(text.length());
        for (int i = 0; i < lines.length; i++) {
            if (i > 0) safe.append('\n');
            safe.append(redactLine(lines[i]));
        }
        return safe.toString();
    }

    static String redactLine(String line) {
        String result = replaceSecretValues(line);
        result = MAC_ADDRESS.matcher(result).replaceAll("[redacted:mac]");
        if (!VERSION_CONTEXT.matcher(result).find())
            result = IPV4.matcher(result).replaceAll("[redacted:ipv4]");
        return result;
    }

    private static String replaceSecretValues(String line) {
        Matcher matcher = SECRET_KEY_VALUE.matcher(line);
        StringBuffer out = new StringBuffer();
        while (matcher.find()) {
            String category = matcher.group(2).toLowerCase().replace("_", "");
            matcher.appendReplacement(out,
                    Matcher.quoteReplacement(matcher.group(1) + "[redacted:" + category + "]"));
        }
        matcher.appendTail(out);
        return out.toString();
    }
}
