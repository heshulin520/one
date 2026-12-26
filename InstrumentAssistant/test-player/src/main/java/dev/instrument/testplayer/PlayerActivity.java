package dev.instrument.testplayer;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

public final class PlayerActivity extends Activity {
    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(24, 24, 24, 24);
        TextView title = new TextView(this);
        title.setText(R.string.description);
        title.setTextSize(20);
        root.addView(title);
        add(root, R.string.previous, "next");
        add(root, R.string.play_pause, "toggle");
        add(root, R.string.next, "next");
        add(root, R.string.stop, "stop");
        Button dashboard = new Button(this);
        dashboard.setText(R.string.dashboard);
        dashboard.setOnClickListener(v -> {
            Intent intent = new Intent().setClassName("dev.instrument.embracestudy",
                    "dev.instrument.embracestudy.StudyActivity").putExtra("connect_test_player", true);
            try { startActivity(intent); } catch (android.content.ActivityNotFoundException ignored) { }
        });
        root.addView(dashboard);
        setContentView(root);
        if (state == null) startForegroundService(new Intent(this, PlayerService.class).setAction("play"));
    }

    private void add(LinearLayout root, int text, String action) {
        Button button = new Button(this);
        button.setText(text);
        button.setOnClickListener(v -> startForegroundService(new Intent(this, PlayerService.class).setAction(action)));
        root.addView(button);
    }
}
