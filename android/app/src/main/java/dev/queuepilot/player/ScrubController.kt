package dev.queuepilot.player

/**
 * Pure scrub state machine for instant D-pad skips and accelerated hold-scrubbing.
 *
 * - A tap while hidden computes the next target from the active burst's pending target (within
 *   [BURST_WINDOW_MS]), clamps to `[floorMs, ceilingMs]`, and tells the caller to seek immediately.
 * - A held repeat advances [pendingTargetMs] at escalating speeds (x2 to x32) without seeking on
 *   every repeat; releasing the key commits one seek.
 * - Changing direction resets the acceleration tier back to x2.
 * - While the timeline itself has focus, taps accumulate in [pendingTargetMs] without immediate
 *   seek and commit after idle or on OK, or cancel on Back.
 */
internal class ScrubController(private val clockMs: () -> Long = { System.currentTimeMillis() }) {
    data class Snapshot(
        val isScrubbing: Boolean,
        val isHolding: Boolean,
        val originMs: Long,
        val targetMs: Long,
        val deltaMs: Long,
        val speedLabel: String
    )

    data class Bounds(val durationMs: Long, val floorMs: Long = 0L, val endMs: Long = -1L) {
        val minMs: Long get() = maxOf(0L, floorMs)
        val maxMs: Long
            get() {
                val cap = if (endMs >= 0L) endMs else durationMs
                return maxOf(minMs, cap)
            }
    }

    var isScrubbing: Boolean = false
        private set
    var isHolding: Boolean = false
        private set
    var originMs: Long = 0L
        private set
    var pendingTargetMs: Long = 0L
        private set
    var speedLabel: String = ""
        private set

    private var lastEventMs: Long = -1L
    private var holdStartMs: Long = -1L
    private var lastHoldTickMs: Long = -1L
    private var holdDirection: Int = 0

    /**
     * Handles a single tap (repeatCount == 0). [direction] is -1 for back or +1 for forward.
     * Returns the clamped target position in milliseconds.
     */
    fun tap(direction: Int, stepMs: Long, currentPositionMs: Long, bounds: Bounds): Long {
        val now = clockMs()
        val isInBurst = isScrubbing && lastEventMs >= 0L && (now - lastEventMs) <= BURST_WINDOW_MS
        val base =
            if (isInBurst) {
                pendingTargetMs
            } else {
                originMs = clamp(currentPositionMs, bounds)
                originMs
            }
        val target = clamp(base + direction * stepMs, bounds)
        isScrubbing = true
        isHolding = false
        pendingTargetMs = target
        speedLabel = ""
        lastEventMs = now
        holdStartMs = -1L
        lastHoldTickMs = -1L
        holdDirection = 0
        return target
    }

    /**
     * Handles a held repeat event (repeatCount >= 1). [direction] is -1 for back or +1 for forward.
     * Returns the updated preview target without committing a seek.
     */
    fun holdRepeat(direction: Int, currentPositionMs: Long, bounds: Bounds): Long {
        val now = clockMs()
        if (!isScrubbing) {
            originMs = clamp(currentPositionMs, bounds)
            pendingTargetMs = originMs
            isScrubbing = true
        }
        if (!isHolding || holdDirection != direction) {
            isHolding = true
            holdDirection = direction
            holdStartMs = now
            lastHoldTickMs = now
        }
        val heldMs = maxOf(0L, now - holdStartMs)
        val dtMs = maxOf(MIN_TICK_MS, minOf(MAX_TICK_MS, now - lastHoldTickMs))
        lastHoldTickMs = now
        lastEventMs = now
        val tier = tierFor(heldMs, bounds.durationMs)
        speedLabel = tier.label
        val advanceMs = (tier.speedSecPerSec * dtMs).toLong()
        pendingTargetMs = clamp(pendingTargetMs + direction * advanceMs, bounds)
        return pendingTargetMs
    }

    /** Finishes a hold or timeline scrub and returns the target to seek to, or null if inactive. */
    fun commit(): Long? {
        if (!isScrubbing) return null
        val target = pendingTargetMs
        isHolding = false
        holdDirection = 0
        holdStartMs = -1L
        lastHoldTickMs = -1L
        speedLabel = ""
        lastEventMs = clockMs()
        return target
    }

    /** Cancels an uncommitted scrub and returns the starting position, or null if inactive. */
    fun cancel(): Long? {
        if (!isScrubbing) return null
        val start = originMs
        reset()
        return start
    }

    /** Clears active scrub state once the seek overlay hides. */
    fun reset() {
        isScrubbing = false
        isHolding = false
        originMs = 0L
        pendingTargetMs = 0L
        speedLabel = ""
        lastEventMs = -1L
        holdStartMs = -1L
        lastHoldTickMs = -1L
        holdDirection = 0
    }

    fun snapshot(): Snapshot = Snapshot(
        isScrubbing = isScrubbing,
        isHolding = isHolding,
        originMs = originMs,
        targetMs = pendingTargetMs,
        deltaMs = pendingTargetMs - originMs,
        speedLabel = speedLabel
    )

    data class Tier(val label: String, val speedSecPerSec: Double)

    companion object {
        const val BURST_WINDOW_MS: Long = 800L
        private const val MIN_TICK_MS: Long = 40L
        private const val MAX_TICK_MS: Long = 250L

        fun tierFor(heldMs: Long, durationMs: Long): Tier = when {
            heldMs < 1_500L -> Tier("2×", 20.0)

            heldMs < 3_000L -> Tier("4×", 40.0)

            heldMs < 4_500L -> Tier("8×", 80.0)

            heldMs < 6_000L -> Tier("16×", 160.0)

            else -> {
                val durationSec = maxOf(0.0, durationMs / 1000.0)
                Tier("32×", maxOf(320.0, durationSec / 20.0))
            }
        }

        fun clamp(positionMs: Long, bounds: Bounds): Long =
            positionMs.coerceIn(bounds.minMs, bounds.maxMs)
    }
}
