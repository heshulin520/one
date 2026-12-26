package dev.instrument.diagnostics;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.graphics.Color;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import java.io.IOException;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

public final class DiagnosticActivity extends Activity {
    static final int EXPORT_REPORT = 41;
    private String report;
    private String pendingExportKey;
    private TextView reportView;
    private TextView statusView;
    private Button refreshButton, copyButton, exportButton, localButton;
    private DiagnosticFiles files;
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final Handler main = new Handler(Looper.getMainLooper());
    private Future<?> lastTask;
    private int activeJobs;
    private boolean closed;

    @Override public void onCreate(Bundle saved) {
        super.onCreate(saved);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        int padding = Math.round(12 * getResources().getDisplayMetrics().density);
        root.setPadding(padding, padding, padding, padding);
        root.setBackgroundColor(0xfff3f5f1);
        root.addView(label(getString(R.string.heading), 22));
        root.addView(label(getString(R.string.notice), 15));
        LinearLayout buttons = new LinearLayout(this);
        refreshButton = button(buttons, R.string.refresh);
        refreshButton.setOnClickListener(v -> refresh());
        copyButton = button(buttons, R.string.copy);
        copyButton.setOnClickListener(v -> copyReport());
        exportButton = button(buttons, R.string.export);
        exportButton.setOnClickListener(v -> exportReport());
        root.addView(buttons);
        localButton = new Button(this);
        localButton.setText(R.string.save_local);
        localButton.setOnClickListener(v -> saveToAppDirectory());
        root.addView(localButton, new LinearLayout.LayoutParams(-1, -2));
        statusView = label(getString(R.string.collecting), 14);
        statusView.setSaveEnabled(false);
        root.addView(statusView);
        ScrollView scroll = new ScrollView(this);
        reportView = label("", 15);
        reportView.setTextIsSelectable(true);
        // TextView otherwise parcels the entire selectable report into view state too.
        reportView.setSaveEnabled(false);
        scroll.addView(reportView);
        root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        setContentView(root);
        files = new DiagnosticFiles(this);
        pendingExportKey = saved == null ? null : saved.getString("pending_export_key");
        if (saved == null) refresh();
        else work(R.string.collecting, () -> {
            try { return files.loadLatest(); }
            catch (IOException | RuntimeException invalidBackup) { return collectAndBackup(); }
        }, this::showReport);
    }

    private TextView label(String value, int size) {
        TextView view = new TextView(this);
        view.setText(value);
        view.setTextSize(size);
        view.setTextColor(Color.rgb(25, 44, 40));
        view.setPadding(0, 4, 0, 8);
        return view;
    }

    private Button button(LinearLayout row, int label) {
        Button button = new Button(this);
        button.setText(label);
        row.addView(button, new LinearLayout.LayoutParams(0, -2, 1));
        return button;
    }

    private void refresh() {
        if (activeJobs > 0 || pendingExportKey != null) return;
        work(R.string.collecting, this::collectAndBackup, this::showReport);
    }

    private String collectAndBackup() throws IOException {
        String snapshot = DiagnosticReport.collect(getApplicationContext());
        files.saveLatest(snapshot);
        return snapshot;
    }

    private void showReport(String snapshot) {
        report = snapshot;
        reportView.setText(snapshot);
        statusView.setText(getString(R.string.backup_ready, snapshot.getBytes(java.nio.charset.StandardCharsets.UTF_8).length));
    }

    void copyReport() {
        if (report == null || activeJobs > 0) return;
        try {
            if (DiagnosticFiles.bytes(report).length > DiagnosticFiles.CLIPBOARD_MAX_BYTES) {
                message(R.string.copy_too_large);
                return;
            }
            ClipboardManager clipboard = getSystemService(ClipboardManager.class);
            if (clipboard == null) throw new IllegalStateException("Clipboard unavailable");
            clipboard.setPrimaryClip(ClipData.newPlainText(getString(R.string.app_name), report));
            message(R.string.copied);
        } catch (IOException | RuntimeException failure) { error(R.string.copy_failed, failure); }
    }

    void saveToAppDirectory() {
        if (report == null || activeJobs > 0) return;
        String snapshot = report;
        work(R.string.saving, () -> files.saveToAppDirectory(snapshot),
                file -> statusView.setText(getString(R.string.local_saved, file.getAbsolutePath())));
    }

    @SuppressWarnings("deprecation")
    void exportReport() {
        if (report == null || activeJobs > 0 || pendingExportKey != null) return;
        String snapshot = report;
        work(R.string.preparing_export, () -> files.prepareExport(snapshot), key -> {
            pendingExportKey = key;
            launchPicker();
        });
    }

    @SuppressWarnings("deprecation")
    private void launchPicker() {
        Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT)
                .addCategory(Intent.CATEGORY_OPENABLE)
                .setType("application/json")
                .putExtra(Intent.EXTRA_TITLE, "vehicle-diagnostic.json");
        try {
            startActivityForResult(intent, EXPORT_REPORT);
            statusView.setText(R.string.select_destination);
        } catch (RuntimeException failure) {
            String key = pendingExportKey;
            pendingExportKey = null;
            discard(key);
            error(R.string.export_unavailable, failure);
        }
    }

    @Override protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request != EXPORT_REPORT) return;
        String key = pendingExportKey;
        pendingExportKey = null;
        if (result != RESULT_OK) {
            discard(key);
            message(R.string.export_cancelled);
            updateButtons();
            return;
        }
        try {
            if (data == null || data.getData() == null || key == null) {
                discard(key);
                message(R.string.export_failed);
                updateButtons();
                return;
            }
            android.net.Uri uri = data.getData();
            work(R.string.saving, () -> {
                try { return ReportExport.write(getContentResolver(), uri, files.loadPending(key)); }
                finally { discardPendingQuietly(key); }
            }, exported -> message(exported == ReportExport.Result.VERIFIED
                    ? R.string.exported : R.string.export_unverified));
        } catch (RuntimeException failure) {
            discard(key);
            error(R.string.export_failed, failure);
            updateButtons();
        }
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        state.putString("pending_export_key", pendingExportKey);
        super.onSaveInstanceState(state);
    }

    private void discard(String key) {
        if (key != null && !closed) worker.execute(() -> discardPendingQuietly(key));
    }

    private void discardPendingQuietly(String key) {
        try { files.discardPending(key); }
        catch (IOException | RuntimeException ignored) {
            // Cleanup must not mask an export error or invalidate a verified write.
        }
    }

    private <T> void work(int stage, Callable<T> action, Consumer<T> done) {
        activeJobs++;
        statusView.setText(stage);
        updateButtons();
        lastTask = worker.submit(() -> {
            try {
                T result = action.call();
                main.post(() -> {
                    if (closed) return;
                    activeJobs--;
                    try { done.accept(result); }
                    catch (RuntimeException failure) { error(R.string.operation_failed, failure); }
                    updateButtons();
                });
            } catch (Exception | LinkageError failure) {
                main.post(() -> {
                    if (closed) return;
                    activeJobs--;
                    error(R.string.operation_failed, failure);
                    updateButtons();
                });
            }
        });
    }

    private void updateButtons() {
        boolean idle = activeJobs == 0 && pendingExportKey == null;
        refreshButton.setEnabled(idle);
        // Keep the backup usable even if an OEM picker dies without returning a result.
        copyButton.setEnabled(activeJobs == 0 && report != null);
        exportButton.setEnabled(idle && report != null);
        localButton.setEnabled(activeJobs == 0 && report != null);
    }

    private void error(int resource, Throwable failure) {
        // Do not echo provider paths, identifiers or report content in error messages.
        statusView.setText(getString(R.string.error_detail, getString(resource),
                failure.getClass().getSimpleName()));
    }

    @Override protected void onDestroy() {
        closed = true;
        // In-flight writes can finish safely; callbacks never touch a destroyed Activity.
        worker.shutdown();
        super.onDestroy();
    }

    void awaitWorker() throws Exception {
        if (lastTask != null) lastTask.get(30, TimeUnit.SECONDS);
    }
    String report() { return report; }
    String status() { return statusView.getText().toString(); }
    boolean busy() { return activeJobs > 0; }
    private void message(int resource) {
        statusView.setText(resource);
        try { Toast.makeText(this, resource, Toast.LENGTH_LONG).show(); }
        catch (RuntimeException unavailableToast) { /* The persistent status remains visible. */ }
    }
}
