package dev.instrument.osncollector;

public interface ProgressListener {
    void onProgress(String stage, int current, int total);
}
