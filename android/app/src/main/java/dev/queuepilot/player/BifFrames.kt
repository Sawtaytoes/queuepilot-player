package dev.queuepilot.player

import android.graphics.BitmapFactory
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

/**
 * Fetches Plex's BIF thumbnail index at player start (never waiting for the first scrub) and
 * decodes individual frames off the main thread into a 12-frame LRU with ±2 frame prefetch.
 */
internal class BifFrames(
    private val origin: String,
    private val secret: String,
    private val partId: String,
    private val hasSdIndex: Boolean,
    private val network: ExecutorService,
    private val onReady: () -> Unit
) {
    private val main = Handler(Looper.getMainLooper())
    private val decoder = Executors.newSingleThreadExecutor()
    private val cache = object : LruCache<Int, ImageBitmap>(CACHE_SIZE) {}
    private val waiters = HashMap<Int, MutableList<(Int, ImageBitmap) -> Unit>>()

    @Volatile
    private var index: BifIndex? = null

    @Volatile
    private var isClosed: Boolean = false

    fun start() {
        if (!hasSdIndex || partId.isEmpty()) return
        network.execute {
            try {
                val bytes =
                    PlexCatalog.get(
                        PlexCatalog.url(origin, "/library/parts/$partId/indexes/sd"),
                        secret,
                        BifIndex.MAX_BYTES
                    )
                val parsed = BifIndex.parse(bytes)
                if (isClosed) return@execute
                index = parsed
                Log.i(LOG_TAG, "BIF ready frames=${parsed.frameCount()}")
                main.post { if (!isClosed) onReady() }
            } catch (error: Exception) {
                Log.w(LOG_TAG, "BIF load failed", error)
                // No thumbnails: the timeline bubble still shows the timestamp.
            }
        }
    }

    fun isReady(): Boolean = index != null

    fun frameCount(): Int = index?.frameCount() ?: 0

    fun frameNumberAt(positionMs: Long): Int = index?.frameAt(positionMs) ?: -1

    /**
     * Returns the cached bitmap for [positionMs] if already decoded, or triggers an async decode
     * (plus ±2 neighbors) and invokes [onDecoded] on the main thread when ready.
     */
    fun frameAt(positionMs: Long, onDecoded: (Int, ImageBitmap) -> Unit): ImageBitmap? {
        val bif = index ?: return null
        val frame = bif.frameAt(positionMs)
        synchronized(cache) {
            cache.get(frame)?.let {
                prefetch(bif, frame)
                return it
            }
        }
        decode(bif, frame, onDecoded)
        prefetch(bif, frame)
        return null
    }

    private fun prefetch(bif: BifIndex, center: Int) {
        for (offset in PREFETCH_OFFSETS) {
            val neighbor = center + offset
            if (neighbor in 0 until bif.frameCount()) decode(bif, neighbor, null)
        }
    }

    private fun decode(bif: BifIndex, frame: Int, onDecoded: ((Int, ImageBitmap) -> Unit)?) {
        if (isClosed) return
        synchronized(cache) {
            cache.get(frame)?.let { existing ->
                if (onDecoded != null) main.post { if (!isClosed) onDecoded(frame, existing) }
                return
            }
            val list = waiters[frame]
            if (list != null) {
                if (onDecoded != null) list.add(onDecoded)
                return
            }
            val created = ArrayList<(Int, ImageBitmap) -> Unit>()
            if (onDecoded != null) created.add(onDecoded)
            waiters[frame] = created
        }
        decoder.execute {
            try {
                if (isClosed) return@execute
                val raw =
                    BitmapFactory.decodeByteArray(
                        bif.data(),
                        bif.frameOffset(frame),
                        bif.frameLength(frame)
                    )
                val image = raw?.asImageBitmap()
                val pending = synchronized(cache) {
                    if (image != null && !isClosed) cache.put(frame, image)
                    waiters.remove(frame)
                }
                if (image != null && pending != null && !isClosed) {
                    main.post {
                        if (!isClosed) {
                            for (cb in pending) cb(frame, image)
                        }
                    }
                }
            } catch (_: Exception) {
                synchronized(cache) { waiters.remove(frame) }
            }
        }
    }

    fun close() {
        isClosed = true
        decoder.shutdownNow()
        synchronized(cache) {
            cache.evictAll()
            waiters.clear()
        }
        index = null
    }

    companion object {
        private const val LOG_TAG = "QueuePilotQueues"
        private const val CACHE_SIZE = 12
        private val PREFETCH_OFFSETS = intArrayOf(-1, 1, -2, 2)
    }
}
