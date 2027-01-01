package com.amuseic.app.ui.player.lyrics

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.round
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

internal val YouLyScrollEasing = CubicBezierEasing(0.41f, 0f, 0.12f, 0.99f)
internal val YouLyClickSeekEasing = CubicBezierEasing(0.4f, 0.1f, 0f, 1f)

internal const val YOULY_FORCED_SCROLL_MS = 420
internal const val YOULY_CLICK_SEEK_FLIP_MS = 380L
internal const val YOULY_ZETA_DEFAULT = 0.78f
internal const val YOULY_ZETA_TIGHT = 0.85f
internal const val YOULY_ZETA_WIDE = 0.73f

private const val MAX_STAGGER_STEPS = 12
private const val SUPPRESS_TAIL_MS = 250L
private const val DEFAULT_FLIP_DURATION_MS = 400L
private const val MIN_FLIP_DISTANCE_PX = 0.5f
private const val SHIFT_RING = 32

private val springCache = LinkedHashMap<Long, YouLySpring>(64)
private val springCacheLock = Any()

internal fun youLySpringFor(
    durationMs: Long,
    zeta: Float = YOULY_ZETA_DEFAULT,
    isClickSeek: Boolean = false,
): YouLySpring {
    val durKey = ((durationMs.coerceAtLeast(1L) + 5L) / 10L * 10L).toInt().coerceAtLeast(10)
    val clampedZeta = round(zeta.coerceIn(0.3f, 0.97f) * 50f) / 50f
    val zetaKey = (clampedZeta * 100f).roundToInt()
    val clickBit = if (isClickSeek) 1L else 0L
    val cacheKey = (clickBit shl 32) or (durKey.toLong() shl 16) or (zetaKey.toLong() and 0xFFFFL)
    synchronized(springCacheLock) {
        springCache.remove(cacheKey)?.let {
            springCache[cacheKey] = it
            return it
        }
        if (springCache.size >= 64) {
            val eldest = springCache.entries.iterator()
            if (eldest.hasNext()) {
                eldest.next()
                eldest.remove()
            }
        }
        return YouLySpring(
            peakMs = durKey.toFloat(),
            zeta = clampedZeta,
            isClickSeek = isClickSeek,
        ).also { springCache[cacheKey] = it }
    }
}

internal class YouLySpring(
    private val peakMs: Float,
    zeta: Float = YOULY_ZETA_DEFAULT,
    settleRatio: Float = 1.5f,
    private val isClickSeek: Boolean = false,
) {
    private val tailMs = if (isClickSeek) 0f else peakMs * settleRatio
    private val peakValue: Float
    val totalMs: Float = peakMs + tailMs

    init {
        if (isClickSeek) {
            peakValue = 1f
        } else {
            val peakS = peakMs / 1000.0
            val omegaD = PI / peakS
            val omega0 = omegaD / sqrt(1.0 - zeta * zeta)
            val decayRate = zeta * omega0
            val pv = 1.0 - exp(-decayRate * peakS) * (cos(omegaD * peakS) + (decayRate / omegaD) * sin(omegaD * peakS))
            peakValue = pv.toFloat()
        }
    }

    fun value(tMs: Float): Float =
        when {
            tMs <= 0f -> 0f
            tMs >= totalMs -> 1f
            isClickSeek -> YouLyClickSeekEasing.transform((tMs / peakMs).coerceIn(0f, 1f))
            tMs < peakMs -> peakValue * YouLyScrollEasing.transform(tMs / peakMs)
            else -> {
                val u = (tMs - peakMs) / tailMs
                1f + (peakValue - 1f) * 0.5f * (1f + cos(PI.toFloat() * u))
            }
        }
}

/**
 * YouLy+ stagger calculator using Metrolist's prefix-sum line index array
 * and YouLy+'s tapered Apple-Music stagger delay curve.
 */
internal class YouLyScrollStagger(
    private val scrollingDown: Boolean,
    private val referenceIndex: Int,
    val durationMs: Long,
    private val linesBefore: IntArray,
    private val staggerAfterIndex: Int = referenceIndex,
    val zeta: Float = YOULY_ZETA_DEFAULT,
    val isClickSeek: Boolean = false,
    private val relaxScroll: Boolean = false,
    private val maxSteps: Int = MAX_STAGGER_STEPS,
    private val zeroDelay: Boolean = false,
) {
    fun delayMs(index: Int): Float {
        if (zeroDelay) return 0f
        val s = steps(index)
        if (s <= 0) return 0f
        val baseMs = if (relaxScroll) 32f else 25f
        val k = min(s, 4).toFloat()
        var d = round((baseMs * 0.25f) * (5f * k - (k * (k + 1f)) * 0.5f))
        if (s > 4) {
            d += (s - 4) * (if (relaxScroll) 16f else 12f)
        }
        if (!scrollingDown && relaxScroll) {
            d = round(d * 0.5f)
        }
        return d
    }

    fun maxDelayMs(): Float {
        if (zeroDelay) return 0f
        val baseMs = if (relaxScroll) 32f else 25f
        val k = min(maxSteps, 4).toFloat()
        var d = round((baseMs * 0.25f) * (5f * k - (k * (k + 1f)) * 0.5f))
        if (maxSteps > 4) {
            d += (maxSteps - 4) * (if (relaxScroll) 16f else 12f)
        }
        return d
    }

    private fun steps(index: Int): Int {
        val last = linesBefore.size - 1
        if (last < 0) return 0
        val raw =
            if (scrollingDown) {
                if (index <= staggerAfterIndex) {
                    0
                } else {
                    linesBefore[(index + 1).coerceAtMost(last)] -
                        linesBefore[(staggerAfterIndex + 1).coerceIn(0, last)]
                }
            } else {
                if (index >= referenceIndex) {
                    0
                } else {
                    linesBefore[(referenceIndex + 1).coerceAtMost(last)] -
                        linesBefore[(index + 1).coerceAtMost(last)]
                }
            }
        return raw.coerceIn(0, maxSteps)
    }
}

internal fun buildYouLyLinesBefore(
    items: List<MeasuredLineLayout>,
    hasFooter: Boolean = false,
): IntArray {
    val extra = if (hasFooter) 1 else 0
    val out = IntArray(items.size + 1 + extra)
    for (i in items.indices) {
        out[i + 1] = out[i] + if (!items[i].line.isGap && !items[i].line.isMetadata) 1 else 0
    }
    if (hasFooter) {
        out[items.size + 1] = out[items.size] + 1
    }
    return out
}

internal class YouLyItemFlip {
    var lastTop = Float.NaN
    var lastIndex = 0
    var stagedOffset by mutableFloatStateOf(0f)
    var seenShiftSeq = 0L
    var seenResetSeq = 0L
    private var layers by mutableStateOf<List<FlipLayer>>(emptyList())

    private class FlipLayer(
        val offset: Float,
        val progress: Animatable<Float, AnimationVector1D>,
    ) {
        var job: Job? = null

        fun translation(): Float = offset * (1f - progress.value)
    }

    fun translation(): Float {
        val current = layers
        var sum = stagedOffset
        for (i in current.indices) sum += current[i].translation()
        return sum
    }

    fun clearLayers() {
        stagedOffset = 0f
        val current = layers
        if (current.isNotEmpty()) {
            layers = emptyList()
            for (i in current.indices) current[i].job?.cancel()
        }
    }

    fun reset(top: Float) {
        lastTop = top
        clearLayers()
    }

    fun add(
        scope: CoroutineScope,
        offset: Float,
        delayMs: Float,
        spring: YouLySpring,
        elapsedMs: Float = 0f,
    ) {
        if (abs(offset) < MIN_FLIP_DISTANCE_PX) return
        val wait = (delayMs - elapsedMs).coerceAtLeast(0f)
        val duration = spring.totalMs.roundToInt().coerceAtLeast(1)
        val easing = Easing { f -> spring.value(f * spring.totalMs) }
        val layer = FlipLayer(offset, Animatable(0f))
        layers = layers + layer
        layer.job =
            scope.launch {
                try {
                    withContext(FixedMotionDurationScale(1f)) {
                        layer.progress.animateTo(
                            1f,
                            tween(duration, wait.roundToInt(), easing),
                        )
                    }
                } finally {
                    layers = layers - layer
                }
            }
    }
}

@Stable
internal class YouLyScrollShifter {
    private val originNanos = System.nanoTime()
    private var scope: CoroutineScope? = null
    private var suppressedUntilMs = 0f
    private var stagger: YouLyScrollStagger? = null
    private var txStartMs = 0f
    private var txEndMs = 0f
    private var lastDurationMs = DEFAULT_FLIP_DURATION_MS
    private var lastZeta = YOULY_ZETA_DEFAULT
    private var resetSeq by mutableLongStateOf(0L)
    private val stagedFlips = LinkedHashSet<YouLyItemFlip>()

    var isStaging: Boolean = false
        private set

    var isReflowing: Boolean = false
    var reducedMotion: Boolean = false

    val hasStagedOffsets: Boolean get() = stagedFlips.isNotEmpty()
    val isSuppressed: Boolean get() = reducedMotion || nowMs() < suppressedUntilMs
    val isRunning: Boolean get() = stagger != null && nowMs() < txEndMs

    var reflowSignal by mutableLongStateOf(0L)
        private set

    private val shiftIndex = IntArray(SHIFT_RING)
    private val shiftDelta = FloatArray(SHIFT_RING)
    private val shiftSeqs = LongArray(SHIFT_RING)
    private var shiftSeq = 0L

    private fun nowMs(): Float = (System.nanoTime() - originNanos) / 1_000_000f

    fun translationFor(flip: YouLyItemFlip): Float {
        val currentReset = resetSeq
        if (flip.seenResetSeq != currentReset || reducedMotion || nowMs() < suppressedUntilMs) {
            flip.seenResetSeq = currentReset
            stagedFlips.remove(flip)
            flip.clearLayers()
            return 0f
        }
        return flip.translation()
    }

    fun beginStaging() {
        if (reducedMotion || nowMs() < suppressedUntilMs) return
        isStaging = true
    }

    private fun clearStaged() {
        isStaging = false
        if (stagedFlips.isNotEmpty()) {
            for (flip in stagedFlips) {
                flip.stagedOffset = 0f
            }
            stagedFlips.clear()
        }
    }

    fun cancelStaging() {
        commitStaged()
    }

    fun commitStaged() {
        isStaging = false
        if (stagedFlips.isEmpty()) return
        val sc = scope
        val now = nowMs()
        if (sc == null || reducedMotion || now < suppressedUntilMs) {
            clearStaged()
            return
        }
        val running = stagger?.takeIf { now < txEndMs }
        val elapsedMs = if (running != null) (now - txStartMs).coerceAtLeast(0f) else 0f
        val duration = running?.durationMs ?: lastDurationMs
        val zeta = running?.zeta ?: lastZeta
        val isClickSeek = running?.isClickSeek == true
        val spring = youLySpringFor(duration, zeta, isClickSeek)
        val toCommit = stagedFlips.toList()
        stagedFlips.clear()
        for (flip in toCommit) {
            val offset = flip.stagedOffset
            flip.stagedOffset = 0f
            if (abs(offset) >= MIN_FLIP_DISTANCE_PX) {
                val delayMs = if (!isReflowing && running != null) running.delayMs(flip.lastIndex) else 0f
                flip.add(
                    scope = sc,
                    offset = offset,
                    delayMs = delayMs,
                    spring = spring,
                    elapsedMs = elapsedMs,
                )
            }
        }
    }

    fun arm(stagger: YouLyScrollStagger) {
        isStaging = false
        lastDurationMs = stagger.durationMs
        lastZeta = stagger.zeta
        val now = nowMs()
        if (reducedMotion || now < suppressedUntilMs) {
            clearStaged()
            return
        }
        this.stagger = stagger
        txStartMs = now
        val spring = youLySpringFor(stagger.durationMs, stagger.zeta, stagger.isClickSeek)
        txEndMs = now + stagger.maxDelayMs() + spring.totalMs
    }

    fun recordLayoutShift(
        index: Int,
        delta: Float,
    ) {
        if (abs(delta) < MIN_FLIP_DISTANCE_PX) return
        val seq = ++shiftSeq
        val slot = (seq % SHIFT_RING).toInt()
        shiftIndex[slot] = index
        shiftDelta[slot] = delta
        shiftSeqs[slot] = seq
        reflowSignal = seq
    }

    private fun consumeLayoutShift(
        flip: YouLyItemFlip,
        index: Int,
    ): Float {
        var sum = 0f
        for (i in 0 until SHIFT_RING) {
            if (shiftSeqs[i] > flip.seenShiftSeq && shiftIndex[i] < index) sum += shiftDelta[i]
        }
        flip.seenShiftSeq = shiftSeq
        return sum
    }

    fun onPlacedWhileScrolling(
        flip: YouLyItemFlip,
        index: Int,
        top: Float,
    ) {
        val wasUnplaced = flip.lastTop.isNaN()
        flip.lastTop = top
        flip.lastIndex = index
        flip.seenResetSeq = resetSeq
        if (flip.stagedOffset != 0f) {
            flip.stagedOffset = 0f
            stagedFlips.remove(flip)
        }
        if (wasUnplaced || reducedMotion || nowMs() < suppressedUntilMs) {
            flip.seenShiftSeq = shiftSeq
            return
        }
        val shift = consumeLayoutShift(flip, index)
        if (abs(shift) < MIN_FLIP_DISTANCE_PX) return
        scope?.let { flip.add(it, -shift, 0f, youLySpringFor(lastDurationMs, lastZeta)) }
    }

    fun suppress(forMs: Long) {
        clearStaged()
        val tail = if (forMs > 0L) SUPPRESS_TAIL_MS else 0L
        suppressedUntilMs = maxOf(suppressedUntilMs, nowMs() + forMs + tail)
        stagger = null
        resetSeq++
    }

    fun clearSuppression() {
        suppressedUntilMs = 0f
    }

    fun onPlaced(
        flip: YouLyItemFlip,
        index: Int,
        top: Float,
        enabled: Boolean,
    ) {
        val now = nowMs()
        flip.seenResetSeq = resetSeq
        flip.seenShiftSeq = shiftSeq
        flip.lastIndex = index
        if (!enabled || reducedMotion || now < suppressedUntilMs) {
            stagedFlips.remove(flip)
            flip.reset(top)
            return
        }
        val last = flip.lastTop
        flip.lastTop = top
        val sc = scope ?: return

        if (last.isNaN()) {
            return
        }
        val delta = last - top
        if (isStaging) {
            if (abs(delta) >= MIN_FLIP_DISTANCE_PX) {
                flip.stagedOffset += delta
                stagedFlips.add(flip)
            }
            return
        }
        val totalDelta = flip.stagedOffset + delta
        flip.stagedOffset = 0f
        stagedFlips.remove(flip)
        if (abs(totalDelta) < MIN_FLIP_DISTANCE_PX) return

        val running = stagger?.takeIf { now < txEndMs }
        val delayMs = if (!isReflowing && running != null) running.delayMs(index) else 0f
        val elapsedMs = if (running != null) (now - txStartMs).coerceAtLeast(0f) else 0f
        val duration = running?.durationMs ?: lastDurationMs
        val zeta = running?.zeta ?: lastZeta
        val isClickSeek = running?.isClickSeek == true
        flip.add(
            scope = sc,
            offset = totalDelta,
            delayMs = delayMs,
            spring = youLySpringFor(duration, zeta, isClickSeek),
            elapsedMs = elapsedMs,
        )
    }

    suspend fun runClock() {
        coroutineScope {
            scope = this
            try {
                awaitCancellation()
            } finally {
                scope = null
            }
        }
    }
}
