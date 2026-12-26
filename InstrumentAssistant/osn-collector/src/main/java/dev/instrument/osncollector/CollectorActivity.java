package dev.instrument.osncollector;

import android.Manifest;
import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import java.io.File;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

public final class CollectorActivity extends Activity {
    private static final int EXPORT_ZIP = 51;
    private static final int REQUEST_WRITE = 52;
    private static final int BG = Color.rgb(238, 243, 239);
    private static final int INK = Color.rgb(21, 48, 43);
    private static final int MUTED = Color.rgb(76, 99, 94);
    private static final int ACCENT = Color.rgb(46, 111, 104);

    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final Handler main = new Handler(Looper.getMainLooper());
    private final StringBuilder log = new StringBuilder();
    private CheckBox copyApks;
    private CheckBox extractAssets;
    private Button collectButton;
    private Button exportButton;
    private Button downloadsButton;
    private Button pathButton;
    private TextView statusView;
    private TextView summaryView;
    private TextView logView;
    private ProgressBar progress;
    private CollectionResult result;
    private boolean busy;
    private boolean closed;
    private boolean saveAfterPermission;

    @Override public void onCreate(Bundle saved) {
        super.onCreate(saved);
        setContentView(buildUi());
        append("就绪。应用没有 INTERNET 权限；采集结果只保存在本机。\n");
        if (saved == null && getIntent().getBooleanExtra("auto_collect", false)) {
            copyApks.setChecked(getIntent().getBooleanExtra("copy_apks", false));
            extractAssets.setChecked(getIntent().getBooleanExtra("extract_assets", false));
            main.postDelayed(this::startCollection, 300);
        }
    }

    private View buildUi() {
        ScrollView page = new ScrollView(this);
        page.setFillViewport(true);
        page.setBackgroundColor(BG);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        int outer = dp(28);
        root.setPadding(outer, outer, outer, outer);
        page.addView(root, new ScrollView.LayoutParams(-1, -2));

        TextView title = text(getString(R.string.heading), 30, INK, true);
        root.addView(title);
        TextView subheading = text(getString(R.string.subheading), 16, MUTED, false);
        root.addView(subheading);

        root.addView(card(getString(R.string.safety_notice), Color.rgb(225, 240, 234), INK));
        root.addView(card(getString(R.string.copy_notice), Color.rgb(255, 247, 222), INK));

        copyApks = new CheckBox(this);
        copyApks.setText(R.string.copy_apks);
        copyApks.setTextColor(INK);
        copyApks.setTextSize(17);
        copyApks.setPadding(0, dp(8), 0, dp(8));
        root.addView(copyApks);

        extractAssets = new CheckBox(this);
        extractAssets.setText(R.string.extract_system_assets);
        extractAssets.setTextColor(INK);
        extractAssets.setTextSize(17);
        extractAssets.setPadding(0, dp(4), 0, dp(8));
        root.addView(extractAssets);

        LinearLayout firstRow = row();
        collectButton = button(firstRow, R.string.collect, view -> startCollection());
        exportButton = button(firstRow, R.string.export_zip, view -> exportZip());
        downloadsButton = button(firstRow, R.string.save_downloads, view -> saveToDownloads());
        pathButton = button(firstRow, R.string.open_folder, view -> copyCollectionPath());
        root.addView(firstRow);

        progress = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        progress.setMax(1000);
        progress.setProgress(0);
        root.addView(progress, new LinearLayout.LayoutParams(-1, dp(10)));

        statusView = text(getString(R.string.idle), 18, INK, true);
        statusView.setPadding(0, dp(10), 0, dp(6));
        root.addView(statusView);
        summaryView = text("", 16, MUTED, false);
        summaryView.setTextIsSelectable(true);
        root.addView(summaryView);

        TextView logLabel = text("采集记录", 16, INK, true);
        logLabel.setPadding(0, dp(14), 0, dp(4));
        root.addView(logLabel);
        logView = text("", 15, MUTED, false);
        logView.setTextIsSelectable(true);
        logView.setTypeface(android.graphics.Typeface.MONOSPACE);
        logView.setBackground(rounded(Color.rgb(248, 250, 248), dp(10), Color.rgb(210, 222, 217)));
        logView.setPadding(dp(16), dp(12), dp(16), dp(12));
        root.addView(logView, new LinearLayout.LayoutParams(-1, dp(280)));

        TextView limits = text(getString(R.string.read_only_limits), 15, MUTED, false);
        limits.setPadding(0, dp(16), 0, 0);
        root.addView(limits);
        updateButtons();
        return page;
    }

    private LinearLayout row() {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        return row;
    }

    private Button button(LinearLayout row, int label, View.OnClickListener listener) {
        Button button = new Button(this);
        button.setText(label);
        button.setTextSize(15);
        button.setAllCaps(false);
        button.setTextColor(Color.WHITE);
        button.setBackground(rounded(ACCENT, dp(8), Color.rgb(35, 90, 84)));
        button.setOnClickListener(listener);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, dp(52), 1);
        params.setMargins(dp(4), dp(8), dp(4), dp(8));
        row.addView(button, params);
        return button;
    }

    private TextView card(String value, int background, int textColor) {
        TextView view = text(value, 16, textColor, false);
        view.setLineSpacing(0, 1.15f);
        view.setBackground(rounded(background, dp(10), Color.rgb(199, 216, 209)));
        view.setPadding(dp(18), dp(14), dp(18), dp(14));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.setMargins(0, dp(10), 0, 0);
        view.setLayoutParams(params);
        return view;
    }

    private TextView text(String value, int size, int color, boolean bold) {
        TextView view = new TextView(this);
        view.setText(value);
        view.setTextSize(size);
        view.setTextColor(color);
        if (bold) view.setTypeface(android.graphics.Typeface.DEFAULT_BOLD);
        view.setLineSpacing(0, 1.08f);
        return view;
    }

    private GradientDrawable rounded(int color, int radius, int stroke) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(color);
        drawable.setCornerRadius(radius);
        drawable.setStroke(dp(1), stroke);
        return drawable;
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private void startCollection() {
        if (busy) return;
        boolean copy = copyApks.isChecked();
        boolean assets = extractAssets.isChecked();
        result = null;
        log.setLength(0);
        logView.setText("");
        append("开始盘点：APK " + (copy ? "复制" : "仅清单")
                + "；系统框架/更新包 " + (assets ? "复制" : "仅清单") + "。\n");
        work("正在创建采集目录", () -> new InventoryCollector(getApplicationContext())
                .collect(copy, assets, this::showProgress), completed -> {
            result = completed;
            progress.setProgress(1000);
            statusView.setText("采集和 ZIP 打包完成");
            summaryView.setText(String.format(Locale.CHINA,
                    "应用 %d 个（系统 %d / 用户 %d）\n"
                            + "PackageManager 列出可读 APK 文件 %d 个；实际复制 %d 个；失败 %d 个\n"
                            + "系统快照命令 %d 个；系统文件条目 %d 个；复制系统资产 %d 个\n"
                            + "更新/固件候选 %d 个；实际复制 %d 个（%s）\n"
                            + "可读 APK 原始总大小约 %s\n"
                            + "采集目录：%s\nZIP：%s",
                    completed.packageCount, completed.systemPackageCount, completed.userPackageCount,
                    completed.readableApkCount, completed.copiedApkCount, completed.failedApkCount,
                    completed.systemDumpCommandCount, completed.systemFileCount,
                    completed.copiedSystemAssetCount, completed.updateCandidateCount,
                    completed.copiedUpdatePackageCount,
                    formatBytes(completed.copiedUpdatePackageBytes),
                    formatBytes(completed.readableApkBytes), completed.directory.getAbsolutePath(),
                    completed.zipFile.getAbsolutePath()));
            append("完成。ZIP 已生成，可通过“导出完整 ZIP”选择 U 盘或下载目录。\n");
            Toast.makeText(this, "采集完成，结果已保存在本机", Toast.LENGTH_LONG).show();
        });
    }

    private void showProgress(String stage, int current, int total) {
        if (closed) return;
        main.post(() -> {
            if (closed) return;
            statusView.setText(stage);
            if (total <= 0) {
                progress.setIndeterminate(true);
            } else {
                progress.setIndeterminate(false);
                progress.setProgress(Math.round(current * 1000f / total));
            }
            if (stage.startsWith("分析应用 ")) {
                append(stage + String.format(Locale.US, "  (%d/%d)", current + 1, total));
            } else {
                append(stage);
            }
        });
    }

    private void exportZip() {
        if (result == null || busy) {
            toast("请先完成一次采集");
            return;
        }
        Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT)
                .addCategory(Intent.CATEGORY_OPENABLE)
                .setType("application/zip")
                .putExtra(Intent.EXTRA_TITLE, result.zipFile.getName());
        try {
            startActivityForResult(intent, EXPORT_ZIP);
            statusView.setText(R.string.select_destination);
        } catch (RuntimeException unavailable) {
            fail("系统文件选择器不可用", unavailable);
        }
    }

    @Override protected void onActivityResult(int request, int resultCode, Intent data) {
        super.onActivityResult(request, resultCode, data);
        if (request != EXPORT_ZIP) return;
        if (resultCode != RESULT_OK || data == null || data.getData() == null || result == null) {
            statusView.setText(R.string.export_cancelled);
            return;
        }
        Uri destination = data.getData();
        File source = result.zipFile;
        work("正在写入并校验 ZIP", () -> CollectorExporter.writeToUri(
                getApplicationContext(), destination, source), exported -> {
            statusView.setText(exported == CollectorExporter.Result.VERIFIED
                    ? R.string.exported : R.string.export_unverified);
            append("ZIP 导出：" + exported.name() + "\n");
        });
    }

    private void saveToDownloads() {
        if (result == null || busy) {
            toast("请先完成一次采集");
            return;
        }
        if (checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE)
                != PackageManager.PERMISSION_GRANTED) {
            saveAfterPermission = true;
            requestPermissions(new String[] {
                    Manifest.permission.WRITE_EXTERNAL_STORAGE,
                    Manifest.permission.READ_EXTERNAL_STORAGE
            }, REQUEST_WRITE);
            return;
        }
        saveCurrentToDownloads();
    }

    @Override public void onRequestPermissionsResult(int request, String[] permissions,
            int[] grantResults) {
        super.onRequestPermissionsResult(request, permissions, grantResults);
        if (request != REQUEST_WRITE || !saveAfterPermission) return;
        saveAfterPermission = false;
        if (grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
            saveCurrentToDownloads();
        } else {
            statusView.setText(R.string.download_denied);
            exportZip();
        }
    }

    @SuppressWarnings("deprecation")
    private void saveCurrentToDownloads() {
        if (result == null || busy) return;
        File source = result.zipFile;
        File downloads = new File(Environment.getExternalStoragePublicDirectory(
                Environment.DIRECTORY_DOWNLOADS), "OSN采集器");
        work("正在保存到车机下载目录", () -> CollectorExporter.copyToDirectory(source, downloads),
                saved -> {
            statusView.setText(getString(R.string.saved_downloads, saved.getAbsolutePath()));
            append("下载目录副本已校验：" + saved.getAbsolutePath() + "\n");
            Toast.makeText(this, "ZIP 已保存并校验", Toast.LENGTH_LONG).show();
        });
    }

    private void copyCollectionPath() {
        if (result == null) {
            toast("完成采集后可复制目录路径");
            return;
        }
        ClipboardManager clipboard = getSystemService(ClipboardManager.class);
        if (clipboard != null) {
            clipboard.setPrimaryClip(ClipData.newPlainText("OSN collection",
                    result.directory.getAbsolutePath()));
            toast("采集目录路径已复制");
        } else {
            toast(result.directory.getAbsolutePath());
        }
    }

    private <T> void work(String stage, Callable<T> action, Consumer<T> done) {
        busy = true;
        statusView.setText(stage);
        updateButtons();
        worker.submit(() -> {
            try {
                T value = action.call();
                main.post(() -> {
                    if (closed) return;
                    busy = false;
                    try {
                        done.accept(value);
                    } catch (RuntimeException failure) {
                        fail("处理结果失败", failure);
                    }
                    updateButtons();
                });
            } catch (Exception | LinkageError failure) {
                main.post(() -> {
                    if (closed) return;
                    busy = false;
                    fail("采集或导出失败", failure);
                    updateButtons();
                });
            }
        });
    }

    private void updateButtons() {
        if (collectButton == null) return;
        boolean idle = !busy;
        boolean hasResult = result != null;
        collectButton.setEnabled(idle);
        copyApks.setEnabled(idle);
        extractAssets.setEnabled(idle);
        exportButton.setEnabled(idle && hasResult);
        downloadsButton.setEnabled(idle && hasResult);
        pathButton.setEnabled(!busy && hasResult);
    }

    private void append(String line) {
        if (!line.endsWith("\n")) line += "\n";
        log.append(line);
        if (log.length() > 24000) log.delete(0, log.length() - 20000);
        logView.setText(log);
    }

    private void fail(String prefix, Throwable failure) {
        progress.setIndeterminate(false);
        String detail = prefix + " [" + failure.getClass().getSimpleName() + "]";
        statusView.setText(getString(R.string.operation_failed, detail));
        append(detail);
    }

    private void toast(String value) {
        statusView.setText(value);
        Toast.makeText(this, value, Toast.LENGTH_LONG).show();
    }

    private static String formatBytes(long bytes) {
        if (bytes >= 1024L * 1024L * 1024L) {
            return String.format(Locale.CHINA, "%.2f GB", bytes / (1024d * 1024d * 1024d));
        }
        return String.format(Locale.CHINA, "%.1f MB", bytes / (1024d * 1024d));
    }

    @Override protected void onDestroy() {
        closed = true;
        worker.shutdown();
        super.onDestroy();
    }

    CollectionResult collectionResultForTest() {
        return result;
    }

    boolean busyForTest() {
        return busy;
    }
}
