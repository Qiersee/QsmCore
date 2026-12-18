package app.qsmcore.lyrics

import org.junit.Assert.*
import org.junit.Test

class LyricsTest {
    @Test fun repeatsSortAndScaleFractions() {
        val lyrics = LyricsParser.parse("[00:01.09][01:02:555]A\n[00:00.5]B\n[ar:ignored]")
        assertEquals(listOf(500L, 1090L, 62555L), lyrics.lines.map { it.startMs })
        assertEquals(590L, lyrics.lines.first().durationMs)
        assertEquals(-1, lyrics.indexAt(499))
        assertEquals(1, lyrics.indexAt(1090))
        assertEquals(2, lyrics.indexAt(Long.MAX_VALUE))
        assertEquals(-1, Lyrics.Empty.indexAt(0))
    }

    @Test fun simultaneousLinesSelectLastAndFindNearestTranslation() {
        val lyrics = LyricsParser.parse("[00:01]a\n[00:01]b\n[00:02]c",
            translation = "[00:00.50]far\n[00:01.03]near\n[00:02.6]outside")
        assertEquals(1, lyrics.indexAt(1000))
        assertEquals(listOf("near", "near", null), lyrics.lines.map { it.translation })
    }

    @Test fun wordTimingAndSpeakerPrefixesSurviveCleaning() {
        val lyrics = LyricsParser.parse(yrc = """
            [1000,900](1000,30,0)A:(1030,200,0)la(1300,600,0)la
            [2000,1000](2000,1000,0)B:ready
            [3000,750](3000,750,0)合：go
        """.trimIndent())
        assertTrue(lyrics.isWordSynced)
        assertEquals("A" to "B", lyrics.duetSpeakers)
        assertEquals(listOf("lala", "ready", "go"), lyrics.lines.map { it.text })
        assertEquals("ready", lyrics.lines[1].words.single().text)
        val line = lyrics.lines.first()
        assertEquals(listOf(-1, 0, -1, 1, -1), listOf(1029L, 1030L, 1230L, 1300L, 1900L).map(line::wordIndexAt))
        assertTrue(LyricsParser.isEnsembleSpeaker(lyrics.lines.last().speaker!!))
    }

    @Test fun brokenWordTimestampsFallBackToLines() {
        val yrc = "[9223372036854775807,2](0,2,0)overflow\n[0,10](999999999999999999999,5,0)bad"
        val parsed = LyricsParser.parse("[00:02]ok", yrc)
        assertFalse(parsed.isWordSynced)
        assertEquals("ok", parsed.lines.single().text)
    }

    @Test fun creditsAndSectionLabelsStayVisible() {
        val lines = LyricsParser.parse("[00:01]作词：作者\n[00:02][Verse]Words\n[00:03]我说：好").lines
        assertTrue(lines.all { it.speaker == null })
    }
}
