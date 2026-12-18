package app.qsmcore.sample

import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Bundle
import android.os.SystemClock
import android.view.View
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.*
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import androidx.lifecycle.Lifecycle
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SampleActivityTest {
    private fun ActivityScenario<MainActivity>.until(label: String, ready: MainActivity.() -> Boolean) {
        val end = SystemClock.elapsedRealtime() + 15_000
        while (SystemClock.elapsedRealtime() < end) {
            var ok = false
            onActivity { ok = it.ready() }
            if (ok) return
            SystemClock.sleep(75)
        }
        fail("Timed out waiting for $label")
    }

    @Test fun permanentFocusLossPausesUntilExplicitPlay() {
        val audio = InstrumentationRegistry.getInstrumentation().targetContext
            .getSystemService(AudioManager::class.java)
        val competitor = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
            .setOnAudioFocusChangeListener { }.build()
        ActivityScenario.launch(MainActivity::class.java).use { screen ->
            screen.until("library") { findViewById<View>(R.id.play).isEnabled }
            screen.onActivity { it.findViewById<View>(R.id.play).performClick() }
            screen.until("playing") { findViewById<SeekBar>(R.id.progress).progress > 200 }
            try {
                assertEquals(AudioManager.AUDIOFOCUS_REQUEST_GRANTED, audio.requestAudioFocus(competitor))
                screen.until("focus loss") {
                    findViewById<View>(R.id.play).contentDescription == getString(R.string.play)
                }
            } finally {
                audio.abandonAudioFocusRequest(competitor)
            }
            var pausedAt = 0
            screen.onActivity { pausedAt = it.findViewById<SeekBar>(R.id.progress).progress }
            SystemClock.sleep(600)
            screen.onActivity {
                assertEquals(pausedAt, it.findViewById<SeekBar>(R.id.progress).progress)
                it.findViewById<View>(R.id.play).performClick()
            }
            screen.until("manual resume") { findViewById<SeekBar>(R.id.progress).progress > pausedAt + 200 }
        }
    }

    @Test fun returningFromBackgroundDoesNotStartPlayback() {
        ActivityScenario.launch(MainActivity::class.java).use { screen ->
            screen.until("library") { findViewById<View>(R.id.play).isEnabled }
            screen.onActivity { it.findViewById<View>(R.id.play).performClick() }
            screen.until("clock") { findViewById<SeekBar>(R.id.progress).progress > 200 }
            screen.moveToState(Lifecycle.State.CREATED)
            screen.moveToState(Lifecycle.State.RESUMED)
            screen.until("paused") {
                findViewById<View>(R.id.play).contentDescription == getString(R.string.play) &&
                    findViewById<SeekBar>(R.id.progress).progress > 0
            }
        }
    }

    @Test fun playSeekChangeSourceSearchAndRestore() {
        ActivityScenario.launch(MainActivity::class.java).use { screen ->
            screen.until("library") { findViewById<View>(R.id.play).isEnabled }
            screen.onActivity { it.findViewById<View>(R.id.play).performClick() }
            screen.until("playing") { findViewById<SeekBar>(R.id.progress).progress > 200 }
            screen.onActivity { activity ->
                activity.findViewById<View>(R.id.play).performClick()
                val seek = activity.findViewById<SeekBar>(R.id.progress)
                val args = Bundle().apply {
                    putFloat(AccessibilityNodeInfo.ACTION_ARGUMENT_PROGRESS_VALUE, 9000f)
                }
                assertTrue(seek.performAccessibilityAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SET_PROGRESS.id, args))
                activity.findViewById<View>(R.id.source).performClick()
            }
            screen.until("archive and lyrics") {
                findViewById<TextView>(R.id.source).text == getString(R.string.archive) &&
                    findViewById<TextView>(R.id.lyric).text == "The window opens"
            }
            screen.recreate()
            screen.until("restored queue") {
                findViewById<TextView>(R.id.source).text == getString(R.string.archive) &&
                    findViewById<SeekBar>(R.id.progress).progress == 9000
            }
            screen.onActivity {
                it.findViewById<View>(R.id.search).performClick()
                it.findViewById<EditText>(R.id.query).setText("no such title")
            }
            screen.until("empty search") { findViewById<View>(R.id.empty).visibility == View.VISIBLE }
            screen.onActivity { it.findViewById<EditText>(R.id.query).setText("glass") }
            screen.until("filtered song") {
                val tracks = findViewById<LinearLayout>(R.id.tracks)
                tracks.getChildAt(1).visibility == View.VISIBLE && tracks.getChildAt(0).visibility == View.GONE
            }
            screen.onActivity { it.findViewById<LinearLayout>(R.id.tracks).getChildAt(1).performClick() }
            screen.until("selected song") { findViewById<TextView>(R.id.title).text == "Glass Tide" }
        }
    }
}
