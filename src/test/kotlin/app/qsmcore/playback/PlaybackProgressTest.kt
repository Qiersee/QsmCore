package app.qsmcore.playback

import app.qsmcore.playback.PlaybackProgress.Action
import org.junit.Assert.*
import org.junit.Test

class PlaybackProgressTest {
    @Test fun frozenSamplesDoNotHideStall() {
        val p = PlaybackProgress()
        p.start(10, 45000)
        assertFalse(p.sample(15, 1000))
        assertTrue(p.sample(100, 45100))
        assertFalse(p.sample(8000, 45100))
        assertEquals(Action.WAIT, p.check(10099, 30000))
        assertEquals(Action.RELOAD, p.check(10100, 30000))
        assertEquals(45100L, p.position)
        assertFalse(p.sample(9500, 49000))
        assertEquals(Action.PAUSE, p.check(40100, 30000))
    }

    @Test fun newTrackResetsRecoveryBudget() {
        val p = PlaybackProgress()
        p.start(1, 0)
        assertEquals(Action.RELOAD, p.check(45001, 45000))
        p.start(46000, 0)
        assertFalse(p.sample(45999, 30000))
        assertEquals(Action.RELOAD, p.check(91000, 45000))
    }

    @Test fun seekIgnoresOldAndInvalidReports() {
        val p = PlaybackProgress()
        p.start(2000, 60000)
        assertFalse(p.sample(1999, 5000))
        assertFalse(p.sample(2100, -1))
        assertFalse(p.sample(2200, 5000))
        assertEquals(60000L, p.position)
        assertTrue(p.sample(2300, 60200))
    }

    @Test fun stablePlaybackAllowsAnotherRecovery() {
        val p = PlaybackProgress()
        p.start(0, 0)
        assertEquals(Action.RELOAD, p.check(30000, 30000))
        for (i in 1L..31L) assertTrue(p.sample(30000 + i * 1000, i * 1000))
        assertEquals(Action.RELOAD, p.check(71000, 30000))
    }
}