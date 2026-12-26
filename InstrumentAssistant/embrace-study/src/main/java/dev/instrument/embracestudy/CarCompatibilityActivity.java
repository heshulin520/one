package dev.instrument.embracestudy;

import android.app.Activity;
import android.graphics.Color;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class CarCompatibilityActivity extends Activity {
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final Handler main = new Handler(Looper.getMainLooper());
    private TextView details;
    private Button refresh;
    private volatile boolean destroyed;
    private volatile boolean loaded;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(0xff080a0c);
        int padding = Math.round(16 * getResources().getDisplayMetrics().density);
        root.setPadding(padding, padding, padding, padding);
        TextView heading = new TextView(this);
        heading.setText(R.string.car_info_heading);
        heading.setTextSize(20);
        heading.setTextColor(Color.WHITE);
        root.addView(heading);
        details = new TextView(this);
        details.setTextSize(14);
        details.setTextColor(Color.LTGRAY);
        details.setTextIsSelectable(true);
        // Recollect on recreation instead of putting a device report into saved UI state.
        details.setSaveEnabled(false);
        details.setPadding(0, padding, 0, padding);
        ScrollView scroll = new ScrollView(this);
        scroll.addView(details);
        root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        Button data = new Button(this);
        data.setText(R.string.data_entry);
        data.setOnClickListener(v -> startActivity(new Intent(this, DataConnectionActivity.class)));
        root.addView(data, new LinearLayout.LayoutParams(-1, -2));
        LinearLayout buttons = new LinearLayout(this);
        refresh = new Button(this);
        refresh.setText(R.string.car_info_refresh);
        refresh.setOnClickListener(v -> reload());
        buttons.addView(refresh, new LinearLayout.LayoutParams(0, -2, 1));
        Button projection = new Button(this);
        projection.setText(R.string.projection_entry);
        projection.setOnClickListener(v -> startActivity(new Intent(this, ParkedProjectionActivity.class)));
        buttons.addView(projection, new LinearLayout.LayoutParams(0, -2, 1));
        Button back = new Button(this);
        back.setText(R.string.car_info_back);
        back.setOnClickListener(v -> finish());
        buttons.addView(back, new LinearLayout.LayoutParams(0, -2, 1));
        root.addView(buttons);
        setContentView(root);
        reload();
    }

    void reload() {
        if (destroyed || !refresh.isEnabled()) return;
        loaded = false;
        refresh.setEnabled(false);
        details.setText(R.string.car_info_loading);
        worker.execute(() -> {
            String text;
            try {
                text = CarCompatibility.format(getApplicationContext(), CarCompatibility.collect(getApplicationContext()));
            } catch (Exception | LinkageError failure) {
                text = getString(R.string.car_info_error);
            }
            if (destroyed) return;
            String result = text;
            main.post(() -> {
                if (destroyed || isFinishing()) return;
                details.setText(result);
                refresh.setEnabled(true);
                loaded = true;
            });
        });
    }

    boolean isLoaded() { return loaded; }
    String reportText() { return details.getText().toString(); }

    @Override protected void onDestroy() {
        destroyed = true;
        worker.shutdownNow();
        main.removeCallbacksAndMessages(null);
        super.onDestroy();
    }
}
