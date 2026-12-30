package com.powerfin.bridge.provider

import com.powerfin.bridge.cache.TrackCacheManager
import com.powerfin.bridge.data.AppConfig
import com.powerfin.bridge.data.PowerfinDatabase
import com.powerfin.bridge.data.TrackEntity
import com.powerfin.bridge.network.JellyfinApiClient
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong

/**
 * Drives exact-track-ID Jellyfin scrobbling and debounced lookahead album pre-caching directly
 * from `CALL_GET_URL` + Poweramp's dynamic `STATUS_CHANGED` pause state inside `:provider`.
 *
 * Why this replaces the old static manifest `TRACK_CHANGED` BroadcastReceiver:
 * 1. Eliminates the duplicate "Powerfin" row in Poweramp's Settings -> About -> Add-ons list
 *    (Poweramp adds one row per `PowerampTrackProvider` AND one row per `TRACK_CHANGED` receiver
 *    without deduplicating by package).
 * 2. Uses exact Jellyfin `track.id` instead of fragile `title + artist` string matching.
 * 3. Scrobbles accurately after 30s of unpaused playback (including the final track in a session)
 *    while cancelling cleanly if the user pauses or skips early.
 * 4. Debounces rapid track skipping before pre-caching the next N uncached album tracks and
 *    reuses `:provider`'s warm pooled HTTP client without cross-process WorkManager contention.
 */
class PlaybackSessionManager internal constructor(
    private val backend: Backend,
    private val scheduler: ScheduledExecutorService = Executors.newSingleThreadScheduledExecutor { r ->
        Thread(r, "powerfin-session-timer").apply { isDaemon = true }
    },
    private val workExecutor: ScheduledExecutorService = Executors.newSingleThreadScheduledExecutor { r ->
        Thread(r, "powerfin-lookahead-worker").apply { isDaemon = true }
    },
    private val clockMs: () -> Long = { System.currentTimeMillis() },
    private val scrobbleThresholdMs: Long = DEFAULT_SCROBBLE_THRESHOLD_MS,
    private val lookaheadDebounceMs: Long = DEFAULT_LOOKAHEAD_DEBOUNCE_MS,
    private val duplicateRequestWindowMs: Long = DEFAULT_DUPLICATE_WINDOW_MS
) {
    constructor(
        db: PowerfinDatabase,
        cacheManager: TrackCacheManager,
        api: JellyfinApiClient
    ) : this(backend = AndroidBackend(db, cacheManager, api))

    internal interface Backend {
        fun loadConfig(): AppConfig
        fun isNetworkAvailable(): Boolean
        fun getTracksInAlbum(albumId: String): List<TrackEntity>
        fun getTrackById(trackId: String): TrackEntity?
        fun downloadTrackToCache(track: TrackEntity): Boolean
        fun scrobblePlayed(config: AppConfig, trackId: String)
    }

    private class AndroidBackend(
        private val db: PowerfinDatabase,
        private val cacheManager: TrackCacheManager,
        private val api: JellyfinApiClient
    ) : Backend {
        override fun loadConfig(): AppConfig = db.loadConfig()
        override fun isNetworkAvailable(): Boolean = cacheManager.isNetworkAvailable()
        override fun getTracksInAlbum(albumId: String): List<TrackEntity> = db.getTracksInAlbum(albumId)
        override fun getTrackById(trackId: String): TrackEntity? = db.getTrackById(trackId)
        override fun downloadTrackToCache(track: TrackEntity): Boolean = cacheManager.downloadTrackToForeverCache(track)
        override fun scrobblePlayed(config: AppConfig, trackId: String) = api.scrobblePlayed(config, trackId)
    }

    private val lock = Any()
    private val generation = AtomicLong(0L)

    private var activeTrack: TrackEntity? = null
    private var lastRequestedTrackId: String? = null
    private var lastRequestedAtMs: Long = 0L
    private var accumulatedPlayMs: Long = 0L
    private var resumedAtMs: Long = 0L
    @Volatile
    private var isPaused: Boolean = false
    private var scrobbledCurrentPlay: Boolean = false
    private var scrobbleFuture: ScheduledFuture<*>? = null
    private var lookaheadFuture: ScheduledFuture<*>? = null

    /**
     * Called from `PowerfinDocumentsProvider.handleGetUrl()` whenever Poweramp starts or
     * gaplessly pre-opens a Powerfin track.
     */
    fun onTrackPlayRequested(track: TrackEntity) {
        val now = clockMs()
        val gen: Long
        val threshold: Long
        synchronized(lock) {
            // Poweramp occasionally calls CALL_GET_URL twice within ~15ms for the same track.
            if (track.id == lastRequestedTrackId &&
                (now - lastRequestedAtMs) in 0L..duplicateRequestWindowMs &&
                !isPaused
            ) {
                return
            }

            scrobbleFuture?.cancel(false)
            lookaheadFuture?.cancel(false)
            scrobbleFuture = null
            lookaheadFuture = null

            gen = generation.incrementAndGet()
            activeTrack = track
            lastRequestedTrackId = track.id
            lastRequestedAtMs = now
            accumulatedPlayMs = 0L
            resumedAtMs = now
            isPaused = false
            scrobbledCurrentPlay = false
            threshold = computeScrobbleThresholdMs(track.durationMs, scrobbleThresholdMs)

            scrobbleFuture = scheduler.schedule(
                { evaluateScrobble(gen, track.id, threshold) },
                threshold,
                TimeUnit.MILLISECONDS
            )
            lookaheadFuture = scheduler.schedule(
                { enqueueLookaheadForTrack(gen, track) },
                lookaheadDebounceMs,
                TimeUnit.MILLISECONDS
            )
        }
    }

    /**
     * Called from `PlaybackBridgeService`'s dynamic Poweramp `STATUS_CHANGED` receiver so paused
     * tracks do not accumulate scrobble time or kick off background lookahead downloads.
     */
    fun onPowerampPausedChanged(paused: Boolean) {
        val now = clockMs()
        synchronized(lock) {
            val current = activeTrack ?: return
            if (paused == isPaused) return

            if (paused) {
                accumulatedPlayMs += (now - resumedAtMs).coerceAtLeast(0L)
                isPaused = true
                scrobbleFuture?.cancel(false)
                scrobbleFuture = null
            } else {
                isPaused = false
                resumedAtMs = now
                if (!scrobbledCurrentPlay) {
                    val threshold = computeScrobbleThresholdMs(current.durationMs, scrobbleThresholdMs)
                    val remaining = (threshold - accumulatedPlayMs).coerceAtLeast(0L)
                    val gen = generation.get()
                    scrobbleFuture?.cancel(false)
                    scrobbleFuture = scheduler.schedule(
                        { evaluateScrobble(gen, current.id, threshold) },
                        remaining,
                        TimeUnit.MILLISECONDS
                    )
                }
            }
        }
    }

    fun shutdown() {
        synchronized(lock) {
            generation.incrementAndGet()
            scrobbleFuture?.cancel(false)
            lookaheadFuture?.cancel(false)
            scrobbleFuture = null
            lookaheadFuture = null
        }
        scheduler.shutdownNow()
        workExecutor.shutdownNow()
    }

    private fun evaluateScrobble(expectedGen: Long, trackId: String, thresholdMs: Long) {
        val shouldScrobble: Boolean
        synchronized(lock) {
            if (generation.get() != expectedGen || isPaused || scrobbledCurrentPlay) {
                return
            }
            val playedMs = accumulatedPlayMs + (clockMs() - resumedAtMs).coerceAtLeast(0L)
            if (playedMs < thresholdMs) {
                val remaining = (thresholdMs - playedMs).coerceAtLeast(10L)
                scrobbleFuture = scheduler.schedule(
                    { evaluateScrobble(expectedGen, trackId, thresholdMs) },
                    remaining,
                    TimeUnit.MILLISECONDS
                )
                return
            }
            scrobbledCurrentPlay = true
            scrobbleFuture = null
            shouldScrobble = true
        }

        if (shouldScrobble) {
            workExecutor.execute {
                runCatching {
                    val config = backend.loadConfig()
                    if (config.isConfigured && backend.isNetworkAvailable()) {
                        backend.scrobblePlayed(config, trackId)
                    }
                }
            }
        }
    }

    private fun enqueueLookaheadForTrack(expectedGen: Long, currentTrack: TrackEntity) {
        synchronized(lock) {
            if (generation.get() != expectedGen || isPaused) return
            lookaheadFuture = null
        }

        workExecutor.execute {
            runCatching {
                if (generation.get() != expectedGen) return@execute
                val config = backend.loadConfig()
                if (!config.isConfigured || !backend.isNetworkAvailable()) return@execute

                val lookahead = config.precacheNextCount.coerceIn(0, 5)
                if (lookahead <= 0) return@execute

                val albumTracks = backend.getTracksInAlbum(currentTrack.albumId)
                val currentIdx = albumTracks.indexOfFirst { it.id == currentTrack.id }
                if (currentIdx < 0) return@execute

                val toCache = albumTracks
                    .drop(currentIdx + 1)
                    .take(lookahead)
                    .filter { !it.isCached }

                for (candidate in toCache) {
                    if (generation.get() != expectedGen || isPaused || !backend.isNetworkAvailable()) {
                        break
                    }
                    val fresh = backend.getTrackById(candidate.id) ?: candidate
                    if (!fresh.isCached) {
                        backend.downloadTrackToCache(fresh)
                    }
                }
            }
        }
    }

    companion object {
        const val DEFAULT_SCROBBLE_THRESHOLD_MS = 30_000L
        const val DEFAULT_LOOKAHEAD_DEBOUNCE_MS = 2_000L
        const val DEFAULT_DUPLICATE_WINDOW_MS = 5_000L
        private const val MIN_SHORT_TRACK_SCROBBLE_MS = 10_000L

        internal fun computeScrobbleThresholdMs(trackDurationMs: Long, defaultThresholdMs: Long): Long {
            if (trackDurationMs <= 0L) return defaultThresholdMs
            val halfDuration = trackDurationMs / 2L
            return minOf(defaultThresholdMs, maxOf(MIN_SHORT_TRACK_SCROBBLE_MS, halfDuration))
        }
    }
}
