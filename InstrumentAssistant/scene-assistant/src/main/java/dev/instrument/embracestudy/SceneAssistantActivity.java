package dev.instrument.embracestudy;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.media.MediaMetadata;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.TextUtils;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.TextureView;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.json.JSONArray;

/** Unified instrument controls. Rules never call the physical projection adapter. */
public final class SceneAssistantActivity extends Activity {
    static final int REQUEST_WALLPAPER = 2207;
    static final int REQUEST_VIDEO = 2208;
    /** `am start` with this extra jumps straight to the screen-2 projection page. */
    public static final String EXTRA_AUTO_DIRECT =
            "dev.instrument.embracestudy.extra.AUTO_DIRECT";
    /** Together with AUTO_DIRECT: skip the parked dialog because the caller asserts it. */
    public static final String EXTRA_AUTO_CONFIRM =
            "dev.instrument.embracestudy.extra.AUTO_CONFIRM";

    private final Handler main = new Handler(Looper.getMainLooper());
    private final SceneRuleEngine engine = new SceneRuleEngine();
    private final List<SceneRule> rules = new ArrayList<>();
    private StudyView preview;
    private LinearLayout content;
    private TextView mediaStatus, taskStatus;
    private WrapRowLayout themeNotice;
    private final Button[] tabButtons = new Button[3];
    private MediaHub music;
    private boolean resumed, useMusic = true;
    private int tab;
    private Bitmap fixture;
    private SharedPreferences preferences;
    private AlertDialog editor;
    private AssistantWallpaper wallpaper;
    private WallpaperDrawable wallpaperDrawable;
    private GestureDetector wallpaperDetector;
    private VideoWallpaper videoWallpaper;
    private TextView wallpaperEvidence;
    private TextureView videoView;
    private android.widget.FrameLayout shell;
    private float swipeStartX, swipeStartY;
    private final Runnable idleDisconnect = () -> {
        if (resumed) return;
        if (music != null) music.disconnect();
    };
    private final Runnable clock = new Runnable() {
        @Override public void run() {
            if (!resumed || !engine.active()) return;
            for (SceneRule.Action action : engine.tick(SystemClock.uptimeMillis())) {
                apply(action);
                taskMessage(getString(R.string.scene_applied, SceneRule.actionTitle(action)));
            }
            main.postDelayed(this, 100);
        }
    };

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        DimActivationBridge.prewarm(this);
        preferences = getSharedPreferences("local_scene_rules_v1", MODE_PRIVATE);
        loadRules();
        engine.replace(rules);
        // Headless entry for scripted/offline use: `am start` on this exported launcher with
        // AUTO_DIRECT=true lands straight on the screen-2 projection page. Tapping the button in
        // this app kept missing on the real head unit because the page is a long scroll view, and
        // every miss looked like "the projection never started". The parked confirmation dialog
        // is still mandatory, so this does not weaken the safety precondition.
        if (getIntent().getBooleanExtra(EXTRA_AUTO_DIRECT, false)) {
            stopRules();
            // The channel itself is decided on the projection page (default: the XiaoBa DIM
            // activation chain, the only path that reaches the physical cluster). AUTO_DIRECT only
            // skips the scrolling page, it does not pin a channel: pinning classic direct here is
            // what made a cold start submit a window that never appeared.
            Intent parked = new Intent(this, ParkedProjectionActivity.class);
            // ParkedProjectionActivity is deliberately not exported, so a scripted run cannot start
            // it directly: `am start` on it is rejected with "not exported from uid". This launcher
            // is the exported door, so the channel-matrix flags are forwarded here. Exporting the
            // projection page itself would let any app on the head unit start a projection.
            if (getIntent().getBooleanExtra(ProjectionExperiment.EXTRA_EXPERIMENT, false)) {
                // No TARGET_DISPLAY on purpose: that arms the parked confirmation dialog, which
                // would sit in front of the matrix while the first stage samples a window that
                // never started.
                parked.putExtra(ProjectionExperiment.EXTRA_EXPERIMENT, true)
                        .putExtra(ProjectionExperiment.EXTRA_STAGE_MS,
                                getIntent().getIntExtra(ProjectionExperiment.EXTRA_STAGE_MS,
                                        ProjectionExperiment.DEFAULT_STAGE_MS));
            } else {
                parked.putExtra(ParkedProjectionActivity.EXTRA_TARGET_DISPLAY, 2)
                        .putExtra(ParkedProjectionActivity.EXTRA_AUTO_CONFIRM,
                                getIntent().getBooleanExtra(EXTRA_AUTO_CONFIRM, false))
                        // Same door for the cover/lyric switch: the projection page itself is not
                        // exported, so a scripted verification has to arrive through this launcher.
                        .putExtra(ParkedProjectionActivity.EXTRA_LYRICS_TOGGLE,
                                getIntent().getBooleanExtra(
                                        ParkedProjectionActivity.EXTRA_LYRICS_TOGGLE, false));
                // One-shot channel override, e.g. classic on a host without the ECARX DIM classes.
                String activationMode = getIntent()
                        .getStringExtra(ParkedProjectionActivity.EXTRA_ACTIVATION_MODE);
                if (activationMode != null) {
                    parked.putExtra(ParkedProjectionActivity.EXTRA_ACTIVATION_MODE, activationMode);
                }
            }
            startActivity(parked);
            finish();
            return;
        }
        shell = new android.widget.FrameLayout(this);
        videoView = new TextureView(this);
        shell.addView(videoView, new android.widget.FrameLayout.LayoutParams(-1, -1));
        LinearLayout root = column();
        root.setBackgroundColor(0xff000000);
        shell.addView(root, new android.widget.FrameLayout.LayoutParams(-1, -1));
        setupVideoWallpaper();
        setupWallpaper(root);
        // v0.6.141: trim vertical padding/margins across the control deck so the elastic
        // weight=1 instrument preview keeps more of the panel height. Horizontal rhythm
        // (12dp row inset / 10dp chip gutter / 14dp page inset) is unchanged.
        root.setPadding(dp(14), dp(4), dp(14), dp(4));
        root.addView(text(R.string.scene_title, 22));
        root.addView(text(R.string.scene_notice, 11));
        // v0.6.140: preview switches and the one-tap projection share one horizontal card. The
        // left group keeps cover/lyrics reachable from every tab; the right group keeps the
        // single projection entry plus its integration hint. The dead "加载演练素材" chip stays
        // deleted (SimulatorGate only allowed a stock AVD, so it was disabled on head unit/BlueStacks).
        LinearLayout quickCard = card(root, R.string.scene_group_preview_projection);
        LinearLayout quickRow = row();
        LinearLayout previewGroup = row();
        previewGroup.setLayoutParams(new LinearLayout.LayoutParams(0, -2, 1.15f));
        Button cover = button(previewGroup, R.string.scene_cover, R.id.scene_cover,
                () -> manualTheme(false));
        setPrimary(cover);
        button(previewGroup, R.string.scene_lyrics, R.id.scene_lyrics, () -> manualTheme(true));
        quickRow.addView(previewGroup);

        LinearLayout projectionGroup = row();
        // v0.6.143: three channels now — give the right group more weight so its three chips
        // stay tappable next to the two preview chips on the left.
        LinearLayout.LayoutParams projectionGroupParams =
                new LinearLayout.LayoutParams(0, -2, 1.5f);
        projectionGroupParams.setMargins(dp(8), 0, 0, 0);
        projectionGroup.setLayoutParams(projectionGroupParams);
        // v0.6.143: the driver wants all three projection channels as independent home buttons
        // (classic direct / Xiaoba DIM full / Xiaoba DIM light). All open the same
        // OneTapProjectionActivity with a mode extra; the page still asks for parked
        // confirmation, hosts diagnosis and can stop. Equal-weight chips, no config submenu.
        Button direct = button(projectionGroup, R.string.scene_home_direct_projection,
                R.id.scene_home_direct_projection, () ->
                        launchProjection(OneTapProjectionActivity.MODE_DIRECT));
        setPrimary(direct);
        Button parked = button(projectionGroup, R.string.scene_home_projection,
                R.id.scene_home_projection, () ->
                        launchProjection(OneTapProjectionActivity.MODE_XIAOBA_DIM));
        setPrimary(parked);
        Button light = button(projectionGroup, R.string.scene_home_light_projection,
                R.id.scene_home_light_projection, () ->
                        launchProjection(OneTapProjectionActivity.MODE_LIGHT));
        setPrimary(light);
        quickRow.addView(projectionGroup);
        quickCard.addView(fill(quickRow));

        LinearLayout sectionCard = card(root, R.string.scene_group_sections);
        LinearLayout tabs = row();
        tabButtons[0] = button(tabs, R.string.scene_theme, R.id.scene_tab_theme, () -> show(0));
        tabButtons[1] = button(tabs, R.string.scene_tasks, R.id.scene_tab_tasks, () -> show(1));
        tabButtons[2] = button(tabs, R.string.scene_link, R.id.scene_tab_link, () -> show(2));
        sectionCard.addView(fill(tabs));
        content = column();
        root.addView(content, new LinearLayout.LayoutParams(-1, 0, 1));
        try {
            preview = new StudyView(this);
            preview.setId(R.id.scene_preview);
            preview.setParkedPreview();
            preview.setParkedFit(true);
            preview.setLyrics(preferences.getBoolean("lyrics", false));
            // This page is a parked rehearsal preview with no live navigation source, so the
            // capsule runs the labelled local demo cycle (red -> green -> yellow) instead of
            // sitting on the grey no-data "--" placeholder forever. It is never used by the
            // parked DIM projection, which keeps only source-reported phases.
            preview.setTrafficCountdown(TrafficLightCountdown.waiting()
                    .next(SystemClock.uptimeMillis()));
            preview.setWeather(WeatherBridge.cached(this));
        } catch (java.io.IOException failure) {
            root.addView(text(R.string.scene_waiting, 16));
            setContentView(shell);
            return;
        }
        music = new MediaHub(this, (frame, message) -> {
            if (!resumed || !useMusic) return;
            preview.setParkedMedia(frame);
            if (mediaStatus != null) mediaStatus.setText(frame == null ? message
                    : frame.sourceName().isEmpty()
                            ? getString(R.string.scene_music_status, frame.title)
                            : getString(R.string.scene_music_status_source, frame.title,
                                    frame.sourceName()));
        });
        setContentView(shell);
        show(0);
    }

    /** Both projection channels share one page; the mode extra decides the activation path. */
    private void launchProjection(String mode) {
        stopRules();
        startActivity(new Intent(this, OneTapProjectionActivity.class)
                .putExtra(OneTapProjectionActivity.EXTRA_PROJECTION_MODE, mode));
    }

    private int dp(int value) { return Math.round(value * getResources().getDisplayMetrics().density); }
    private LinearLayout column() {
        LinearLayout layout = new LinearLayout(this); layout.setOrientation(LinearLayout.VERTICAL); return layout;
    }
    private LinearLayout row() { return new LinearLayout(this); }
    private TextView text(int resource, int size) {
        TextView view = new TextView(this); view.setText(resource); style(view, size); return view;
    }
    private void style(TextView view, int size) {
        view.setTextSize(size); view.setTextColor(0xffcccccc);
        // Compact captions: vertical padding is the main consumer of deck height. Keeping
        // it at 2dp (instead of 4dp) shrinks every description line without shrinking type.
        view.setPadding(dp(4), dp(2), dp(4), dp(2));
    }

    /**
     * AAOS-style action chip: one line, dark grey surface with a single blue accent for
     * focus/press. Chips share the row with equal weight so the whole card width is used —
     * a fixed 176dp chip left most of a wide cluster card empty. The platform minimum keeps
     * narrow panels usable; wide panels simply get wider chips, never dead side gutters.
     */
    private Button button(LinearLayout parent, int label, int id, Runnable action) {
        Button button = new Button(this);
        button.setText(label); if (id != 0) button.setId(id);
        button.setAllCaps(false);
        button.setSingleLine(true);
        button.setEllipsize(TextUtils.TruncateAt.END);
        button.setTextSize(12);
        button.setMinHeight(0);
        button.setMinimumHeight(0);
        button.setMinWidth(dp(120));
        // v0.6.141: trim the chip's vertical padding/height so stacked control cards give the
        // elastic preview more room. 40dp stays comfortably tappable; horizontal metrics and
        // the 12sp label are untouched.
        button.setPadding(dp(8), dp(4), dp(8), dp(4));
        button.setTextColor(actionTextColors(false));
        button.setBackground(actionBackground(false));
        button.setOnClickListener(v -> action.run());
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, dp(40), 1f);
        // Wider gutters shrink each chip's width share without giving up the equal-weight row.
        params.setMargins(dp(10), dp(1), dp(10), dp(1));
        parent.addView(button, params);
        return button;
    }

    /** Filled chip for the one preferred action in a group; peers stay outlined. */
    private void setPrimary(Button button) {
        button.setBackground(actionBackground(true));
        button.setTextColor(actionTextColors(true));
    }

    /** Selected tab uses the same filled treatment, so the active section reads at a glance. */
    private void setTabSelected(int index) {
        for (int i = 0; i < tabButtons.length; i++) {
            Button tab = tabButtons[i];
            if (tab == null) continue;
            if (i == index) setPrimary(tab);
            else {
                tab.setBackground(actionBackground(false));
                tab.setTextColor(actionTextColors(false));
            }
        }
    }

    private LinearLayout card(LinearLayout parent, int titleLabel) {
        LinearLayout card = column();
        GradientDrawable surface = new GradientDrawable();
        surface.setCornerRadius(dp(10));
        // Solid near-black card: a clean neutral base keeps busy wallpaper hues from bleeding
        // through, so the blue accent chips and text stay the only sources of colour.
        surface.setColor(0xff0a0a0a);
        surface.setStroke(dp(1), 0xff303030);
        card.setBackground(surface);
        // v0.6.141: thinner card chrome — 2dp top/bottom padding and 2dp inter-card gap reclaim
        // vertical space for the preview. Horizontals, corner radius and pure-black surface stay.
        card.setPadding(dp(8), dp(2), dp(8), dp(2));
        TextView title = new TextView(this);
        title.setText(titleLabel);
        title.setTextSize(11);
        title.setTextColor(0xffd6d6d6);
        title.setPadding(dp(2), 0, 0, 0);
        card.addView(title);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.setMargins(0, 0, 0, dp(2));
        parent.addView(card, params);
        return card;
    }

    /** Chips share the card width; a modest inset trims their width share without dead gutters. */
    private LinearLayout fill(LinearLayout chips) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.setMargins(dp(12), 0, dp(12), 0);
        chips.setLayoutParams(params);
        return chips;
    }

    private void note(LinearLayout parent, int label) {
        TextView line = text(label, 11);
        line.setTextColor(0xff9a9a9a);
        parent.addView(line);
    }

    /** Dot separator between the single-line notice segments. */
    private TextView separator() {
        TextView dot = new TextView(this);
        dot.setText("·");
        style(dot, 11);
        dot.setTextColor(0xff9a9a9a);
        dot.setSingleLine(true);
        return dot;
    }

    /** Separator glued to the following segment so it never sits alone at a line's end. */
    private TextView joinedSeparator() {
        TextView dot = separator();
        WrapRowLayout.LayoutParams params =
                new WrapRowLayout.LayoutParams(-2, -2);
        params.joinNext = true;
        dot.setLayoutParams(params);
        return dot;
    }

    private static int[][] buttonStates() {
        return new int[][] {
                {android.R.attr.state_pressed},
                {android.R.attr.state_focused},
                {-android.R.attr.state_enabled},
                {}
        };
    }

    /** Brushed-metal frame + frosted-glass body, with the same four-state colour logic. */
    private MetalGlassDrawable actionBackground(boolean primary) {
        return new MetalGlassDrawable(primary, getResources().getDisplayMetrics().density);
    }

    private static ColorStateList actionTextColors(boolean primary) {
        return new ColorStateList(buttonStates(), primary
                ? new int[] {0xffffffff, 0xfff0f0f0, 0xff808080, 0xffffffff}
                : new int[] {0xffffffff, 0xfff0f0f0, 0xff707070, 0xffd6d6d6});
    }

    private LinearLayout scrolledBody() {
        ScrollView scroll = new ScrollView(this);
        LinearLayout body = column();
        scroll.addView(body);
        content.addView(scroll, new LinearLayout.LayoutParams(-1, -1));
        return body;
    }
    private Spinner spinner(LinearLayout body, int entries) {
        Spinner spinner = new Spinner(this);
        ArrayAdapter<CharSequence> adapter = ArrayAdapter.createFromResource(this, entries,
                android.R.layout.simple_spinner_item);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        spinner.setAdapter(adapter); body.addView(spinner); return spinner;
    }
    private EditText edit(LinearLayout body, int label, String value, boolean number) {
        body.addView(text(label, 14));
        EditText field = new EditText(this);
        field.setTextColor(Color.WHITE); field.setText(value); field.setSingleLine();
        field.setInputType(number ? android.text.InputType.TYPE_CLASS_NUMBER
                : android.text.InputType.TYPE_CLASS_TEXT);
        field.setFilters(new android.text.InputFilter[] { new android.text.InputFilter.LengthFilter(number ? 5 : 80) });
        body.addView(field); return field;
    }

    void show(int selected) {
        if (preview == null) return;
        if (preview.getParent() instanceof android.view.ViewGroup)
            ((android.view.ViewGroup) preview.getParent()).removeView(preview);
        tab = selected; content.removeAllViews(); taskStatus = null; mediaStatus = null;
        setTabSelected(selected);
        if (selected == 0) showTheme();
        else if (selected == 1) showTasks();
        else showLink();
    }
    private void showTheme() {
        // Description, live media status and the traffic note flow left-to-right and wrap onto
        // a second line when they do not fit — no sideways scrolling, no truncated words. The
        // old three permanently-stacked lines ate ~140px; WrapRowLayout only takes the rows it
        // needs. mediaStatus stays a single TextView so every live update point is untouched.
        WrapRowLayout notice = new WrapRowLayout(this);
        themeNotice = notice;
        TextView description = text(R.string.scene_theme_description, 11);
        themeNotice.addView(description);
        mediaStatus = text(R.string.scene_waiting, 11);
        if (fixture != null) mediaStatus.setText(R.string.scene_simulation);
        else if (useMusic && preview.mediaFrame() != null)
            mediaStatus.setText(getString(R.string.scene_music_status, preview.mediaFrame().title));
        themeNotice.addView(joinedSeparator());
        themeNotice.addView(mediaStatus);
        TextView trafficNote = text(R.string.scene_traffic_demo_note, 11);
        themeNotice.addView(joinedSeparator());
        themeNotice.addView(trafficNote);
        content.addView(notice, new LinearLayout.LayoutParams(-1, -2));
        content.addView(preview, new LinearLayout.LayoutParams(-1, 0, 1));

        // v0.6.194: media recognition and permission requests are fixed background behaviour
        // (auto-started on projection / resume), so no separate "媒体连接" or "权限" buttons.
        // The live mediaStatus line above still reports the current player / access state.
    }

    private void manualTheme(boolean lyrics) {
        stopRules();
        preview.setVisibility(View.VISIBLE);
        preview.setLyrics(lyrics);
        preferences.edit().putBoolean("lyrics", lyrics).apply();
    }
    private void showTasks() {
        LinearLayout body = scrolledBody();
        body.addView(text(R.string.scene_tasks_description, 11));
        if (!SimulatorGate.allowed()) body.addView(text(R.string.scene_device_blocked, 15));
        taskStatus = text(R.string.scene_disarmed, 14); body.addView(taskStatus);
        LinearLayout ruleCard = card(body, R.string.scene_group_rules);
        LinearLayout controls = row();
        Button add = button(controls, R.string.scene_add, R.id.scene_add, this::openEditor);
        setPrimary(add);
        Button arm = button(controls, R.string.scene_arm, R.id.scene_arm, this::armRules);
        arm.setEnabled(SimulatorGate.allowed());
        ruleCard.addView(fill(controls));
        LinearLayout stopRow = row();
        button(stopRow, R.string.scene_stop, R.id.scene_stop, this::stopRules);
        button(stopRow, R.string.scene_trip, 0, () -> {
            engine.resetTrip(); taskMessage(getString(R.string.scene_reset));
        });
        ruleCard.addView(fill(stopRow));
        TextView count = text(R.string.scene_no_rules, 14);
        if (!rules.isEmpty()) count.setText(getString(R.string.scene_rules_count, rules.size(),
                engine.active() ? getString(R.string.scene_armed) : getString(R.string.scene_disarmed)));
        body.addView(count);
        for (SceneRule rule : rules) {
            LinearLayout item = row();
            TextView description = new TextView(this);
            style(description, 14); description.setText(rule.description());
            item.addView(description, new LinearLayout.LayoutParams(0, -2, 4));
            button(item, R.string.scene_delete, 0, () -> {
                rules.remove(rule); persistRules(); engine.replace(rules); show(1);
            });
            body.addView(item);
        }
        // v0.6.136: the "注入演练事件" card was removed. It was gated off on every real head unit
        // and on the emulator, so it was a dead control that only consumed space. The rule engine
        // itself still accepts injected events through its API for in-process tests.
    }
    private void openEditor() {
        stopRules();
        if (rules.size() >= SceneRuleEngine.MAX_RULES) { taskMessage(getString(R.string.scene_limit)); return; }
        LinearLayout form = column();
        Spinner trigger = spinner(form, R.array.scene_triggers);
        Spinner action = spinner(form, R.array.scene_actions);
        EditText threshold = edit(form, R.string.scene_threshold, "15", true);
        form.addView(text(R.string.scene_gear_label, 14));
        Spinner gear = spinner(form, R.array.scene_gears); gear.setSelection(3);
        EditText extra = edit(form, R.string.scene_filter, "", false);
        EditText delay = edit(form, R.string.scene_delay, "0", true);
        CheckBox once = new CheckBox(this); once.setText(R.string.scene_once);
        once.setTextColor(Color.LTGRAY); once.setChecked(true); form.addView(once);
        TextView error = new TextView(this); style(error, 13); form.addView(error);
        ScrollView scroll = new ScrollView(this); scroll.addView(form);
        editor = new AlertDialog.Builder(this).setTitle(R.string.scene_add).setView(scroll)
                .setNegativeButton(R.string.scene_cancel, null).setPositiveButton(R.string.scene_save, null).create();
        editor.show();
        editor.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            try {
                SceneRule rule = new SceneRule(UUID.randomUUID().toString(),
                        SceneRule.Trigger.values()[trigger.getSelectedItemPosition()],
                        Integer.parseInt(threshold.getText().toString()), gear.getSelectedItem().toString(),
                        extra.getText().toString(), Integer.parseInt(delay.getText().toString()),
                        once.isChecked(), SceneRule.Action.values()[action.getSelectedItemPosition()]);
                rules.add(rule); persistRules(); engine.replace(rules); editor.dismiss(); show(1);
            } catch (IllegalArgumentException bad) { error.setText(R.string.scene_invalid); }
        });
    }
    private void showLink() {
        LinearLayout body = scrolledBody();
        body.addView(text(R.string.scene_link_description, 11));
        // Projection and diagnostic entries are now only on the home command deck. Keeping a
        // second copy here made the long scroll page ambiguous and wasted vertical space.
        note(body, R.string.scene_link_dedupe_notice);
        // v0.6.168: 领航 is a separate closed-source app; this card only manages the one-entry
        // linkage (auto-start with projection) and opens its WeChat-login page. Its traffic-light
        // data is never read or repainted here.
        LinearLayout pilotCard = card(body, R.string.scene_group_pilot);
        TextView pilotStatus = text(R.string.scene_pilot_absent, 11);
        pilotStatus.setId(R.id.scene_pilot_status);
        pilotCard.addView(pilotStatus);
        LinearLayout pilotRow = row();
        button(pilotRow, R.string.scene_pilot_open, R.id.scene_pilot_open, () -> {
            if (!PilotLink.open(this)) {
                Toast.makeText(this, R.string.scene_pilot_open_failed, Toast.LENGTH_SHORT).show();
            }
            refreshPilot(pilotStatus, null);
        });
        Button pilotAuto = button(pilotRow, R.string.scene_pilot_auto_on,
                R.id.scene_pilot_auto, () -> { });
        pilotAuto.setOnClickListener(v -> {
            PilotLink.setAutoStartEnabled(this, !PilotLink.autoStartEnabled(this));
            refreshPilot(pilotStatus, pilotAuto);
        });
        pilotCard.addView(fill(pilotRow));
        note(pilotCard, R.string.scene_pilot_note);
        refreshPilot(pilotStatus, pilotAuto);
        if ("dev.instrument.embracestudy".equals(getPackageName())) {
            LinearLayout toolCard = card(body, R.string.scene_group_tools);
            LinearLayout tools = row();
            button(tools, R.string.car_info, R.id.scene_car_info, () -> {
                stopRules(); startActivity(new Intent(this, CarCompatibilityActivity.class));
            });
            // v0.6.136: the "模拟器单屏 / 双屏演示" button was removed — the gate rejects every
            // real head unit, so the entry never produced a cluster image.
            toolCard.addView(fill(tools));
        }
        // Main-UI wallpaper controls only; never applied to the instrument projection.
        body.addView(text(R.string.scene_wallpaper_hint, 11));
        LinearLayout localCard = card(body, R.string.scene_group_wallpaper_local);
        LinearLayout gallery = row();
        button(gallery, R.string.scene_wallpaper_next, R.id.scene_wallpaper_next, this::nextWallpaper);
        button(gallery, R.string.scene_wallpaper_pick, R.id.scene_wallpaper_pick, this::pickWallpaper);
        button(gallery, R.string.scene_wallpaper_restore, R.id.scene_wallpaper_restore, this::restoreWallpaper);
        localCard.addView(fill(gallery));
        LinearLayout videoControls = row();
        button(videoControls, R.string.scene_wallpaper_pick_video,
                R.id.scene_wallpaper_pick_video, this::pickVideoWallpaper);
        button(videoControls, R.string.scene_wallpaper_stop_video,
                R.id.scene_wallpaper_stop_video, this::stopVideoWallpaper);
        localCard.addView(fill(videoControls));

        LinearLayout systemCard = card(body, R.string.scene_group_wallpaper_system);
        LinearLayout systemRow = row();
        Button apply = button(systemRow, R.string.scene_wallpaper_apply_system,
                R.id.scene_wallpaper_apply_system, this::applySystemWallpaper);
        setPrimary(apply);
        systemCard.addView(fill(systemRow));
        note(systemCard, R.string.scene_wallpaper_system_hint);
        if (wallpaper != null) {
            wallpaperEvidence = new TextView(this);
            style(wallpaperEvidence, 12);
            wallpaperEvidence.setText(wallpaperEvidenceLine());
            systemCard.addView(wallpaperEvidence);
        }
    }

    /** Refreshes the 领航 linkage card: install state/version and the auto-start toggle label. */
    private void refreshPilot(TextView status, Button auto) {
        if (status != null) {
            status.setText(PilotLink.installed(this)
                    ? getString(R.string.scene_pilot_installed, PilotLink.versionName(this))
                    : getString(R.string.scene_pilot_absent));
        }
        if (auto != null) {
            auto.setText(PilotLink.autoStartEnabled(this)
                    ? R.string.scene_pilot_auto_on : R.string.scene_pilot_auto_off);
        }
    }
    // ---- Main-UI wallpaper (local only; never applied to the instrument projection) ----

    /** Decodes a bundled wallpaper with a 2x subsample so the gallery stays light on the HU. */
    private static Bitmap decodeWallpaper(InputStream input) {
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inSampleSize = 2;
        return BitmapFactory.decodeStream(input, null, options);
    }

    // ---- Local MP4 video wallpaper (main UI only; never applied to instrument projection) ----

    private void setupVideoWallpaper() {
        VideoWallpaper.Player player = new MediaPlayerVideoPlayer();
        VideoWallpaper.Content resolver = uri -> getContentResolver().openInputStream(uri);
        videoWallpaper = new VideoWallpaper(this, player, resolver);
        if (videoView != null) {
            videoView.setSurfaceTextureListener(new TextureView.SurfaceTextureListener() {
                @Override public void onSurfaceTextureAvailable(android.graphics.SurfaceTexture st, int w, int h) {
                    startVideoIfReady();
                }
                @Override public void onSurfaceTextureSizeChanged(android.graphics.SurfaceTexture st, int w, int h) { }
                @Override public boolean onSurfaceTextureDestroyed(android.graphics.SurfaceTexture st) {
                    if (videoWallpaper != null) videoWallpaper.stop();
                    return true;
                }
                @Override public void onSurfaceTextureUpdated(android.graphics.SurfaceTexture st) { }
            });
        }
    }

    /** Starts playback if a private clip exists and the surface is ready; keeps still wallpaper on failure. */
    private void startVideoIfReady() {
        if (videoWallpaper == null || videoView == null || !videoWallpaper.hasClip()) return;
        if (!videoView.isAvailable()) return;
        boolean ok = videoWallpaper.start(videoView.getSurfaceTexture() == null ? null
                : new android.view.Surface(videoView.getSurfaceTexture()));
        setVideoVisible(ok);
        if (!ok) Toast.makeText(this, R.string.scene_wallpaper_video_failed, Toast.LENGTH_SHORT).show();
    }

    private void setVideoVisible(boolean visible) {
        if (videoView == null || wallpaperDrawable == null || shell == null) return;
        View contentLayer = shell.getChildAt(1);
        if (visible) {
            videoView.setVisibility(View.VISIBLE);
            // Opaque scrim keeps the backdrop pure black even while a video clip is loaded.
            contentLayer.setBackgroundColor(0xff000000);
        } else {
            videoView.setVisibility(View.GONE);
            // Restore the static wallpaper drawable (setBackgroundColor would null it out).
            contentLayer.setBackground(wallpaperDrawable);
        }
    }

    private void pickVideoWallpaper() {
        if (videoWallpaper == null) return;
        try {
            Intent pick = new Intent(Intent.ACTION_GET_CONTENT);
            pick.setType("video/mp4");
            pick.addCategory(Intent.CATEGORY_OPENABLE);
            startActivityForResult(Intent.createChooser(pick,
                    getString(R.string.scene_wallpaper_pick_video)), REQUEST_VIDEO);
        } catch (Exception unavailable) {
            Toast.makeText(this, R.string.scene_wallpaper_no_video_picker, Toast.LENGTH_SHORT).show();
        }
    }

    private void stopVideoWallpaper() {
        if (videoWallpaper == null) return;
        boolean removed = videoWallpaper.removeClip();
        setVideoVisible(false);
        show(tab);
        Toast.makeText(this, removed ? R.string.scene_wallpaper_video_stopped
                : R.string.scene_wallpaper_restore_failed, Toast.LENGTH_SHORT).show();
    }

    private void setupWallpaper(LinearLayout root) {
        AssistantWallpaper.Source source = new AssistantWallpaper.Source() {
            @Override public Bitmap bundled() {
                try (InputStream input = getAssets().open("wallpaper-oia.jpg")) {
                    return BitmapFactory.decodeStream(input);
                } catch (Exception unavailable) {
                    return null;
                }
            }
            @Override public List<Bitmap> bundledGallery() {
                // Bundled artwork extracted from the local launcher APK, plus the licensed photo.
                // Personal, offline test build only; never applied to instrument projection.
                List<Bitmap> gallery = new ArrayList<>();
                String[] names = null;
                try { names = getAssets().list("dash-wallpapers"); } catch (Exception ignored) { }
                if (names != null) {
                    java.util.Arrays.sort(names);
                    for (String name : names) {
                        try (InputStream input = getAssets().open("dash-wallpapers/" + name)) {
                            Bitmap decoded = decodeWallpaper(input);
                            if (decoded != null) gallery.add(decoded);
                        } catch (Exception unreadable) { }
                    }
                }
                Bitmap licensed = bundled();
                if (licensed != null) gallery.add(licensed);
                return gallery;
            }
            @Override public Bitmap stored() {
                java.io.File file = new java.io.File(getFilesDir(), AssistantWallpaper.PRIVATE_FILE);
                return file.exists() ? BitmapFactory.decodeFile(file.getAbsolutePath()) : null;
            }
        };
        wallpaper = new AssistantWallpaper(this, source);
        // Opaque black scrim: the wallpaper logic stays intact (switch/import/video) but the
        // whole backdrop reads as pure black so the title area and card gutters carry no hue.
        wallpaperDrawable = new WallpaperDrawable(0xff000000);
        root.setBackground(wallpaperDrawable);
        applyWallpaper(wallpaper.current());
        wallpaperDetector = new GestureDetector(this, new GestureDetector.SimpleOnGestureListener() {
            // Return false so child buttons still receive clicks; double tap is still detected.
            @Override public boolean onDown(MotionEvent e) { return false; }
            @Override public boolean onDoubleTap(MotionEvent e) {
                if (wallpaper == null || wallpaper.size() < 2) return false;
                applyWallpaper(wallpaper.next());
                show(tab); // refresh the evidence line
                return true;
            }
        });
        root.setOnTouchListener((v, event) -> {
            // Both handlers must see every event: onWallpaperSwipe records the DOWN origin,
            // the detector needs onDown=true to recognise a double tap. No short-circuit.
            boolean swipeConsumed = onWallpaperSwipe(event);
            boolean doubleTapped = wallpaperDetector.onTouchEvent(event);
            return swipeConsumed || doubleTapped;
        });
    }

    private boolean onWallpaperSwipe(MotionEvent event) {
        if (wallpaper == null || wallpaper.size() < 2) return false;
        if (event.getActionMasked() == MotionEvent.ACTION_DOWN) {
            swipeStartX = event.getX(); swipeStartY = event.getY();
            return false;
        }
        if (event.getActionMasked() == MotionEvent.ACTION_UP) {
            float dx = event.getX() - swipeStartX;
            float dy = event.getY() - swipeStartY;
            int slop = dp(60);
            if (Math.abs(dx) > slop && Math.abs(dx) > Math.abs(dy) * 1.5f) {
                applyWallpaper(dx < 0 ? wallpaper.next() : wallpaper.previous());
                show(tab); // refresh the evidence line
                return true;
            }
        }
        return false;
    }

    private void applyWallpaper(AssistantWallpaper.Entry entry) {
        if (wallpaperDrawable == null) return;
        wallpaperDrawable.set(entry == null ? null : entry.bitmap);
        invalidateWallpaper();
    }

    // ---- Head-unit wallpaper (the real system desktop, not the assistant backdrop) ----

    /**
     * Sends the currently selected picture to the head unit's own wallpaper service. Distinct from
     * {@link #applyWallpaper}: that one only repaints this page, this one changes the desktop.
     */
    private void applySystemWallpaper() {
        AssistantWallpaper.Entry entry = wallpaper == null ? null : wallpaper.current();
        VehicleWallpaper.Result result = VehicleWallpaper.apply(this, entry == null ? null : entry.bitmap);
        int message;
        switch (result) {
            case APPLIED: message = R.string.scene_wallpaper_system_applied; break;
            case NOT_ALLOWED: message = R.string.scene_wallpaper_system_not_allowed; break;
            case UNSUPPORTED: message = R.string.scene_wallpaper_system_unsupported; break;
            case NO_PICTURE: message = R.string.scene_wallpaper_system_no_picture; break;
            default: message = R.string.scene_wallpaper_system_failed; break;
        }
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show();
        if (wallpaperEvidence != null) wallpaperEvidence.setText(wallpaperEvidenceLine());
    }

    private String wallpaperEvidenceLine() {
        if (wallpaper == null) return "";
        String line = wallpaper.evidence();
        if (videoWallpaper != null) line += "\n" + videoWallpaper.evidence();
        return line + "\n" + VehicleWallpaper.evidence(this);
    }

    private void invalidateWallpaper() {
        View root = getWindow() == null || getWindow().getDecorView() == null
                ? null : getWindow().getDecorView();
        if (root != null) root.invalidate();
    }

    private void nextWallpaper() {
        if (wallpaper == null) return;
        applyWallpaper(wallpaper.next());
        show(tab);
    }

    private void pickWallpaper() {
        if (wallpaper == null) return;
        Intent pick = new Intent(Intent.ACTION_GET_CONTENT);
        pick.setType("image/*");
        pick.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        try {
            startActivityForResult(Intent.createChooser(pick, getString(R.string.scene_wallpaper_pick)),
                    REQUEST_WALLPAPER);
        } catch (Exception unavailable) {
            Toast.makeText(this, R.string.scene_wallpaper_no_picker, Toast.LENGTH_SHORT).show();
        }
    }

    private void restoreWallpaper() {
        if (wallpaper == null) return;
        boolean ok = wallpaper.restoreBundled();
        applyWallpaper(wallpaper.current());
        show(tab);
        Toast.makeText(this, ok ? R.string.scene_wallpaper_restored
                : R.string.scene_wallpaper_restore_failed, Toast.LENGTH_SHORT).show();
    }

    @Override public void onRequestPermissionsResult(int request, String[] permissions,
            int[] grantResults) {
        super.onRequestPermissionsResult(request, permissions, grantResults);
        if (request == AudioSpectrumSource.REQUEST_RECORD_AUDIO) {
            AudioSpectrumSource.get().permissionChanged();
        }
    }

    @Override protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (result != RESULT_OK || data == null) return;
        if (request == REQUEST_VIDEO) {
            if (videoWallpaper == null) return;
            Uri videoUri = data.getData();
            if (videoUri == null) return;
            try {
                videoWallpaper.importClip(videoUri);
                startVideoIfReady();
                show(tab);
                Toast.makeText(this, R.string.scene_wallpaper_video_applied, Toast.LENGTH_SHORT).show();
            } catch (java.io.IOException tooLarge) {
                String msg = getString(R.string.scene_wallpaper_video_too_large);
                Toast.makeText(this,
                        tooLarge.getMessage() != null && tooLarge.getMessage().contains("large")
                                ? msg : getString(R.string.scene_wallpaper_import_failed),
                        Toast.LENGTH_SHORT).show();
            }
            return;
        }
        if (request != REQUEST_WALLPAPER || wallpaper == null) return;
        Uri uri = data.getData();
        if (uri == null) return;
        try {
            Bitmap decoded = android.provider.MediaStore.Images.Media.getBitmap(getContentResolver(), uri);
            wallpaper.importPicked(decoded);
            applyWallpaper(wallpaper.current());
            show(tab);
            Toast.makeText(this, R.string.scene_wallpaper_applied, Toast.LENGTH_SHORT).show();
        } catch (Exception failure) {
            Toast.makeText(this, R.string.scene_wallpaper_import_failed, Toast.LENGTH_SHORT).show();
        }
    }

    private void taskMessage(String message) { if (taskStatus != null) taskStatus.setText(message); }
    void armRules() {
        if (!resumed || !SimulatorGate.allowed()) return;
        engine.start(); main.removeCallbacks(clock); main.post(clock);
        taskMessage(getString(R.string.scene_armed));
    }
    void stopRules() {
        main.removeCallbacks(clock); engine.stop();
        taskMessage(getString(R.string.scene_disarmed));
    }
    int inject(SceneRuleEngine.Event event) {
        if (!resumed || !SimulatorGate.allowed() || !engine.active()) return 0;
        return engine.accept(event, SystemClock.uptimeMillis());
    }
    private void apply(SceneRule.Action action) {
        if (!resumed || !SimulatorGate.allowed()) return;
        switch (action) {
            case COVER: preview.setLyrics(false); break;
            case LYRICS: preview.setLyrics(true); break;
            case PREVIEW_OPEN: preview.setVisibility(View.VISIBLE); break;
            case PREVIEW_CLOSE: preview.setVisibility(View.INVISIBLE); break;
        }
    }
    void replaceRules(List<SceneRule> next) {
        engine.replace(next); rules.clear(); rules.addAll(next); persistRules();
    }
    StudyView preview() { return preview; }
    SceneRuleEngine engine() { return engine; }
    AlertDialog ruleEditor() { return editor; }
    WrapRowLayout themeNotice() { return themeNotice; }
    WallpaperDrawable backdrop() { return wallpaperDrawable; }
    /**
     * Instrumentation-only synthetic cover/lyric source. The home button was removed in
     * v0.6.139 because {@link SimulatorGate} kept it disabled on the head unit and BlueStacks;
     * SceneRuntimeChecks still calls this directly to prove cover/lyrics rendering differs.
     */
    @android.annotation.SuppressLint("WrongConstant") // MediaMetadata permits custom keys; Android has no standard LRC key.
    void loadFixture() {
        if (!resumed || !SimulatorGate.allowed()) return;
        useMusic = false; music.disconnect(); preview.setParkedMedia(null); clearFixture();
        try (InputStream input = getAssets().open("demo-cover.jpg")) {
            fixture = BitmapFactory.decodeStream(input);
            if (fixture == null) throw new java.io.IOException("Fixture not decoded");
            preview.setParkedMedia(new MediaFrame(new MediaMetadata.Builder()
                    .putString(MediaMetadata.METADATA_KEY_MEDIA_ID, "scene-synthetic-fixture")
                    .putString(MediaMetadata.METADATA_KEY_TITLE, "场景主题演练 / 非真实歌曲")
                    .putString(MediaMetadata.METADATA_KEY_ARTIST, "本地演练素材")
                    .putString("android.media.metadata.LYRIC",
                            "[00:00.00]场景规则控制环抱主题\n[00:05.00]封面背景和歌词切换\n[00:10.00]当前没有真实车辆数据")
                    .putLong(MediaMetadata.METADATA_KEY_DURATION, 30000)
                    .putBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART, fixture).build(),
                    new android.media.session.PlaybackState.Builder()
                            .setState(android.media.session.PlaybackState.STATE_PAUSED, 5000, 0).build()));
            if (mediaStatus != null) mediaStatus.setText(R.string.scene_simulation);
        } catch (java.io.IOException failure) {
            clearFixture(); if (mediaStatus != null) mediaStatus.setText(R.string.scene_waiting);
        }
    }
    private void clearFixture() { if (fixture != null) fixture.recycle(); fixture = null; }
    private void loadRules() {
        try {
            String saved = preferences.getString("rules", "[]");
            if (saved == null || saved.length() > 32768) return;
            JSONArray array = new JSONArray(saved);
            java.util.Set<String> ids = new java.util.HashSet<>();
            for (int i = 0; i < Math.min(array.length(), SceneRuleEngine.MAX_RULES); i++) {
                try {
                    SceneRule rule = SceneRule.fromJson(array.getJSONObject(i));
                    if (ids.add(rule.id)) rules.add(rule);
                } catch (org.json.JSONException | IllegalArgumentException ignored) { }
            }
        } catch (org.json.JSONException | ClassCastException ignored) { }
    }
    private void persistRules() {
        JSONArray array = new JSONArray();
        try {
            for (SceneRule rule : rules) array.put(rule.toJson());
            preferences.edit().putString("rules", array.toString()).apply();
        } catch (org.json.JSONException impossible) { throw new IllegalStateException(impossible); }
    }
    @Override protected void onResume() {
        super.onResume(); resumed = true;
        if (preview != null) {
            preview.setNavigationCardPlacement(NavigationCardPlacement.load(this));
            preview.setActive(true);
            preview.setWeather(WeatherBridge.cached(this));
            WeatherBridge.refreshIfStale(this, () -> {
                if (preview != null && resumed) preview.setWeather(WeatherBridge.cached(this));
            });
        }
        main.removeCallbacks(idleDisconnect);
        if (music != null && useMusic) {
            music.connect();
            if (mediaStatus != null && preview.mediaFrame() == null && !MediaAccess.enabled(this)) {
                mediaStatus.setText(R.string.scene_music_need_access);
            }
        }
        if (videoWallpaper != null && videoWallpaper.isActive()) videoWallpaper.resume();
    }
    @Override protected void onPause() {
        resumed = false; stopRules();
        // Keep reading for a short while so returning to this page never needs a manual connect.
        main.postDelayed(idleDisconnect, 30000);
        if (preview != null) preview.setActive(false);
        if (videoWallpaper != null) videoWallpaper.pause();
        if (editor != null) editor.dismiss();
        super.onPause();
    }
    @Override protected void onDestroy() {
        main.removeCallbacks(idleDisconnect);
        stopRules(); if (music != null) music.disconnect();
        if (preview != null) preview.dispose();
        if (videoWallpaper != null) videoWallpaper.release();
        clearFixture(); super.onDestroy();
    }
}
