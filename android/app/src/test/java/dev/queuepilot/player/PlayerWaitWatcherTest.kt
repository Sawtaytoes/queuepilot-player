package dev.queuepilot.player

import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.analytics.AnalyticsListener
import java.lang.reflect.Proxy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The watcher against a player that a test moves by hand. */
@androidx.media3.common.util.UnstableApi
class PlayerWaitWatcherTest {
    private var playbackState = Player.STATE_BUFFERING
    private var isListening = false
    private var timeMs = 0L
    private var task: Runnable? = null
    private val state = PlayerOsdState()
    private val none = Timeline.EMPTY
    private val time = AnalyticsListener.EventTime(0, none, 0, null, 0, none, 0, null, 0, 0)

    private val player = Proxy.newProxyInstance(
        javaClass.classLoader,
        arrayOf(ExoPlayer::class.java)
    ) { _, method, _ ->
        when (method.name) {
            "addAnalyticsListener" -> isListening = true
            "removeAnalyticsListener" -> isListening = false
            "getPlaybackState" -> return@newProxyInstance playbackState
            "getPlayWhenReady" -> return@newProxyInstance true
            "getBufferedPosition" -> return@newProxyInstance 0L
            else -> error("The watcher asked for ${method.name}")
        }
        null
    } as ExoPlayer

    private val watcher = PlayerWaitWatcher(
        player,
        state,
        object : PlayerWaitWatcher.Clock {
            override fun now() = timeMs

            override fun later(task: Runnable, delayMs: Long) {
                this@PlayerWaitWatcherTest.task = task
            }

            override fun cancel(task: Runnable) {
                this@PlayerWaitWatcherTest.task = null
            }
        }
    )

    private fun waitUntil(ms: Long) {
        timeMs = ms
        task?.run()
    }

    private fun become(newState: Int) {
        playbackState = newState
        watcher.onPlaybackStateChanged(time, newState)
    }

    private fun refuseTwice() = repeat(2) {
        watcher.onVideoLoadError(PlexDataSource.RefusedException(503))
    }

    private fun fail() {
        become(Player.STATE_IDLE)
        watcher.onFailed(true)
    }

    @Test
    fun theRingComesAfterASecondAndGoesWhenTheVideoPlays() {
        become(Player.STATE_BUFFERING)
        waitUntil(900)
        assertFalse(state.isWaiting)
        waitUntil(1_000)
        assertTrue(state.isWaiting)
        become(Player.STATE_READY)
        assertFalse(state.isWaiting)
    }

    @Test
    fun anErrorEndsTheWaitUntilTheNextTry() {
        become(Player.STATE_BUFFERING)
        waitUntil(2_000)
        fail()
        assertTrue(state.isFailed)
        assertFalse(state.isWaiting)
        watcher.onFailed(false)
        assertFalse(state.isFailed)
    }

    @Test
    fun refusalsBeforeAnErrorSayNothingAboutTheNextTry() {
        become(Player.STATE_BUFFERING)
        refuseTwice()
        waitUntil(1_000)
        assertEquals(REFUSED, state.waitingNote)
        fail()
        watcher.onFailed(false)
        become(Player.STATE_BUFFERING)
        waitUntil(3_000)
        assertTrue(state.isWaiting)
        assertEquals("", state.waitingNote)
    }

    @Test
    fun aVideoThatPlaysOrASeekForgetsTheRefusals() {
        become(Player.STATE_BUFFERING)
        refuseTwice()
        become(Player.STATE_READY)
        become(Player.STATE_BUFFERING)
        waitUntil(2_000)
        assertEquals("", state.waitingNote)
        refuseTwice()
        assertEquals(REFUSED, state.waitingNote)
        watcher.onPositionDiscontinuity(time, PLACE, PLACE, Player.DISCONTINUITY_REASON_SEEK)
        waitUntil(3_000)
        assertEquals("", state.waitingNote)
    }

    @Test
    fun aClosedWatcherLeavesNothingBehind() {
        become(Player.STATE_BUFFERING)
        waitUntil(2_000)
        fail()
        watcher.close()
        assertFalse(isListening)
        assertFalse(state.isWaiting)
        assertFalse(state.isFailed)
        assertEquals(null, task)
    }

    private companion object {
        const val REFUSED = "The media server stopped sending this video. Trying again…"
        val PLACE = Player.PositionInfo(null, 0, null, null, 0, 0, 0, -1, -1)
    }
}
