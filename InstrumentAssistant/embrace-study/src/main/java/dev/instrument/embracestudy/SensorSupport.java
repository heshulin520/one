package dev.instrument.embracestudy;

final class SensorSupport {
    private SensorSupport() { }
    static boolean active(String status) {
        return "active".equalsIgnoreCase(status);
    }
}
