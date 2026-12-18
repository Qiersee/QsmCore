package app.qsmcore.playback

import org.junit.Assert.*
import org.junit.Test

class ExternalSessionTest {
    private val session = ExternalSession(30_000)

    @Test fun restorePauseSeekResumeAndReleaseAreIdempotent() {
        assertNull(session.sync("a", false, 500, 1))
        assertEquals(ExternalCommand.Start("a", 500), session.sync("a", true, 500, 2))
        assertNull(session.sync("a", true, 510, 3))
        assertEquals(ExternalCommand.Pause, session.sync("a", false, 520, 4))
        assertNull(session.sync("a", false, 520, 5))
        assertEquals(ExternalCommand.Seek(7000), session.seek("a", 7000, 6))
        assertEquals(ExternalCommand.Resume("a", 7000), session.sync("a", true, 7000, 7))
        assertEquals(ExternalCommand.Stop, session.sync(null, false, 0, 8))
        assertNull(session.stop())
    }

    @Test fun switchingIgnoresLateReportsAndUnrelatedFailures() {
        session.sync("a", true, 0, 10)
        assertEquals(ExternalCommand.Start("b", 0), session.sync("b", true, 0, 20))
        assertNull(session.sample("b", PlaybackSample("a", false, 5000, at = 30), 0, 40))
        assertNull(session.sample("b", PlaybackSample("a", failed = true), 0, 40))
        assertNull(session.sample("a", PlaybackSample(failed = true), 0, 40))
        assertEquals(ExternalCommand.PauseHost, session.sample("b", PlaybackSample(failed = true), 0, 40))
    }

    @Test fun correctionUsesAgeOfSampleAndIgnoresPreSeekFeedback() {
        session.sync("a", true, 0, 10)
        session.seek("a", 5000, 20)
        assertNull(session.sample("a", PlaybackSample("a", false, 0, at = 19), 5000, 30))
        assertNull(session.sample("a", PlaybackSample("a", false, 5000, at = 21), 5000, 30))
        val state = PlaybackSample("a", false, 6200, at = 100)
        assertEquals(ExternalCommand.AlignHost(6450), session.sample("a", state, 2000, 350))
        assertNull(session.sample("a", state, 2000, 351))
    }

    @Test fun timeoutTriesOnceThenStallsAtLastConfirmedPosition() {
        session.sync("a", true, 1000, 10)
        session.sample("a", PlaybackSample("a", false, 2000, at = 1000), 2000, 1000)
        assertNull(session.check("a", 10999))
        assertEquals(ExternalCommand.Reload("a", 2000), session.check("a", 11000))
        assertNull(session.check("a", 40999))
        assertEquals(ExternalCommand.Stall(2000), session.check("a", 41000))
        session.sync("a", false, 2000, 41000)
        assertNull(session.check("a", 80000))
    }

    @Test fun unmonitoredEnginesMayConfirmAlternateIdsButNeverAutoReload() {
        val external = ExternalSession()
        external.sync("a", true, 0, 1)
        val sample = PlaybackSample("regional", false, 5000, 5050, 10)
        assertNull(external.sample("a", sample, 0, 100))
        assertEquals(ExternalCommand.AlignHost(5050), external.sample("a", sample, 0, 100, "a"))
        assertNull(external.check("a", 500000))
    }
}
