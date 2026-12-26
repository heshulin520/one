package dev.instrument.assistant.display

import android.app.Presentation
import android.content.Context
import android.hardware.display.DisplayManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Display
import android.view.WindowManager
import dev.instrument.assistant.ui.InstrumentFrame
import dev.instrument.assistant.ui.InstrumentView
import dev.instrument.assistant.vehicle.VehicleAdapter
import dev.instrument.core.OutputBlock
import dev.instrument.core.OutputGate

class DisplayOutputController(
    private val context: Context,
    private val adapter: VehicleAdapter,
) : DisplayManager.DisplayListener {
    private val manager = context.getSystemService(DisplayManager::class.java)
    private var presentation: InstrumentPresentation? = null
    private var selectedDisplayId: Int? = null
    init {
        manager.registerDisplayListener(this, Handler(Looper.getMainLooper()))
    }

    fun displays(): List<Display> = manager.getDisplays(DisplayManager.DISPLAY_CATEGORY_PRESENTATION)
        .filter { it.displayId != Display.DEFAULT_DISPLAY && it.isValid }

    fun blockReason(demo: Boolean, displayId: Int): OutputBlock? = OutputGate.blockReason(
        demo, displays().any { it.displayId == displayId },
        adapter.capabilities, adapter.snapshot(), SystemClock.elapsedRealtime(),
    )

    fun start(displayId: Int, demo: Boolean): String? {
        stop()
        blockReason(demo, displayId)?.let { return describe(it) }
        val display = displays().firstOrNull { it.displayId == displayId } ?: return "显示设备已断开"
        return try {
            InstrumentPresentation(context, display).also {
                presentation = it
                selectedDisplayId = displayId
                it.setOnDismissListener { presentation = null; selectedDisplayId = null }
                it.show()
            }
            null
        } catch (_: WindowManager.InvalidDisplayException) {
            stop()
            "系统不允许在此显示设备上创建窗口"
        } catch (_: SecurityException) {
            stop()
            "系统未授予副屏窗口权限"
        }
    }

    fun update(frame: InstrumentFrame) {
        val id = selectedDisplayId ?: return
        // Re-check before every frame: missing/stale data or motion immediately dismisses our window.
        if (blockReason(frame.demo, id) != null || frame.vehicle?.isValid(SystemClock.elapsedRealtime()) != true) {
            stop()
            return
        }
        presentation?.instrument?.frame = frame
    }

    fun stop() {
        val current = presentation
        presentation = null
        selectedDisplayId = null
        current?.dismiss()
    }

    fun close() {
        stop()
        manager.unregisterDisplayListener(this)
    }

    override fun onDisplayAdded(displayId: Int) = Unit
    override fun onDisplayChanged(displayId: Int) {
        if (displayId == selectedDisplayId) stop()
    }
    override fun onDisplayRemoved(displayId: Int) {
        if (displayId == selectedDisplayId) stop()
    }

    private class InstrumentPresentation(context: Context, display: Display) : Presentation(context, display) {
        var instrument: InstrumentView? = null
            private set
        override fun onCreate(savedInstanceState: Bundle?) {
            super.onCreate(savedInstanceState)
            instrument = InstrumentView(context).also { setContentView(it) }
        }
    }

    companion object {
        fun describe(reason: OutputBlock): String = when (reason) {
            OutputBlock.DEMO_DATA -> "演示数据禁止输出到仪表。请先切换真实媒体模式。"
            OutputBlock.NO_PRESENTATION_DISPLAY -> "系统未开放可用副屏。不能据此判断仪表不存在。"
            OutputBlock.ADAPTER_UNVERIFIED -> "此固件的实车接口尚未验证。本版本只能在中控预览。"
            OutputBlock.CRITICAL_SIGNALS_UNVERIFIED -> "尚未验证车速、挡位及原车警告灯的保留方式，禁止接管仪表。"
            OutputBlock.NO_LIVE_VEHICLE_DATA -> "没有经过验证的实时车辆数据，或数据已超时。"
            OutputBlock.PARKING_REQUIRED -> "本预览版仅允许经验证的停车状态：实时车速为 0 且挡位为 P。"
        }
    }
}
