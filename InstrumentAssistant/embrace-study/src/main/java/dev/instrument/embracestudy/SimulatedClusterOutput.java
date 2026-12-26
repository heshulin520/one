package dev.instrument.embracestudy;

import android.app.Presentation;
import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.hardware.display.DisplayManager;
import android.hardware.display.VirtualDisplay;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Display;
import android.view.Gravity;
import android.view.Surface;
import android.view.Window;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.TextView;
import java.io.IOException;

/** Own-content private virtual display only: there is no physical-display selection path. */
final class SimulatedClusterOutput implements DisplayManager.DisplayListener {
    static final String DISPLAY_NAME = "EMBRACE Simulated Cluster";
    private final Context context;
    private final DisplayManager manager;
    private final Runnable changed;
    private VirtualDisplay virtual;
    private ClusterPresentation presentation;
    private int selectedId = -1;
    private boolean closed;
    private String message;

    SimulatedClusterOutput(Context context, Runnable changed) {
        this.context = context;
        this.changed = changed;
        message = context.getString(R.string.cluster_not_started);
        manager = context.getSystemService(DisplayManager.class);
        manager.registerDisplayListener(this, new Handler(Looper.getMainLooper()));
    }

    boolean start(Surface surface, StudyView source) {
        if (closed) return false;
        if (!SimulatorGate.allowed()) {
            message = context.getString(R.string.cluster_output_locked);
            changed.run();
            return false;
        }
        if (virtual != null) { sync(source); return isShowing(); }
        if (surface == null || !surface.isValid()) return false;
        try {
            // No PUBLIC, AUTO_MIRROR, overlay permission, fixed display ID or OEM window type.
            virtual = manager.createVirtualDisplay(DISPLAY_NAME, 1920, 720, 160, surface,
                    DisplayManager.VIRTUAL_DISPLAY_FLAG_PRESENTATION
                            | DisplayManager.VIRTUAL_DISPLAY_FLAG_OWN_CONTENT_ONLY);
            if (virtual == null) throw new IllegalStateException("No virtual display returned");
            selectedId = virtual.getDisplay().getDisplayId();
            if (selectedId == Display.DEFAULT_DISPLAY) throw new IllegalStateException("Not a secondary display");
            presentation = new ClusterPresentation(context, virtual.getDisplay(), source);
            presentation.setOnDismissListener(dialog -> {
                if (presentation == dialog) stop();
            });
            presentation.show();
            Window window = presentation.getWindow();
            if (window != null) window.setLayout(-1, -1);
            message = context.getString(R.string.cluster_output_active, selectedId);
            changed.run();
            return true;
        } catch (RuntimeException failure) {
            stop();
            message = context.getString(R.string.cluster_output_failed, failure.getClass().getSimpleName());
            changed.run();
            return false;
        }
    }

    void sync(StudyView source) {
        if (presentation != null && presentation.instrument != null)
            presentation.instrument.copyStateFrom(source, false);
    }

    void replay() {
        if (presentation != null && presentation.instrument != null) presentation.instrument.replay();
    }

    int displayId() { return selectedId; }
    boolean isShowing() { return presentation != null && presentation.isShowing(); }
    String message() { return message; }
    StudyView instrument() { return presentation == null ? null : presentation.instrument; }
    VirtualDisplay virtualDisplay() { return virtual; }

    void stop() {
        ClusterPresentation old = presentation;
        VirtualDisplay oldVirtual = virtual;
        presentation = null;
        virtual = null;
        selectedId = -1;
        if (old != null) old.dismiss();
        if (oldVirtual != null) oldVirtual.release();
        message = context.getString(R.string.cluster_output_stopped);
        changed.run();
    }

    void close() {
        if (closed) return;
        closed = true;
        stop();
        manager.unregisterDisplayListener(this);
    }

    @Override public void onDisplayAdded(int displayId) { }
    @Override public void onDisplayChanged(int displayId) {
        if (displayId == selectedId && virtual != null && !virtual.getDisplay().isValid()) stop();
    }
    @Override public void onDisplayRemoved(int displayId) { if (displayId == selectedId) stop(); }

    private static final class ClusterPresentation extends Presentation {
        private final StudyView source;
        private StudyView instrument;

        ClusterPresentation(Context context, Display display, StudyView source) {
            super(context, display, R.style.StudyTheme);
            this.source = source;
        }

        @Override protected void onCreate(Bundle state) {
            super.onCreate(state);
            Window window = getWindow();
            if (window != null) {
                window.setBackgroundDrawable(new ColorDrawable(Color.BLACK));
                window.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
                window.addFlags(WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                        | WindowManager.LayoutParams.FLAG_FULLSCREEN);
            }
            FrameLayout root = new FrameLayout(getContext());
            try {
                instrument = new StudyView(getContext());
                instrument.copyStateFrom(source, true);
                root.addView(instrument, new FrameLayout.LayoutParams(-1, -1));
            } catch (IOException failure) { throw new IllegalStateException("Missing study artwork", failure); }
            TextView watermark = new TextView(getContext());
            watermark.setText(R.string.cluster_watermark);
            watermark.setTextSize(14);
            watermark.setTextColor(0xffc3c8cc);
            watermark.setBackgroundColor(0xe6000000);
            watermark.setPadding(12, 4, 12, 4);
            root.addView(watermark, new FrameLayout.LayoutParams(-1, -2, Gravity.TOP));
            setContentView(root);
        }

        @Override protected void onStart() {
            super.onStart();
            if (instrument != null) instrument.setActive(true);
        }

        @Override protected void onStop() {
            if (instrument != null) { instrument.dispose(); instrument = null; }
            super.onStop();
        }
    }
}
