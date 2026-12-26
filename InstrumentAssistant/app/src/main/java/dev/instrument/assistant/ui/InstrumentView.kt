package dev.instrument.assistant.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.os.SystemClock
import android.text.TextPaint
import android.text.TextUtils
import android.view.View
import dev.instrument.core.VehicleSnapshot
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

data class InstrumentFrame(
    val theme: Int = 0,
    val demo: Boolean = false,
    val demoSpeed: Double = 0.0,
    val demoRpm: Double = 0.0,
    val demoGear: String = "P",
    val vehicle: VehicleSnapshot? = null,
    val title: String = "等待媒体",
    val artist: String = "",
    val lyrics: List<Pair<String, Boolean>> = emptyList(),
    val lyricMessage: String = "请导入当前歌曲的 LRC",
    val progressMs: Long = 0L,
    val durationMs: Long = 0L,
    val playing: Boolean = false,
    val centerCover: Boolean = true,
    val cover: Bitmap? = null,
)

class InstrumentView(context: Context) : View(context) {
    private val paint = TextPaint(Paint.ANTI_ALIAS_FLAG)
    private val condensed = Typeface.create("sans-serif-condensed", Typeface.BOLD)
    private val regular = Typeface.create("sans-serif", Typeface.NORMAL)
    private val foreground = Color.rgb(237, 243, 247)
    private val muted = Color.rgb(118, 139, 157)
    private val mint = Color.rgb(110, 234, 211)
    private val amber = Color.rgb(255, 182, 80)
    private val blue = Color.rgb(141, 196, 255)
    private val violet = Color.rgb(182, 162, 255)
    private val horizonSoft = Color.rgb(175, 169, 202)
    private val red = Color.rgb(255, 73, 101)
    private val carplaySoft = Color.rgb(234, 215, 227)
    private val demoCover by lazy {
        context.assets.open("demo-cover.jpg").use { BitmapFactory.decodeStream(it) }
    }
    private var coverSource: Bitmap? = null
    private var coverSquare: Bitmap? = null
    private var coverBackground: Bitmap? = null
    private val edgeScrim = LinearGradient(0f, 0f, 1920f, 0f,
        intArrayOf(0xdf080510.toInt(), 0x00080510, 0x00080510, 0xdf080510.toInt()),
        floatArrayOf(0f, 0.35f, 0.65f, 1f), Shader.TileMode.CLAMP)
    private val bottomScrim = LinearGradient(0f, 430f, 0f, 720f,
        intArrayOf(0x00080510, 0xfa080510.toInt()), null, Shader.TileMode.CLAMP)
    private val backgroundGradient = LinearGradient(0f, 0f, 1920f, 720f,
        intArrayOf(Color.rgb(15, 25, 36), Color.rgb(5, 10, 16)), null, Shader.TileMode.CLAMP)
    var frame = InstrumentFrame()
        set(value) {
            field = value
            invalidate()
        }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        canvas.drawColor(Color.rgb(7, 12, 18))
        val scale = min(width / 1920f, height / 720f)
        if (scale <= 0f) return
        canvas.save()
        canvas.translate((width - 1920 * scale) / 2, (height - 720 * scale) / 2)
        canvas.scale(scale, scale)
        val vehicle = frame.vehicle?.takeIf { it.isValid(SystemClock.elapsedRealtime()) }
        val speed = if (frame.demo) frame.demoSpeed else vehicle?.speedKmh
        val rpm = if (frame.demo) frame.demoRpm else vehicle?.rpm
        val gear = if (frame.demo) frame.demoGear else vehicle?.gear ?: "--"
        if (frame.theme == 4) {
            drawCarplay(canvas, speed, rpm, gear)
            canvas.restore()
            return
        }
        if (frame.theme == 3) {
            drawHorizon(canvas, speed, rpm, gear)
            canvas.restore()
            return
        }
        if (frame.theme == 2) {
            drawTiles(canvas, speed, rpm, gear)
            canvas.restore()
            return
        }
        val accent = if (frame.theme == 0) mint else amber
        paint.shader = backgroundGradient
        canvas.drawRect(0f, 0f, 1920f, 720f, paint)
        paint.shader = null
        for (x in 0..1920 step 80) line(canvas, x.toFloat(), 0f, x.toFloat(), 720f, Color.rgb(17, 28, 39), 1f)
        for (y in 0..720 step 80) line(canvas, 0f, y.toFloat(), 1920f, y.toFloat(), Color.rgb(17, 28, 39), 1f)
        text(canvas, if (frame.theme == 0) "ARC / 极简环形" else "STRIP / 赛道条带", 70f, 66f, 26f, accent)
        text(canvas, "INSTRUMENT ASSISTANT", 1850f, 66f, 24f, muted, Paint.Align.RIGHT)
        val status = if (frame.demo) "演示模式 · 非车辆数据" else "中控预览 · 实车接口未接入"
        text(canvas, status, 960f, 65f, 28f, if (frame.demo) amber else mint, Paint.Align.CENTER)
        if (frame.theme == 0) drawArc(canvas, speed, rpm, gear, accent)
        else drawStrip(canvas, speed, rpm, gear, accent)
        drawLyrics(canvas, accent)
        line(canvas, 70f, 640f, 1850f, 640f, Color.rgb(45, 61, 76), 2f)
        text(canvas, if (frame.demo) "SIMULATION ONLY / 不可作为驾驶依据" else "VEHICLE DATA / 未验证 · 不用于驾驶", 70f, 689f, 24f, muted)
        text(canvas, "原车安全信息不在此预览中重绘", 1850f, 689f, 24f, muted, Paint.Align.RIGHT)
        canvas.restore()
    }

    private fun updateCover() {
        val source = (if (frame.demo) demoCover else frame.cover)?.takeUnless { it.isRecycled }
        if (source === coverSource) return
        coverSource = source
        coverSquare?.recycle()
        coverBackground?.recycle()
        coverSquare = source?.let(CoverArtwork::square)
        coverBackground = coverSquare?.let(CoverArtwork::background)
    }

    private fun drawCarplay(canvas: Canvas, speed: Double?, rpm: Double?, gear: String) {
        updateCover()
        paint.color = Color.rgb(16, 11, 22)
        canvas.drawRect(0f, 0f, 1920f, 720f, paint)
        paint.isFilterBitmap = true
        coverBackground?.let { canvas.drawBitmap(it, null, RectF(0f, 0f, 1920f, 720f), paint) }
        paint.color = 0x420a0513
        canvas.drawRect(0f, 0f, 1920f, 720f, paint)
        paint.shader = edgeScrim
        canvas.drawRect(0f, 0f, 1920f, 720f, paint)
        paint.shader = bottomScrim
        canvas.drawRect(0f, 430f, 1920f, 720f, paint)
        paint.shader = null
        paint.color = 0xb0080510.toInt()
        canvas.drawRect(0f, 0f, 1920f, 98f, paint)
        text(canvas, "CARPLAY / 封面双表", 64f, 65f, 26f, Color.rgb(255, 183, 197))
        text(canvas, if (frame.demo) "演示模式 · 非车辆数据" else "中控预览 · 实车接口未接入",
            960f, 65f, 26f, Color.rgb(255, 207, 145), Paint.Align.CENTER)
        text(canvas, "BUILT-IN / 原创绘制", 1856f, 65f, 24f, carplaySoft, Paint.Align.RIGHT)
        drawCarplayGauge(canvas, 330f, speed, 240, if (frame.demo) "车速 / 模拟" else "车速 / 未验证", "km/h", 144f)
        drawCarplayGauge(canvas, 1590f, rpm, 8000, if (frame.demo) "发动机 / 模拟" else "发动机 / 未验证", "rpm", 104f)
        val title = frame.title.ifBlank { "等待音乐应用" }
        val artist = frame.artist.ifBlank { "标准媒体会话 · 本地歌词" }
        if (frame.centerCover) {
            paint.color = Color.WHITE
            coverSquare?.let { canvas.drawBitmap(it, null, RectF(824f, 130f, 1096f, 402f), paint) }
                ?: text(canvas, "暂无当前曲目封面", 960f, 280f, 30f, carplaySoft, Paint.Align.CENTER)
            text(canvas, if (frame.demo) "演示封面 / 非歌曲专辑" else if (coverSquare != null) "媒体会话封面" else "等待媒体封面",
                960f, 430f, 19f, carplaySoft, Paint.Align.CENTER)
            fitCenteredText(canvas, title, 960f, 477f, 34f, foreground, 640f)
            fitCenteredText(canvas, artist, 960f, 512f, 22f, carplaySoft, 640f)
            fitCenteredText(canvas, frame.lyrics.firstOrNull { it.second }?.first ?: frame.lyricMessage,
                960f, 558f, 29f, foreground, 640f)
        } else {
            paint.color = Color.WHITE
            coverSquare?.let { canvas.drawBitmap(it, null, RectF(666f, 130f, 736f, 200f), paint) }
            text(canvas, if (frame.playing) "NOW PLAYING" else "MEDIA / PAUSED", 764f, 155f, 20f, carplaySoft)
            fitText(canvas, title, 764f, 195f, 32f, foreground, 490f)
            fitCenteredText(canvas, artist, 960f, 245f, 22f, carplaySoft, 640f)
            card(canvas, RectF(640f, 273f, 1280f, 559f), 20f, 0xb8080510.toInt())
            if (frame.lyrics.isEmpty()) fitCenteredText(canvas, frame.lyricMessage, 960f, 425f, 30f, carplaySoft, 600f)
            else {
                val firstY = 426f - frame.lyrics.size / 2 * 47f
                frame.lyrics.forEachIndexed { index, (lyric, active) ->
                    fitCenteredText(canvas, lyric, 960f, firstY + index * 47,
                        if (active) 34f else 26f, if (active) foreground else Color.rgb(191, 166, 183), 600f)
                }
            }
        }
        line(canvas, 640f, 592f, 1280f, 592f, 0x38ffffff, 3f)
        val ratio = if (frame.durationMs > 0) (frame.progressMs.toDouble() / frame.durationMs).coerceIn(0.0, 1.0).toFloat() else 0f
        if (ratio > 0) line(canvas, 640f, 592f, 640f + ratio * 640, 592f, red, 3f)
        text(canvas, formatTime(frame.progressMs), 640f, 631f, 22f, carplaySoft)
        text(canvas, if (frame.durationMs > 0) formatTime(frame.durationMs) else "--:--", 1280f, 631f, 22f, carplaySoft, Paint.Align.RIGHT)
        text(canvas, "挡位  $gear", 960f, 638f, 32f, foreground, Paint.Align.CENTER, true)
        text(canvas, if (frame.demo) "SIMULATION ONLY / 不可作为驾驶依据" else "VEHICLE DATA / 未验证 · 不用于驾驶",
            64f, 692f, 24f, carplaySoft)
        text(canvas, "视觉参考 · 非苹果协议 · 实车输出锁定", 1856f, 692f, 24f, carplaySoft, Paint.Align.RIGHT)
    }

    private fun drawCarplayGauge(canvas: Canvas, cx: Float, value: Double?, maximum: Int,
        label: String, unit: String, size: Float) {
        val cy = 366f
        paint.color = 0xb80b0716.toInt()
        canvas.drawCircle(cx, cy, 238f, paint)
        paint.style = Paint.Style.STROKE
        paint.strokeCap = Paint.Cap.ROUND
        val ring = RectF(cx - 228, cy - 228, cx + 228, cy + 228)
        paint.color = Color.rgb(106, 38, 58); paint.strokeWidth = 22f
        canvas.drawArc(ring, 135f, 270f, false, paint)
        paint.color = Color.rgb(255, 100, 123); paint.strokeWidth = 3f
        canvas.drawArc(ring, 135f, 270f, false, paint)
        paint.color = 0x4da97e93; paint.strokeWidth = 1f
        canvas.drawArc(RectF(cx - 198, cy - 198, cx + 198, cy + 198), 135f, 270f, false, paint)
        if (value != null) {
            val sweep = (value / maximum * 270).toFloat().coerceIn(0f, 270f)
            paint.color = red; paint.strokeWidth = 12f
            canvas.drawArc(ring, 135f, sweep, false, paint)
            val angle = Math.toRadians((135 + sweep).toDouble())
            line(canvas, cx + cos(angle).toFloat() * 202, cy + sin(angle).toFloat() * 202,
                cx + cos(angle).toFloat() * 240, cy + sin(angle).toFloat() * 240, Color.rgb(255, 241, 243), 4f)
        }
        paint.style = Paint.Style.FILL
        paint.strokeCap = Paint.Cap.BUTT
        for (i in 0..30) {
            val angle = Math.toRadians(135.0 + i * 9)
            val inner = if (i % 5 == 0) 181f else 188f
            line(canvas, cx + cos(angle).toFloat() * inner, cy + sin(angle).toFloat() * inner,
                cx + cos(angle).toFloat() * 196, cy + sin(angle).toFloat() * 196,
                if (i % 5 == 0) Color.rgb(238, 215, 224) else Color.rgb(153, 120, 137), 2f)
        }
        text(canvas, label, cx, 292f, 24f, Color.rgb(219, 195, 208), Paint.Align.CENTER)
        text(canvas, value?.toInt()?.toString() ?: "--", cx, 410f, size, foreground, Paint.Align.CENTER, true)
        text(canvas, unit, cx, 458f, 27f, Color.rgb(251, 180, 194), Paint.Align.CENTER)
        text(canvas, "0", cx - 155, 551f, 22f, carplaySoft, Paint.Align.CENTER)
        text(canvas, maximum.toString(), cx + 155, 551f, 22f, carplaySoft, Paint.Align.CENTER)
    }

    private fun drawHorizon(canvas: Canvas, speed: Double?, rpm: Double?, gear: String) {
        paint.color = Color.rgb(7, 7, 19)
        canvas.drawRect(0f, 0f, 1920f, 720f, paint)
        text(canvas, "HORIZON / 光域座舱", 64f, 72f, 28f, violet)
        text(canvas, if (frame.demo) "演示模式 · 非车辆数据" else "中控预览 · 实车接口未接入",
            960f, 72f, 28f, Color.rgb(255, 207, 145), Paint.Align.CENTER)
        text(canvas, "INSTRUMENT ASSISTANT", 1856f, 72f, 24f, horizonSoft, Paint.Align.RIGHT)
        drawHorizonGauge(canvas, 370f, speed, 240, if (frame.demo) "车速 / 模拟" else "车速 / 未验证",
            "km/h", violet, 150f)
        drawHorizonGauge(canvas, 1550f, rpm, 8000, if (frame.demo) "发动机 / 模拟" else "发动机 / 未验证",
            "rpm", Color.rgb(145, 184, 255), 104f)
        text(canvas, if (frame.playing) "NOW PLAYING" else "MEDIA / PAUSED",
            960f, 162f, 24f, violet, Paint.Align.CENTER)
        fitCenteredText(canvas, frame.title.ifBlank { "等待音乐应用" }, 960f, 210f, 36f, foreground, 600f)
        fitCenteredText(canvas, frame.artist.ifBlank { "标准媒体会话 · 本地歌词" },
            960f, 249f, 24f, horizonSoft, 600f)
        if (frame.lyrics.isEmpty()) {
            fitCenteredText(canvas, frame.lyricMessage, 960f, 400f, 32f, horizonSoft, 600f)
        } else {
            val firstY = 401f - frame.lyrics.size / 2 * 46f
            frame.lyrics.forEachIndexed { index, (lyric, active) ->
                fitCenteredText(canvas, lyric, 960f, firstY + index * 46,
                    if (active) 34f else 26f, if (active) foreground else horizonSoft, 600f)
            }
        }
        line(canvas, 660f, 533f, 1260f, 533f, Color.rgb(48, 39, 71), 4f)
        val ratio = if (frame.durationMs > 0) (frame.progressMs.toDouble() / frame.durationMs).coerceIn(0.0, 1.0).toFloat() else 0f
        if (ratio > 0f) line(canvas, 660f, 533f, 660 + 600 * ratio, 533f, violet, 4f)
        text(canvas, formatTime(frame.progressMs), 660f, 570f, 23f, horizonSoft)
        text(canvas, if (frame.durationMs > 0) formatTime(frame.durationMs) else "--:--",
            1260f, 570f, 23f, horizonSoft, Paint.Align.RIGHT)
        text(canvas, "挡位", 920f, 618f, 24f, horizonSoft, Paint.Align.RIGHT)
        text(canvas, gear, 954f, 619f, 48f, violet, bold = true)
        line(canvas, 64f, 650f, 1856f, 650f, Color.rgb(48, 39, 71), 1f)
        text(canvas, if (frame.demo) "SIMULATION ONLY / 不可作为驾驶依据" else "VEHICLE DATA / 未验证 · 不用于驾驶",
            64f, 692f, 24f, horizonSoft)
        text(canvas, "视觉参考 · 无导航 / ADAS · 原车安全信息未重绘",
            1856f, 692f, 24f, horizonSoft, Paint.Align.RIGHT)
    }

    private fun drawHorizonGauge(canvas: Canvas, cx: Float, value: Double?, maximum: Int,
        label: String, unit: String, accent: Int, size: Float) {
        val cy = 370f
        paint.style = Paint.Style.STROKE
        paint.strokeCap = Paint.Cap.ROUND
        val ring = RectF(cx - 220, cy - 220, cx + 220, cy + 220)
        paint.color = Color.rgb(23, 19, 47)
        paint.strokeWidth = 46f
        canvas.drawArc(ring, 140f, 260f, false, paint)
        paint.color = Color.rgb(81, 70, 119)
        paint.strokeWidth = 3f
        canvas.drawArc(ring, 140f, 260f, false, paint)
        paint.color = Color.rgb(38, 33, 61)
        paint.strokeWidth = 2f
        canvas.drawArc(RectF(cx - 186, cy - 186, cx + 186, cy + 186), 140f, 260f, false, paint)
        if (value != null && value > 0) {
            paint.color = accent
            paint.strokeWidth = 10f
            canvas.drawArc(ring, 140f, (value / maximum * 260).toFloat().coerceIn(0f, 260f), false, paint)
        }
        paint.style = Paint.Style.FILL
        paint.strokeCap = Paint.Cap.BUTT
        for (i in 0..24) {
            val angle = Math.toRadians(140.0 + i * 260.0 / 24)
            val inner = if (i % 4 == 0) 194f else 199f
            line(canvas, cx + cos(angle).toFloat() * inner, cy + sin(angle).toFloat() * inner,
                cx + cos(angle).toFloat() * 207, cy + sin(angle).toFloat() * 207,
                if (i % 4 == 0) horizonSoft else Color.rgb(81, 70, 119), if (i % 4 == 0) 3f else 2f)
        }
        text(canvas, label, cx, 292f, 26f, horizonSoft, Paint.Align.CENTER)
        text(canvas, value?.toInt()?.toString() ?: "--", cx, 410f, size, foreground, Paint.Align.CENTER, true)
        text(canvas, unit, cx, 455f, 28f, accent, Paint.Align.CENTER)
        text(canvas, "0", cx - 145, 557f, 24f, horizonSoft, Paint.Align.CENTER)
        text(canvas, maximum.toString(), cx + 145, 557f, 24f, horizonSoft, Paint.Align.CENTER)
    }

    private fun drawTiles(canvas: Canvas, speed: Double?, rpm: Double?, gear: String) {
        val soft = Color.rgb(169, 187, 210)
        paint.shader = LinearGradient(0f, 0f, 1920f, 720f,
            intArrayOf(Color.rgb(27, 42, 66), Color.rgb(16, 27, 45), Color.rgb(24, 40, 60)),
            null, Shader.TileMode.CLAMP)
        canvas.drawRect(0f, 0f, 1920f, 720f, paint)
        paint.shader = null
        text(canvas, "TILES / 通透卡片", 64f, 72f, 28f, blue)
        text(canvas, if (frame.demo) "演示模式 · 非车辆数据" else "中控预览 · 实车接口未接入",
            960f, 72f, 28f, Color.rgb(255, 207, 145), Paint.Align.CENTER)
        text(canvas, "INSTRUMENT ASSISTANT", 1856f, 72f, 24f, soft, Paint.Align.RIGHT)
        card(canvas, RectF(64f, 118f, 592f, 620f), 38f, Color.rgb(35, 51, 74), Color.rgb(66, 87, 114))
        card(canvas, RectF(616f, 118f, 1856f, 620f), 38f, Color.rgb(32, 46, 67), Color.rgb(61, 80, 106))
        text(canvas, if (frame.demo) "车速 / 模拟" else "车速 / 未验证", 104f, 181f, 28f, soft)
        text(canvas, speed?.toInt()?.toString() ?: "--", 328f, 367f, 190f, foreground, Paint.Align.CENTER, true)
        text(canvas, "km/h", 328f, 417f, 34f, soft, Paint.Align.CENTER)
        card(canvas, RectF(96f, 458f, 246f, 588f), 24f, Color.rgb(22, 36, 57), Color.rgb(53, 76, 104))
        card(canvas, RectF(262f, 458f, 560f, 588f), 24f, Color.rgb(22, 36, 57), Color.rgb(53, 76, 104))
        text(canvas, "挡位", 171f, 495f, 24f, soft, Paint.Align.CENTER)
        text(canvas, gear, 171f, 559f, 56f, blue, Paint.Align.CENTER, true)
        text(canvas, "发动机 / rpm", 294f, 495f, 24f, soft)
        text(canvas, rpm?.toInt()?.toString() ?: "--", 294f, 559f, 48f, foreground, bold = true)
        // Original abstract cover; not a real track cover or an Apple asset.
        paint.shader = LinearGradient(656f, 148f, 752f, 244f,
            intArrayOf(Color.rgb(171, 206, 232), Color.rgb(93, 137, 169), Color.rgb(50, 80, 110)),
            null, Shader.TileMode.CLAMP)
        canvas.drawRoundRect(RectF(656f, 148f, 752f, 244f), 24f, 24f, paint)
        paint.shader = null
        listOf(20f, 38f, 54f, 34f, 16f).forEachIndexed { index, height ->
            card(canvas, RectF(677f + index * 12, 196f - height / 2, 683f + index * 12, 196f + height / 2),
                3f, foreground)
        }
        text(canvas, if (frame.playing) "正在播放" else "媒体已暂停", 776f, 169f, 23f, blue)
        fitText(canvas, frame.title.ifBlank { "等待音乐应用" }, 776f, 211f, 38f, foreground, 1008f)
        fitText(canvas, frame.artist.ifBlank { "标准媒体会话 · 本地歌词" }, 776f, 244f, 23f, soft, 1008f)
        if (frame.lyrics.isEmpty()) {
            fitText(canvas, frame.lyricMessage, 696f, 400f, 34f, soft, 1080f)
        } else {
            val firstY = 406f - frame.lyrics.size / 2 * 50f
            frame.lyrics.forEachIndexed { index, (lyric, active) ->
                val y = firstY + index * 50
                if (active && lyric.isNotEmpty()) {
                    card(canvas, RectF(672f, y - 37, 1824f, y + 12), 17f, Color.rgb(56, 87, 123))
                }
                fitText(canvas, lyric, 696f, y, if (active) 35f else 28f, if (active) foreground else soft, 1095f)
            }
        }
        card(canvas, RectF(672f, 550f, 1824f, 556f), 3f, Color.rgb(59, 76, 99))
        val ratio = if (frame.durationMs > 0) (frame.progressMs.toDouble() / frame.durationMs).coerceIn(0.0, 1.0).toFloat() else 0f
        if (ratio > 0f) card(canvas, RectF(672f, 550f, 672 + 1152 * ratio, 556f), 3f, blue)
        text(canvas, formatTime(frame.progressMs), 672f, 593f, 24f, soft)
        text(canvas, if (frame.durationMs > 0) formatTime(frame.durationMs) else "--:--", 1824f, 593f, 24f, soft, Paint.Align.RIGHT)
        text(canvas, if (frame.demo) "SIMULATION ONLY / 不可作为驾驶依据" else "VEHICLE DATA / 未验证 · 不用于驾驶",
            64f, 685f, 24f, soft)
        text(canvas, "视觉参考 · 非 CarPlay 接入 · 原车安全信息未重绘", 1856f, 685f, 24f, soft, Paint.Align.RIGHT)
    }

    private fun card(canvas: Canvas, rect: RectF, radius: Float, fill: Int, stroke: Int? = null) {
        paint.style = Paint.Style.FILL
        paint.color = fill
        canvas.drawRoundRect(rect, radius, radius, paint)
        if (stroke != null) {
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 1.5f
            paint.color = stroke
            canvas.drawRoundRect(rect, radius, radius, paint)
            paint.style = Paint.Style.FILL
        }
    }

    private fun drawArc(canvas: Canvas, speed: Double?, rpm: Double?, gear: String, accent: Int) {
        val cx = 400f
        val cy = 368f
        val radius = 218f
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 18f
        paint.strokeCap = Paint.Cap.ROUND
        paint.color = Color.rgb(37, 56, 67)
        val ring = RectF(cx - radius, cy - radius, cx + radius, cy + radius)
        canvas.drawArc(ring, 140f, 260f, false, paint)
        paint.color = accent
        if (speed != null) canvas.drawArc(ring, 140f, (speed / 240.0 * 260).toFloat().coerceIn(0f, 260f), false, paint)
        paint.style = Paint.Style.FILL
        paint.strokeCap = Paint.Cap.BUTT
        for (i in 0..24) {
            val angle = Math.toRadians(140.0 + i * 260.0 / 24)
            val inner = if (i % 4 == 0) 182f else 190f
            line(canvas, cx + cos(angle).toFloat() * inner, cy + sin(angle).toFloat() * inner,
                cx + cos(angle).toFloat() * 201, cy + sin(angle).toFloat() * 201,
                if (i % 4 == 0) foreground else muted, if (i % 4 == 0) 4f else 2f)
        }
        text(canvas, speed?.toInt()?.toString() ?: "--", cx, cy + 44, 166f, foreground, Paint.Align.CENTER, true)
        text(canvas, "km/h", cx, cy + 95, 30f, muted, Paint.Align.CENTER)
        text(canvas, "0", 232f, 556f, 25f, muted, Paint.Align.CENTER)
        text(canvas, "240", 570f, 556f, 25f, muted, Paint.Align.CENTER)
        text(canvas, "GEAR", 755f, 220f, 25f, muted, Paint.Align.CENTER)
        text(canvas, gear, 755f, 335f, 108f, accent, Paint.Align.CENTER, true)
        text(canvas, "ENGINE / rpm", 755f, 443f, 24f, muted, Paint.Align.CENTER)
        text(canvas, rpm?.toInt()?.toString() ?: "--", 755f, 513f, 54f, foreground, Paint.Align.CENTER, true)
    }

    private fun drawStrip(canvas: Canvas, speed: Double?, rpm: Double?, gear: String, accent: Int) {
        text(canvas, "ENGINE SPEED", 95f, 178f, 25f, muted)
        for (i in 0 until 32) {
            paint.color = if (rpm != null && i < rpm / 8000.0 * 32) {
                if (i > 25) Color.rgb(245, 99, 87) else accent
            } else Color.rgb(41, 53, 62)
            canvas.drawRoundRect(RectF(95f + i * 23, 202f, 111f + i * 23, 252f), 3f, 3f, paint)
        }
        text(canvas, "0", 95f, 295f, 25f, muted)
        text(canvas, rpm?.let { "${it.toInt()} rpm" } ?: "-- rpm", 812f, 295f, 25f, muted, Paint.Align.RIGHT)
        text(canvas, speed?.toInt()?.toString() ?: "--", 95f, 527f, 225f, foreground, bold = true)
        text(canvas, "km/h", 410f, 574f, 32f, muted)
        text(canvas, "GEAR", 755f, 370f, 25f, muted, Paint.Align.CENTER)
        text(canvas, gear, 755f, 521f, 140f, accent, Paint.Align.CENTER, true)
    }

    private fun drawLyrics(canvas: Canvas, accent: Int) {
        line(canvas, 930f, 150f, 930f, 580f, Color.rgb(47, 65, 80), 2f)
        text(canvas, if (frame.playing) "NOW PLAYING" else "MEDIA / PAUSED", 1000f, 169f, 24f, accent)
        fitText(canvas, frame.title.ifBlank { "等待音乐应用" }, 1000f, 224f, 39f, foreground, 780f)
        fitText(canvas, frame.artist.ifBlank { "标准媒体会话 · 本地歌词" }, 1000f, 264f, 24f, muted, 780f)
        val lyrics = frame.lyrics
        if (lyrics.isEmpty()) {
            fitText(canvas, frame.lyricMessage, 1000f, 398f, 34f, muted, 790f)
        } else {
            val firstY = 406f - lyrics.size / 2 * 52f
            lyrics.forEachIndexed { index, (lyric, active) ->
                fitText(canvas, lyric, 1000f, firstY + index * 52f,
                    if (active) 36f else 28f, if (active) foreground else muted, 790f)
                if (active) {
                    paint.color = accent
                    canvas.drawRoundRect(RectF(972f, firstY + index * 52f - 27, 978f, firstY + index * 52f + 3), 3f, 3f, paint)
                }
            }
        }
        val ratio = if (frame.durationMs > 0) (frame.progressMs.toDouble() / frame.durationMs).coerceIn(0.0, 1.0).toFloat() else 0f
        line(canvas, 1000f, 562f, 1790f, 562f, Color.rgb(40, 57, 69), 5f)
        line(canvas, 1000f, 562f, 1000 + 790 * ratio, 562f, accent, 5f)
        text(canvas, formatTime(frame.progressMs), 1000f, 606f, 24f, muted)
        text(canvas, if (frame.durationMs > 0) formatTime(frame.durationMs) else "--:--", 1790f, 606f, 24f, muted, Paint.Align.RIGHT)
    }

    private fun line(canvas: Canvas, x1: Float, y1: Float, x2: Float, y2: Float, color: Int, width: Float) {
        paint.color = color
        paint.strokeWidth = width
        canvas.drawLine(x1, y1, x2, y2, paint)
    }

    private fun text(canvas: Canvas, value: String, x: Float, y: Float, size: Float, color: Int,
        align: Paint.Align = Paint.Align.LEFT, bold: Boolean = false) {
        paint.color = color
        paint.textSize = size
        paint.textAlign = align
        paint.typeface = if (bold) condensed else regular
        canvas.drawText(value, x, y, paint)
    }

    private fun fitText(canvas: Canvas, value: String, x: Float, y: Float, size: Float, color: Int, maxWidth: Float) {
        paint.textSize = size
        paint.typeface = regular
        val fitted = TextUtils.ellipsize(value, paint, maxWidth, TextUtils.TruncateAt.END).toString()
        text(canvas, fitted, x, y, size, color)
    }

    private fun fitCenteredText(canvas: Canvas, value: String, x: Float, y: Float, size: Float, color: Int, maxWidth: Float) {
        paint.textSize = size
        paint.typeface = regular
        val fitted = TextUtils.ellipsize(value, paint, maxWidth, TextUtils.TruncateAt.END).toString()
        text(canvas, fitted, x, y, size, color, Paint.Align.CENTER)
    }

    companion object {
        fun formatTime(ms: Long): String {
            val seconds = ms.coerceAtLeast(0L) / 1000
            return "%02d:%02d".format(seconds / 60, seconds % 60)
        }
    }
}
