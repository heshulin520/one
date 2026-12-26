package dev.instrument.assistant

import android.app.Activity
import android.app.Instrumentation
import android.content.Intent
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.net.Uri
import android.os.Bundle
import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import dev.instrument.assistant.media.MediaRepository
import dev.instrument.assistant.ui.InstrumentView
import java.io.File

// Run only on the isolated emulator; notification access is granted by the test harness.
class PreviewSmokeRunner : Instrumentation() {
    override fun onCreate(arguments: Bundle?) {
        super.onCreate(arguments)
        start()
    }

    override fun onStart() {
        var activity: Activity? = null
        var session: MediaSession? = null
        val passed = mutableListOf<String>()
        try {
            activity = startActivitySync(Intent(targetContext, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            val screen = activity
            var preview: InstrumentView? = null
            runOnMainSync {
                preview = descendants(screen.findViewById(android.R.id.content)).filterIsInstance<InstrumentView>().single()
            }
            val board = requireNotNull(preview)
            await { board.frame.demo && board.frame.lyrics.isNotEmpty() }
            passed += "Default demo with lyrics"
            click(screen, "赛道条带")
            await { board.frame.theme == 1 }
            passed += "Theme switching"
            click(screen, "通透卡片")
            await { board.frame.theme == 2 }
            passed += "Card theme switching"
            click(screen, "光域座舱")
            await { board.frame.theme == 3 }
            passed += "Horizon theme switching"
            click(screen, "显示 3 行")
            await { board.frame.lyrics.size == 5 }
            passed += "Five-line lyrics"
            click(screen, "暂停演示")
            await { !board.frame.playing }
            val paused = onMain { board.frame.progressMs }
            Thread.sleep(350)
            check(onMain { board.frame.progressMs } == paused) { "Demo advanced while paused" }
            passed += "Demo pause"
            click(screen, "演示 / 真实媒体")
            await { !board.frame.demo }
            check(onMain { board.frame.vehicle == null }) { "Synthetic data present in real mode" }
            passed += "Real mode has no fake vehicle data"
            await { MediaRepository.connected }
            session = MediaSession(targetContext, "InstrumentAssistantSmoke")
            val music = session
            runOnMainSync {
                music.setMetadata(metadata("Smoke Track One"))
                music.setPlaybackState(playback(10_000))
                music.isActive = true
            }
            await { MediaRepository.track.title == "Smoke Track One" }
            passed += "Standard MediaSession access"
            val fixture = File(targetContext.filesDir, "smoke.lrc")
            fixture.writeText("[00:00]first\n[00:10]second\n[00:20]third\n")
            val method = MainActivity::class.java.getDeclaredMethod(
                "onActivityResult", Int::class.javaPrimitiveType, Int::class.javaPrimitiveType, Intent::class.java,
            ).apply { isAccessible = true }
            runOnMainSync {
                method.invoke(screen, 10, Activity.RESULT_OK, Intent().setData(Uri.fromFile(fixture)))
            }
            await { board.frame.lyrics.any { it == ("second" to true) } }
            passed += "Local LRC import and paused media sync"
            runOnMainSync { music.setPlaybackState(playback(22_000)) }
            await { board.frame.lyrics.any { it == ("third" to true) } }
            passed += "Media seek resynchronizes lyrics"
            runOnMainSync { music.setMetadata(metadata("Smoke Track Two")) }
            await { board.frame.title == "Smoke Track Two" && board.frame.lyrics.isEmpty() }
            passed += "Track change disables mismatched lyrics"
            fixture.delete()
            finish(Activity.RESULT_OK, Bundle().apply {
                putString("stream", "\n${passed.joinToString("\n") { "PASS: $it" }}\n${passed.size} runtime checks passed\n")
            })
        } catch (failure: Throwable) {
            finish(Activity.RESULT_CANCELED, Bundle().apply {
                putString("stream", "\n${passed.joinToString("\n")}\nFAIL: ${failure.stackTraceToString()}\n")
            })
        } finally {
            session?.release()
            activity?.let { runOnMainSync { it.finish() } }
            targetContext.getSharedPreferences("preview", Activity.MODE_PRIVATE).edit().clear().commit()
        }
    }

    private fun metadata(title: String) = MediaMetadata.Builder()
        .putString(MediaMetadata.METADATA_KEY_TITLE, title)
        .putString(MediaMetadata.METADATA_KEY_ARTIST, "Local smoke test")
        .putLong(MediaMetadata.METADATA_KEY_DURATION, 30_000L)
        .build()

    private fun playback(position: Long) = PlaybackState.Builder()
        .setState(PlaybackState.STATE_PAUSED, position, 1f, SystemClock.elapsedRealtime()).build()

    private fun descendants(view: View): List<View> =
        listOf(view) + if (view is ViewGroup) (0 until view.childCount).flatMap { descendants(view.getChildAt(it)) } else emptyList()

    private fun click(activity: Activity, title: String) {
        runOnMainSync {
            descendants(activity.findViewById(android.R.id.content))
                .filterIsInstance<Button>().first { it.text.toString() == title }.performClick()
        }
    }

    private fun <T> onMain(block: () -> T): T {
        var value: T? = null
        runOnMainSync { value = block() }
        @Suppress("UNCHECKED_CAST") return value as T
    }

    private fun await(condition: () -> Boolean) {
        val deadline = SystemClock.elapsedRealtime() + 15_000L
        while (SystemClock.elapsedRealtime() < deadline) {
            if (onMain(condition)) return
            Thread.sleep(100)
        }
        error("Condition timed out")
    }
}
