package com.yazboz.sakiplayer

import android.Manifest
import android.content.ComponentName
import android.content.pm.PackageManager
import androidx.media3.common.MediaItem
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaBrowser
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.common.util.concurrent.ListenableFuture
import com.yazboz.sakiplayer.playback.PlaybackService
import java.util.concurrent.TimeUnit
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Android Auto'nun kullandığı MediaLibraryService protokolünü emülatörde
 * doğrular: kök/klasör gözatma, şarkı meta verisi, arama ve tek şarkı
 * seçildiğinde son görüntülenen listenin sırasının kurulması.
 *
 * MediaController çağrıları uygulama ana iş parçacığından yapılmalıdır; test
 * gövdesi ayrı iş parçacığında çalıştığı için çağrılar [onMain] ile sarılır,
 * future sonuçları ise ana iş parçacığını bloklamadan burada beklenir.
 */
@RunWith(AndroidJUnit4::class)
class AutoBrowseTest {

    private lateinit var browser: MediaBrowser
    private lateinit var browserFuture: ListenableFuture<MediaBrowser>

    @Before
    fun setUp() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        if (context.checkSelfPermission(Manifest.permission.READ_MEDIA_AUDIO) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            instrumentation.uiAutomation.grantRuntimePermission(
                context.packageName,
                Manifest.permission.READ_MEDIA_AUDIO,
            )
        }
        val token = SessionToken(context, ComponentName(context, PlaybackService::class.java))
        browserFuture = MediaBrowser.Builder(context, token).buildAsync()
        browser = browserFuture.get(20, TimeUnit.SECONDS)
    }

    @After
    fun tearDown() {
        if (::browser.isInitialized) {
            runCatching {
                onMain {
                    browser.pause()
                    browser.clearMediaItems()
                }
            }
        }
        if (::browserFuture.isInitialized) {
            runCatching { onMain { MediaController.releaseFuture(browserFuture) } }
        }
    }

    @Test
    fun rootExposesAllSections() {
        val root = onMain { browser.getLibraryRoot(null) }.get(15, TimeUnit.SECONDS)
        assertEquals(LibraryResult.RESULT_SUCCESS, root.resultCode)
        val rootItem = requireNotNull(root.value)
        assertEquals("root", rootItem.mediaId)
        assertTrue(rootItem.mediaMetadata.isBrowsable == true)

        val ids = children("root", 100).map { it.mediaId }
        assertTrue(
            "Kök bölümleri eksik: $ids",
            ids.containsAll(
                listOf("songs", "artists", "albums", "playlists", "favorites", "recent"),
            ),
        )
    }

    @Test
    fun songsArePlayableTracksAndLookupWorks() {
        val items = songs()
        val first = items.first()
        assertTrue(first.mediaMetadata.isPlayable == true)
        assertFalse(first.mediaMetadata.isBrowsable == true)
        assertTrue(first.mediaId.toLongOrNull() != null)
        assertNotNull("Albüm kapağı URI'si yok", first.mediaMetadata.artworkUri)

        val lookup = onMain { browser.getItem(first.mediaId) }.get(15, TimeUnit.SECONDS)
        assertEquals(LibraryResult.RESULT_SUCCESS, lookup.resultCode)
        assertEquals(first.mediaId, lookup.value?.mediaId)
    }

    @Test
    fun artistAndAlbumNodesOpenTrackLists() {
        val artists = children("artists", 100)
        assertTrue(artists.isNotEmpty())
        assertTrue(artists.first().mediaId.startsWith("artist:"))
        assertTrue(children(artists.first().mediaId, 500).isNotEmpty())

        val albums = children("albums", 100)
        assertTrue(albums.isNotEmpty())
        assertTrue(albums.first().mediaId.startsWith("album:"))
        assertTrue(children(albums.first().mediaId, 500).isNotEmpty())

        val playlists = children("playlists", 100)
        playlists.firstOrNull()?.let { playlist ->
            assertTrue(playlist.mediaId.startsWith("playlist:"))
            children(playlist.mediaId, 500)
        }
    }

    @Test
    fun searchReturnsMatchingTracks() {
        val first = songs().first()
        val title = first.mediaMetadata.title?.toString().orEmpty()
        val query = title.split(' ').firstOrNull()?.takeIf { it.isNotBlank() } ?: title
        assertTrue("Arama sorgusu üretilemedi", query.isNotBlank())

        val search = onMain { browser.search(query, null) }.get(15, TimeUnit.SECONDS)
        assertEquals(LibraryResult.RESULT_SUCCESS, search.resultCode)
        val results = onMain { browser.getSearchResult(query, 0, 200, null) }
            .get(15, TimeUnit.SECONDS)
            .value
            .orEmpty()
        assertTrue(
            "\"$query\" aramasında ${first.mediaId} bulunamadı",
            results.any { it.mediaId == first.mediaId },
        )
    }

    @Test
    fun selectingTrackBuildsQueueFromBrowsedSongs() {
        val items = songs()
        assertTrue("En az iki şarkı gerekli", items.size >= 2)

        // Bağlamı tazele: başka testler browseContext'i değiştirmiş olabilir.
        children("songs", 1000)

        val target = items[1]
        onMain { browser.setMediaItem(target) }

        val deadline = System.currentTimeMillis() + 15_000
        while (System.currentTimeMillis() < deadline) {
            val count = onMain { browser.mediaItemCount }
            val index = onMain { browser.currentMediaItemIndex }
            if (count == items.size && index == 1) break
            Thread.sleep(200)
        }

        assertEquals(items.size, onMain { browser.mediaItemCount })
        assertEquals(1, onMain { browser.currentMediaItemIndex })
        val current = onMain { browser.currentMediaItem }
        assertEquals(target.mediaId, current?.mediaId)
        assertNotNull("URI çözülmemiş", current?.localConfiguration?.uri)
        onMain { browser.pause() }
    }

    private fun songs(): List<MediaItem> {
        val deadline = System.currentTimeMillis() + 25_000
        while (System.currentTimeMillis() < deadline) {
            val items = children("songs", 1000)
            if (items.isNotEmpty()) return items
            Thread.sleep(500)
        }
        fail("Kütüphane 25 sn içinde yüklenmedi")
        return emptyList()
    }

    private fun children(parentId: String, pageSize: Int): List<MediaItem> =
        onMain { browser.getChildren(parentId, 0, pageSize, null) }
            .get(15, TimeUnit.SECONDS)
            .value
            .orEmpty()

    /** MediaController/MediaBrowser çağrılarını uygulama ana iş parçacığında çalıştırır. */
    private fun <T> onMain(block: () -> T): T {
        val holder = arrayOfNulls<Any?>(1)
        var failure: Throwable? = null
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            try {
                holder[0] = block()
            } catch (t: Throwable) {
                failure = t
            }
        }
        failure?.let { throw it }
        @Suppress("UNCHECKED_CAST")
        return holder[0] as T
    }
}
