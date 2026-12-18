package app.qsmcore.sample

import android.content.ContentProvider
import android.content.ContentResolver
import android.content.ContentValues
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SdkSuppress
import app.qsmcore.QsmCore
import app.qsmcore.android.MediaStoreProvider
import app.qsmcore.catalog.*
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

/** In-memory MediaStore fixture. Neither device permissions nor personal files are touched. */
@RunWith(AndroidJUnit4::class)
@SdkSuppress(minSdkVersion = 29)
class DeviceLibraryTest {
    private enum class Scenario { Normal, Denied, Unmounted, MissingColumn }

    private class Fixture(val scenario: Scenario = Scenario.Normal) : ContentProvider() {
        override fun onCreate(): Boolean = true
        override fun getType(uri: Uri): String? = null
        override fun insert(uri: Uri, values: ContentValues?): Uri? = null
        override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
        override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = 0
        override fun query(
            uri: Uri, projection: Array<out String>?, selection: String?,
            selectionArgs: Array<out String>?, sortOrder: String?,
        ): Cursor {
            when (scenario) {
                Scenario.Denied -> throw SecurityException("audio access denied")
                Scenario.Unmounted -> throw IllegalArgumentException("Volume not found")
                Scenario.MissingColumn -> return MatrixCursor(arrayOf("_id"))
                Scenario.Normal -> Unit
            }
            assertEquals("10000", selectionArgs!!.single())
            return MatrixCursor(projection!!).apply {
                addRow(arrayOf<Any?>(42L, "Morning", "Azure", "Sky", 8L, 24000L, 3L))
                addRow(arrayOf<Any?>(43L, "Evening", "<unknown>", "<unknown>", null, 12000L, null))
                addRow(arrayOf<Any?>(44L, "", "", "", null, 15000L, null))
            }
        }
    }

    @Test fun providerReadsOnlyTheRequestedColumns() = runBlocking {
        val media = MediaStoreProvider.scan(ContentResolver.wrap(Fixture()), minimumDurationMs = 10000, unknownArtist = "Local")
        val core = QsmCore(listOf(media))
        val match = core.search("azure").hits.single().primary
        assertEquals(2, media.tracks.size)
        assertEquals("Local", media.tracks.last().artistText)
        assertNull(media.tracks.last().album)
        assertEquals("local:42", match.key.toString())
        assertEquals("content://media/external/audio/media/42", core.resolve(match.key).uri)
        assertEquals("Sky", core.album(MediaId("local", "8")).title)
        assertEquals("Azure", core.artist(MediaId("local", "3")).name)
        assertEquals(media.tracks, core.playlist(MediaId("local", "all")).tracks)
        assertNull(MediaStoreProvider.contentUri("invalid"))
    }

    @Test fun deniedAccessIsReported() = runBlocking {
        expectFailure(Scenario.Denied, Failure.PermissionRequired)
    }

    @Test fun distinguishesAMissingVolumeFromInvalidMediaMetadata() = runBlocking {
        expectFailure(Scenario.Unmounted, Failure.Unavailable)
        expectFailure(Scenario.MissingColumn, Failure.InvalidResponse)
    }

    private suspend fun expectFailure(scenario: Scenario, expected: Failure) {
        try {
            MediaStoreProvider.scan(ContentResolver.wrap(Fixture(scenario)))
            fail("Expected $expected")
        } catch (e: ProviderException) {
            assertEquals(expected, e.failure)
        }
    }
}
