package com.powerfin.bridge.provider

import com.powerfin.bridge.data.AppConfig
import com.powerfin.bridge.data.TrackEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class PlaybackSessionManagerTest {

    private fun track(
        id: String,
        trackNum: Int,
        albumId: String = "alb-1",
        durationMs: Long = 180_000L,
        isCached: Boolean = false
    ) = TrackEntity(
        id = id,
        title = "Track $trackNum",
        artist = "Artist",
        albumArtist = "Artist",
        album = "Album",
        albumId = albumId,
        genre = "",
        trackNumber = trackNum,
        discNumber = 1,
        year = 2026,
        durationMs = durationMs,
        bitrate = 128_000,
        sizeBytes = 3_000_000L,
        container = "mp3",
        mimeType = "audio/mpeg",
        fileName = "$trackNum. Track $trackNum.mp3",
        isFavorite = false,
        playCount = 0,
        hasCover = false,
        hasLyrics = false,
        lyrics = null,
        modifiedMs = 1_700_000_000_000L,
        isCached = isCached
    )

    private fun configuredAppConfig(precacheNextCount: Int = 2) = AppConfig(
        serverHost = "music.example.com",
        userId = "user-1",
        accessToken = "tok-1",
        precacheNextCount = precacheNextCount
    )

    @Test
    fun duplicateGetUrlAndRapidSkipsOnlyScrobbleAndPrecacheFinalTrack() {
        val albumTracks = listOf(
            track("t1", 1, isCached = true),
            track("t2", 2, isCached = false),
            track("t3", 3, isCached = true),
            track("t4", 4, isCached = false),
            track("t5", 5, isCached = false)
        )
        val scrobbled = CopyOnWriteArrayList<String>()
        val downloaded = CopyOnWriteArrayList<String>()
        val scrobbleLatch = CountDownLatch(1)
        val downloadLatch = CountDownLatch(2)

        val backend = object : PlaybackSessionManager.Backend {
            override fun loadConfig(): AppConfig = configuredAppConfig(precacheNextCount = 2)
            override fun isNetworkAvailable(): Boolean = true
            override fun getTracksInAlbum(albumId: String): List<TrackEntity> = albumTracks
            override fun getTrackById(trackId: String): TrackEntity? = albumTracks.firstOrNull { it.id == trackId }
            override fun downloadTrackToCache(track: TrackEntity): Boolean {
                downloaded.add(track.id)
                downloadLatch.countDown()
                return true
            }

            override fun scrobblePlayed(config: AppConfig, trackId: String) {
                scrobbled.add(trackId)
                scrobbleLatch.countDown()
            }
        }

        val manager = PlaybackSessionManager(
            backend = backend,
            scrobbleThresholdMs = 180L,
            lookaheadDebounceMs = 90L,
            duplicateRequestWindowMs = 500L
        )
        try {
            // Rapid skips: t1 -> t2 (duplicated 10ms later) -> t3 (duplicated 10ms later)
            manager.onTrackPlayRequested(albumTracks[0])
            Thread.sleep(20)
            manager.onTrackPlayRequested(albumTracks[1])
            manager.onTrackPlayRequested(albumTracks[1])
            Thread.sleep(20)
            manager.onTrackPlayRequested(albumTracks[2])
            manager.onTrackPlayRequested(albumTracks[2]) // duplicate CALL_GET_URL must be ignored

            assertTrue("Expected final track t3 to scrobble", scrobbleLatch.await(2, TimeUnit.SECONDS))
            assertTrue("Expected next 2 uncached tracks (t4, t5) to precache", downloadLatch.await(2, TimeUnit.SECONDS))
            Thread.sleep(150)

            assertEquals(listOf("t3"), scrobbled.toList())
            assertEquals(listOf("t4", "t5"), downloaded.toList())
        } finally {
            manager.shutdown()
        }
    }

    @Test
    fun pausingHaltsScrobbleUntilPlaybackResumes() {
        val t1 = track("t1", 1, isCached = true)
        val scrobbled = CopyOnWriteArrayList<String>()
        val scrobbleLatch = CountDownLatch(1)

        val backend = object : PlaybackSessionManager.Backend {
            override fun loadConfig(): AppConfig = configuredAppConfig(precacheNextCount = 0)
            override fun isNetworkAvailable(): Boolean = true
            override fun getTracksInAlbum(albumId: String): List<TrackEntity> = listOf(t1)
            override fun getTrackById(trackId: String): TrackEntity? = t1
            override fun downloadTrackToCache(track: TrackEntity): Boolean = true
            override fun scrobblePlayed(config: AppConfig, trackId: String) {
                scrobbled.add(trackId)
                scrobbleLatch.countDown()
            }
        }

        val manager = PlaybackSessionManager(
            backend = backend,
            scrobbleThresholdMs = 150L,
            lookaheadDebounceMs = 50L
        )
        try {
            manager.onTrackPlayRequested(t1)
            Thread.sleep(50)
            manager.onPowerampPausedChanged(true)

            // Wait well past threshold while paused — must NOT scrobble!
            Thread.sleep(250)
            assertTrue("Track must not scrobble while paused", scrobbled.isEmpty())

            // Resume playback — remaining ~100ms completes and scrobbles once
            manager.onPowerampPausedChanged(false)
            assertTrue("Track should scrobble after resume", scrobbleLatch.await(2, TimeUnit.SECONDS))
            assertEquals(listOf("t1"), scrobbled.toList())
        } finally {
            manager.shutdown()
        }
    }

    @Test
    fun shortTrackThresholdScalesProportionallyWithMinimumFloor() {
        assertEquals(30_000L, PlaybackSessionManager.computeScrobbleThresholdMs(180_000L, 30_000L))
        assertEquals(20_000L, PlaybackSessionManager.computeScrobbleThresholdMs(40_000L, 30_000L))
        assertEquals(10_000L, PlaybackSessionManager.computeScrobbleThresholdMs(12_000L, 30_000L))
        assertEquals(30_000L, PlaybackSessionManager.computeScrobbleThresholdMs(0L, 30_000L))
    }
}
