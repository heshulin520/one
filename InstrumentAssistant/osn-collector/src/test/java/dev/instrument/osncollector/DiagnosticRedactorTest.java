package dev.instrument.osncollector;

import static org.junit.Assert.*;
import org.junit.Test;

/** Value-level redaction must keep safety metadata that a whole-line filter would delete. */
public class DiagnosticRedactorTest {

    @Test public void secretValuesAreReplacedButKeysRemain() {
        String out = DiagnosticRedactor.redactLine("serialno: ABC123456789  imei=860000001234567");
        assertTrue(out.contains("serialno: [redacted:serialno]"));
        assertTrue(out.contains("imei=[redacted:imei]"));
        assertFalse(out.contains("ABC123456789"));
        assertFalse(out.contains("860000001234567"));
    }

    @Test public void presenceMetadataWithSensitiveSubstringSurvives() {
        // DiPlay 坑：字段名含 ssid 被整行过滤，导致"是否存在"的安全证据丢失。
        String out = DiagnosticRedactor.redactLine("wirelessSsidPresent=true source=settings");
        assertEquals("wirelessSsidPresent=true source=settings", out);
    }

    @Test public void macAndIpValuesRedactedWithoutDroppingLine() {
        String out = DiagnosticRedactor.redactLine("wlan0: 00:11:22:33:44:55 inet 192.168.1.2");
        assertTrue(out.contains("wlan0:"));
        assertTrue(out.contains("[redacted:mac]"));
        assertTrue(out.contains("[redacted:ipv4]"));
        assertFalse(out.contains("00:11:22:33:44:55"));
        assertFalse(out.contains("192.168.1.2"));
        assertFalse(out.contains("omitted")); // line kept, not dropped
    }

    @Test public void firmwareVersionIsNotMistakenForIpAddress() {
        String[] lines = {
                "ro.build.display.id=23.01.10.30531.60351",
                "Build.DISPLAY: 23.01.10.30531.60351",
                "security_patch=2026-10-05"
        };
        for (String line : lines) {
            String out = DiagnosticRedactor.redactLine(line);
            assertFalse("版本行不应被脱敏: " + line, out.contains("[redacted"));
            assertTrue(out.contains("30531") || out.contains("2026-10-05"));
        }
    }

    @Test public void passwordAndTokenValuesRedacted() {
        String out = DiagnosticRedactor.redactLine("password=secret123 token: abc.def.ghi");
        assertTrue(out.contains("password=[redacted:password]"));
        assertTrue(out.contains("token: [redacted:token]"));
        assertFalse(out.contains("secret123"));
        assertFalse(out.contains("abc.def.ghi"));
    }

    @Test public void multiLinePreservesStructureAndMetadata() {
        String input = "serialno: ABC123\nwirelessSsidPresent=true\nip 10.0.0.1\n";
        String out = DiagnosticRedactor.redact(input);
        assertEquals(3, out.split("\\r?\\n", -1).length - 1);
        assertTrue(out.contains("[redacted:serialno]"));
        assertTrue(out.contains("wirelessSsidPresent=true"));
        assertTrue(out.contains("[redacted:ipv4]"));
    }
}
