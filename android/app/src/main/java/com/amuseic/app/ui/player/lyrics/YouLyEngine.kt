package com.amuseic.app.ui.player.lyrics

import android.os.SystemClock
import androidx.compose.runtime.Stable
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.round
import kotlin.math.sin
import kotlin.math.sqrt

private const val WORD_OFFSET_MS = -100.0
private const val ACTIVATION_WBW_MS = 150.0
private const val ACTIVATION_LBL_MS = 250.0
private const val LAST_LINE_LOOK_AHEAD_MS = 200.0
private const val BACKWARD_SEEK_THRESHOLD_MS = 160.0
private const val SEEK_JUMP_THRESHOLD_MS = 1000.0
private const val SCROLL_LEAD_GAP_MIN = 200.0
private const val SCROLL_LEAD_GAP_MAX = 750.0
private const val SCROLL_LEAD_MIN = 480.0
private const val SCROLL_LEAD_MAX = 750.0
private const val SPRING_GAP_MAX_MS = 2500.0

private const val LYRICS_ELEVATION_EM = -0.059
private const val SPRING_ELEVATION_MS = 1400.0
private const val EMPHASIS_SCALE_GAIN = 0.14
private const val EMPHASIS_GLOW_MAX = 0.5
private const val CSS_DIM_ALPHA = 0.35
private const val CSS_BG_OPACITY = 0.6

private const val GAP_HIDE_DELAY_MS = 850.0
private const val GAP_ENDED_DURATION_MS = 800.0
private const val GAP_LOOP_HALF_PERIOD_MS = 4000.0
private const val FILL_TO_END_MS = 250.0
private const val CLICK_SEEK_WINDOW_MS = 500.0

private const val ZETA_DEFAULT = 0.78
private const val ZETA_RELAX = 0.80
private const val ZETA_TIGHT = 0.85
private const val ZETA_WIDE = 0.73
private const val SETTLE_RATIO = 1.5

internal data class YouLyScrollTarget(
    val primaryLineIndex: Int = -1,
    val lastActiveGroupEndIndex: Int = 0,
    val activeLineIndices: List<Int> = emptyList(),
    val scrollDurationMs: Long = 450L,
    val scrollZeta: Float = YOULY_ZETA_DEFAULT,
    val isSeek: Boolean = false,
    val isClickSeek: Boolean = false,
    val seq: Int = 0,
)

@Stable
internal class YouLyEngine {
    private var assembled: YouLyAssembledLyrics? = null
    private var layout: MeasuredSongLayout? = null
    private var viewportHeightPx: Double = 800.0
    private var fontSizePx: Double = 34.0

    var userOffsetMs: Double = 0.0
        private set
    private var userScrolled: Boolean = false
    private var clickSeekUntilWallMs: Double = 0.0

    private var lastActiveIndex: Int = 0
    private var lastActiveGroupEndIndex: Int = 0
    private var activeIndices = ArrayList<Int>()
    private var prevActiveIndices = ArrayList<Int>()
    private var lastHighlightTimeMs: Double = -1.0
    private var lastPredictiveTimeMs: Double = -1.0
    private var suggestedLineOffsetMs: Double = -500.0
    private var scrollBaseDurationMs: Double = 750.0
    private var scrollGapT: Double? = null
    private var prevPrimaryIdx: Int = -1

    private var scrollTargetSeq: Int = 0

    private data class DeactState(
        val wallT0Ms: Double,
        val wordClockAtDeactMs: Double,
        val keepAliveMs: Double,
    )

    private val deactStates = HashMap<Int, DeactState>()

    private data class BgState(
        val startWallMs: Double,
        val expanding: Boolean,
        val startProgress: Double,
        val startOpacity: Double,
        val scrollDurMs: Double,
        val scrollDelayMs: Double,
        val ownTransformDelayMs: Double,
        val siblingStartOffsetPx: Double,
        val peakTimeS: Double,
        val settleTailS: Double,
        val totalSpringMs: Double,
        val peakValue: Double,
    ) {
        val opacityDurMs: Double
            get() = if (expanding) min(380.0, scrollDurMs * 0.45) else min(220.0, scrollDurMs * 0.28)
        val opacityDelayMs: Double
            get() = if (expanding) scrollDelayMs + min(70.0, scrollDurMs * 0.08) else scrollDelayMs
        val totalAnimMs: Double
            get() = max(ownTransformDelayMs + totalSpringMs, opacityDelayMs + opacityDurMs) + 30.0
    }

    private val bgStates = HashMap<Int, BgState>()
    private val activeBgSet = HashSet<Int>()

    private val openGapIndices = HashSet<Int>()
    private val gapCloseDeadlines = HashMap<Int, Double>()
    private val gapEnterWallMs = HashMap<Int, Double>()
    private val gapExitWallMs = HashMap<Int, Double>()

    private val lineEvals = HashMap<Int, YouLyLineEval>()
    private val wordEvals = HashMap<Int, HashMap<Long, YouLyWordEval>>()
    private val resetLinesDone = HashSet<Int>()

    var activeVersion: Int = 0
        private set

    var scrollTarget: YouLyScrollTarget = YouLyScrollTarget()
        private set
    var primaryActiveIndex: Int = -1
        private set
    var hasActiveAnimations: Boolean = false
        private set
    private var lastWallTimeMs: Double = 0.0

    fun monotonicMs(): Double =
        1000.0 + SystemClock.elapsedRealtimeNanos().toDouble() / 1_000_000.0

    fun loadLyrics(assembledLyrics: YouLyAssembledLyrics) {
        assembled = assembledLyrics
        layout = null
        lastActiveIndex = 0
        lastActiveGroupEndIndex = 0
        activeIndices.clear()
        prevActiveIndices.clear()
        lastHighlightTimeMs = -1.0
        lastPredictiveTimeMs = -1.0
        suggestedLineOffsetMs = -500.0
        scrollBaseDurationMs = 750.0
        scrollGapT = null
        prevPrimaryIdx = -1
        primaryActiveIndex = -1
        scrollTargetSeq = 0
        deactStates.clear()
        bgStates.clear()
        activeBgSet.clear()
        openGapIndices.clear()
        gapCloseDeadlines.clear()
        gapEnterWallMs.clear()
        gapExitWallMs.clear()
        lineEvals.clear()
        wordEvals.clear()
        resetLinesDone.clear()
        activeVersion++
        scrollTarget = YouLyScrollTarget()
        hasActiveAnimations = false
    }

    fun setMeasuredLayout(measured: MeasuredSongLayout, clientHeightPx: Double) {
        layout = measured
        viewportHeightPx = max(1.0, clientHeightPx)
        fontSizePx = max(10.0, measured.fontSizePx.toDouble())
    }

    fun setUserScrolled(scrolled: Boolean) {
        userScrolled = scrolled
    }

    fun notifyClick(targetMs: Double, wallTimeMs: Double) {
        userScrolled = false
        clickSeekUntilWallMs = wallTimeMs + CLICK_SEEK_WINDOW_MS
        lastHighlightTimeMs = -1.0
        lastPredictiveTimeMs = -1.0
    }

    fun lineState(index: Int): YouLyLineEval? = lineEvals[index]

    fun wordState(lineIndex: Int, wordIndex: Int, track: Int): YouLyWordEval? =
        wordEvals[lineIndex]?.get(wordKey(wordIndex, track))

    fun isBgExpanded(index: Int): Boolean = index in activeBgSet

    fun nextDeadlineMs(positionMs: Double): Long {
        val song = assembled ?: return 1000L
        val effectiveTime = positionMs - userOffsetMs
        val lookAhead = -suggestedLineOffsetMs
        var minDelta = 1000.0
        for (line in song.lines) {
            if (line.isMetadata) continue
            val dStart = (line.startTimeMs - lookAhead) - effectiveTime
            if (dStart > 0.0 && dStart < minDelta) minDelta = dStart
            val dEnd = (line.endTimeMs - lookAhead) - effectiveTime
            if (dEnd > 0.0 && dEnd < minDelta) minDelta = dEnd
            if (line.startTimeMs - lookAhead > effectiveTime + minDelta) break
        }
        return minDelta.toLong().coerceIn(16L, 1000L)
    }

    fun tick(
        positionMs: Double,
        wallTimeMs: Double,
        forceScroll: Boolean,
        scrollOnlyForce: Boolean = false,
        relaxScroll: Boolean = false,
        lightweight: Boolean = false,
        onLayoutShift: ((lineIndex: Int, deltaPx: Float) -> Unit)? = null,
    ) {
        val song = assembled ?: return
        val geom = layout ?: return
        if (song.lines.isEmpty() || geom.lines.isEmpty()) return
        lastWallTimeMs = wallTimeMs

        var currentTime = positionMs - userOffsetMs
        val isBackwardSeek = !scrollOnlyForce && lastHighlightTimeMs >= 0.0 && (lastHighlightTimeMs - currentTime) > BACKWARD_SEEK_THRESHOLD_MS
        val isForwardJump = !scrollOnlyForce && lastHighlightTimeMs >= 0.0 && (currentTime - lastHighlightTimeMs) > SEEK_JUMP_THRESHOLD_MS
        val isSeek = forceScroll || isBackwardSeek || isForwardJump

        if (!isSeek && !scrollOnlyForce && lastHighlightTimeMs >= 0.0 && currentTime < lastHighlightTimeMs) {
            currentTime = lastHighlightTimeMs
        }
        lastHighlightTimeMs = currentTime

        if (isSeek) {
            suggestedLineOffsetMs = -500.0
            scrollBaseDurationMs = 750.0
            lastPredictiveTimeMs = -1.0
        }

        val isWbw = song.isWordByWord && !geom.isPlainTextMode
        val activationDelay = if (isWbw) ACTIVATION_WBW_MS else ACTIVATION_LBL_MS
        val scrollLookAhead = -suggestedLineOffsetMs
        var predictiveTime = currentTime + scrollLookAhead
        if (!isSeek && !scrollOnlyForce && lastPredictiveTimeMs >= 0.0 && predictiveTime < lastPredictiveTimeMs) {
            predictiveTime = lastPredictiveTimeMs
        }
        lastPredictiveTimeMs = predictiveTime

        val overlapLookAhead = max(250.0, scrollLookAhead - activationDelay)
        val overlapTime = currentTime + overlapLookAhead
        val lastLinePredictiveTime = currentTime + LAST_LINE_LOOK_AHEAD_MS

        val currentActiveSet = activeIndices.toHashSet()
        val lastRealIdx = song.lines.indexOfLast { !it.isMetadata && !it.isGap }
        val rawActive = computeRawActiveLines(
            lines = song.lines,
            currentTime = currentTime,
            predictiveTime = predictiveTime,
            overlapTime = overlapTime,
            lastLinePredictiveTime = lastLinePredictiveTime,
            scrollLookAhead = scrollLookAhead,
            isSeek = isSeek,
            lastRealIdx = lastRealIdx,
            currentActiveSet = currentActiveSet,
        )

        if (rawActive.isNotEmpty()) {
            val rawEnd = rawActive.maxOf { song.lines[it].endTimeMs }
            val lastIdx = rawActive.last()
            val nextReal = (lastIdx + 1 until song.lines.size)
                .map { song.lines[it] }
                .firstOrNull { !it.isMetadata && !it.isGap }
            val timeGap = if (nextReal != null) nextReal.startTimeMs - rawEnd else -1.0
            scrollGapT = if (nextReal != null) (timeGap / SPRING_GAP_MAX_MS).coerceIn(0.0, 1.0) else 1.0

            val lastLine = song.lines[lastIdx]
            if (isWbw && !lastLine.isGap && !lastLine.isMetadata) {
                val nextImmediate = song.lines.getOrNull(lastIdx + 1)
                val leadGap = if (nextImmediate != null && !nextImmediate.isGap && !nextImmediate.isMetadata) {
                    nextImmediate.startTimeMs - rawEnd
                } else {
                    -1.0
                }
                val clamped = leadGap.coerceIn(SCROLL_LEAD_GAP_MIN, SCROLL_LEAD_GAP_MAX)
                val t = (clamped - SCROLL_LEAD_GAP_MIN) / (SCROLL_LEAD_GAP_MAX - SCROLL_LEAD_GAP_MIN)
                val iRound = round(SCROLL_LEAD_MIN + t * (SCROLL_LEAD_MAX - SCROLL_LEAD_MIN))
                suggestedLineOffsetMs = -iRound
                scrollBaseDurationMs = iRound
            } else {
                suggestedLineOffsetMs = -500.0
                scrollBaseDurationMs = 750.0
            }
        }

        val isSubset = !isSeek &&
            rawActive.isNotEmpty() &&
            rawActive.size <= activeIndices.size &&
            rawActive.all { it in currentActiveSet } &&
            activeIndices.none { cur -> cur !in rawActive && rawActive.max() >= cur + 2 }

        val prevPrimaryForVersion = prevPrimaryIdx
        val prevOpenGapsSize = openGapIndices.size
        val prevSet = activeIndices.toHashSet()
        if (!isSubset) {
            prevActiveIndices = ArrayList(activeIndices)
            activeIndices = rawActive
            if (rawActive.isNotEmpty()) {
                lastActiveIndex = rawActive.first()
                lastActiveGroupEndIndex = rawActive.last()
            }
        }

        val activeSet = activeIndices.toHashSet()
        val nextPrimary = selectPrimaryIndex(activeIndices, prevActiveIndices, song.lines, currentTime)

        val gapH = round(fontSizePx * 1.8)
        val layoutShifts = HashMap<Int, Double>() // lineIdx -> deltaHeightPx (+expanded / -collapsed)
        val bgToggles = HashMap<Int, Boolean>() // lineIdx -> expanding (true) or collapsing (false)
        var anyGapClosedOnIdle = false

        for (idx in activeSet) {
            if (song.lines.getOrNull(idx)?.isGap == true) {
                gapCloseDeadlines.remove(idx)
                if (openGapIndices.add(idx)) {
                    gapEnterWallMs[idx] = wallTimeMs
                    gapExitWallMs.remove(idx)
                    layoutShifts[idx] = (layoutShifts[idx] ?: 0.0) + gapH
                }
            }
        }
        val openCopy = openGapIndices.toList()
        for (gIdx in openCopy) {
            if (gIdx !in activeSet) {
                if (isSeek) {
                    if (openGapIndices.remove(gIdx)) {
                        layoutShifts[gIdx] = (layoutShifts[gIdx] ?: 0.0) - gapH
                    }
                    gapCloseDeadlines.remove(gIdx)
                    gapEnterWallMs.remove(gIdx)
                    gapExitWallMs.remove(gIdx)
                } else if (!gapCloseDeadlines.containsKey(gIdx)) {
                    gapCloseDeadlines[gIdx] = wallTimeMs + GAP_HIDE_DELAY_MS
                    gapExitWallMs[gIdx] = wallTimeMs
                    gapEnterWallMs.remove(gIdx)
                }
            }
        }
        val expiredGaps = gapCloseDeadlines.entries.filter { wallTimeMs >= it.value }.map { it.key }
        for (gIdx in expiredGaps) {
            gapCloseDeadlines.remove(gIdx)
            if (openGapIndices.remove(gIdx)) {
                layoutShifts[gIdx] = (layoutShifts[gIdx] ?: 0.0) - gapH
                anyGapClosedOnIdle = true
            }
        }

        val wordClockMs = currentTime - WORD_OFFSET_MS
        val rawDur = min(500.0, max(350.0, round(scrollBaseDurationMs * 0.65)))
        var scrollDurMs = min(450.0, rawDur)
        if (relaxScroll) scrollDurMs *= 1.5

        var zeta = if (relaxScroll) ZETA_RELAX else ZETA_DEFAULT
        val gt = scrollGapT
        if (gt != null && !forceScroll && !scrollOnlyForce) {
            zeta = ZETA_TIGHT + (ZETA_WIDE - ZETA_TIGHT) * gt
            if (relaxScroll) zeta = min(0.95, zeta + 0.05)
        }
        zeta = round(zeta.coerceIn(0.3, 0.97) * 50.0) / 50.0
        val springParams = computeSpringParams(scrollDurMs, zeta)

        for (idx in prevSet) {
            if (idx !in activeSet) {
                if (isSeek) {
                    deactStates.remove(idx)
                } else {
                    // Deferred emphasis cleanup: keep alive until all growable word spans finish or 1400ms spring fall ends.
                    var keepAliveMs = SPRING_ELEVATION_MS
                    val measured = geom.lines.getOrNull(idx)
                    if (measured != null && !lightweight) {
                        for (grp in measured.mainTrack.growGroups.values) {
                            val rem = (grp.startMs + grp.wordSpanDurationMs) - wordClockMs
                            if (rem > keepAliveMs) keepAliveMs = rem
                        }
                    }
                    deactStates[idx] = DeactState(
                        wallT0Ms = wallTimeMs,
                        wordClockAtDeactMs = wordClockMs,
                        keepAliveMs = keepAliveMs,
                    )
                }
                val bgH = geom.lines.getOrNull(idx)?.bgHeightPx?.toDouble() ?: 0.0
                if (song.lines.getOrNull(idx)?.hasBackgroundVocals == true && bgH > 0.0 && activeBgSet.remove(idx)) {
                    layoutShifts[idx] = (layoutShifts[idx] ?: 0.0) - bgH
                    bgToggles[idx] = false
                }
            }
        }
        for (idx in activeSet) {
            if (idx !in prevSet) {
                deactStates.remove(idx)
                val bgH = geom.lines.getOrNull(idx)?.bgHeightPx?.toDouble() ?: 0.0
                if (song.lines.getOrNull(idx)?.hasBackgroundVocals == true && bgH > 0.0 && activeBgSet.add(idx)) {
                    layoutShifts[idx] = (layoutShifts[idx] ?: 0.0) + bgH
                    bgToggles[idx] = true
                }
            }
        }

        if (layoutShifts.isNotEmpty() && onLayoutShift != null) {
            for ((sIdx, shift) in layoutShifts) {
                if (abs(shift) >= 0.5) {
                    onLayoutShift(sIdx, shift.toFloat())
                }
            }
        }

        val isClickSeek = wallTimeMs < clickSeekUntilWallMs
        val primaryChanged = nextPrimary != prevPrimaryIdx
        if (primaryChanged || isSeek || scrollOnlyForce || isClickSeek || anyGapClosedOnIdle || prevSet != activeSet) {
            if (primaryChanged || isSeek || scrollOnlyForce || isClickSeek || anyGapClosedOnIdle) {
                scrollTargetSeq++
            }
            scrollTarget = YouLyScrollTarget(
                primaryLineIndex = nextPrimary,
                lastActiveGroupEndIndex = lastActiveGroupEndIndex,
                activeLineIndices = activeIndices.toList(),
                scrollDurationMs = scrollDurMs.toLong().coerceAtLeast(100L),
                scrollZeta = zeta.toFloat(),
                isSeek = isSeek && !scrollOnlyForce,
                isClickSeek = isClickSeek,
                seq = scrollTargetSeq,
            )
        }

        for ((idx, expanding) in bgToggles) {
            if (isSeek || lightweight) {
                bgStates.remove(idx)
                continue
            }
            val bgH = geom.lines.getOrNull(idx)?.bgHeightPx?.toDouble() ?: 0.0
            val curProg = evalBgProg(idx, wallTimeMs, !expanding)
            val curOp = evalBgOpacity(idx, wallTimeMs, !expanding)
            val curSibTy = evalBgSiblingTy(idx, wallTimeMs)
            val isBgOnTop = song.lines.getOrNull(idx)?.bgOnTop == true
            val siblingOffset = if (isBgOnTop) {
                curSibTy + if (expanding) -bgH else bgH
            } else {
                0.0
            }
            bgStates[idx] = BgState(
                startWallMs = wallTimeMs,
                expanding = expanding,
                startProgress = curProg,
                startOpacity = curOp,
                scrollDurMs = scrollDurMs,
                scrollDelayMs = 0.0,
                ownTransformDelayMs = 0.0,
                siblingStartOffsetPx = siblingOffset,
                peakTimeS = springParams.peakTimeS,
                settleTailS = springParams.settleTailS,
                totalSpringMs = springParams.totalDurMs,
                peakValue = springParams.peakValue,
            )
        }

        prevPrimaryIdx = nextPrimary
        primaryActiveIndex = nextPrimary

        val lifecycleChanged = prevPrimaryForVersion != nextPrimary ||
            prevSet != activeSet ||
            prevOpenGapsSize != openGapIndices.size ||
            layoutShifts.isNotEmpty() ||
            bgToggles.isNotEmpty()

        val firstActive = activeIndices.firstOrNull() ?: nextPrimary
        val lastActive = activeIndices.lastOrNull() ?: nextPrimary

        // Evaluate per-line state in a dedicated helper to keep tick()'s ARM32 JIT stack frame small.
        val evalOutcome = evaluateAllLinesInTick(
            song = song,
            geom = geom,
            activeSet = activeSet,
            firstActive = firstActive,
            lastActive = lastActive,
            nextPrimary = nextPrimary,
            currentTime = currentTime,
            wordClockMs = wordClockMs,
            wallTimeMs = wallTimeMs,
            isSeek = isSeek,
            lightweight = lightweight,
            initialLifecycleChanged = lifecycleChanged,
        )
        if (evalOutcome.lifecycleChanged) {
            activeVersion++
        }
        hasActiveAnimations = evalOutcome.anyActiveAnim
    }

    private fun computeRawActiveLines(
        lines: List<YouLyTimedLine>,
        currentTime: Double,
        predictiveTime: Double,
        overlapTime: Double,
        lastLinePredictiveTime: Double,
        scrollLookAhead: Double,
        isSeek: Boolean,
        lastRealIdx: Int,
        currentActiveSet: Set<Int>,
    ): ArrayList<Int> {
        val hintIdx = getLineIndexAtTime(lines, predictiveTime, lastActiveIndex)
        var scanStart = max(0, (if (hintIdx >= 0) hintIdx else lastActiveIndex) - 2)
        while (scanStart > 0 && lines[scanStart - 1].endTimeMs > overlapTime) {
            scanStart--
        }

        val rawActive = ArrayList<Int>(4)
        var maxActiveEndMs = -1.0

        for (i in scanStart until lines.size) {
            val line = lines[i]
            if (line.isMetadata) continue
            if (line.startTimeMs > predictiveTime) break
            if (line.endTimeMs <= line.startTimeMs) continue

            val isOverlappingNext = rawActive.isNotEmpty() && line.startTimeMs < maxActiveEndMs
            val startCheck = if (isOverlappingNext && i !in currentActiveSet) overlapTime else predictiveTime
            val nextLine = lines.getOrNull(i + 1)
            val overlapsNext = nextLine != null && !nextLine.isMetadata && nextLine.startTimeMs < line.endTimeMs
            val endCheck = when {
                overlapsNext -> overlapTime
                i == lastRealIdx -> lastLinePredictiveTime
                else -> predictiveTime
            }

            if (startCheck >= line.startTimeMs && endCheck < line.endTimeMs) {
                rawActive.add(i)
                if (line.endTimeMs > maxActiveEndMs) maxActiveEndMs = line.endTimeMs
            }
        }

        if (!isSeek && rawActive.isEmpty() && activeIndices.isNotEmpty()) {
            for (prevIdx in activeIndices) {
                val prevLine = lines.getOrNull(prevIdx) ?: continue
                val nextLine = lines.getOrNull(prevIdx + 1)
                val overlapsNext = nextLine != null && !nextLine.isMetadata && nextLine.startTimeMs < prevLine.endTimeMs
                val prevEndCheck = when {
                    overlapsNext -> overlapTime
                    prevIdx == lastRealIdx -> lastLinePredictiveTime
                    else -> predictiveTime
                }
                if (currentTime + 750.0 >= prevLine.startTimeMs && prevEndCheck < prevLine.endTimeMs) {
                    rawActive.add(prevIdx)
                }
            }
        }

        if (!isSeek && rawActive.isNotEmpty() && activeIndices.isNotEmpty()) {
            val firstCur = activeIndices.first()
            val filtered = rawActive.filter { it == 0 || it >= firstCur }
            rawActive.clear()
            if (filtered.isNotEmpty()) {
                rawActive.addAll(filtered)
            } else {
                rawActive.addAll(activeIndices)
            }
        }

        if (rawActive.size >= 2 && rawActive.any { lines[it].hasBackgroundVocals }) {
            val prevIdx = rawActive[rawActive.size - 2]
            val lastIdx = rawActive.last()
            val prevLine = lines[prevIdx]
            val lastLine = lines[lastIdx]
            if (lastIdx - prevIdx == 1 && (!hasActiveMainVocals(prevLine, currentTime) || !prevLine.hasBackgroundVocals || !lastLine.hasBackgroundVocals)) {
                rawActive.clear()
                rawActive.add(prevIdx)
                rawActive.add(lastIdx)
            } else {
                rawActive.clear()
                rawActive.add(lastIdx)
            }
        }

        if (!isSeek && rawActive.isEmpty() && activeIndices.isNotEmpty() && predictiveTime >= lines.first().startTimeMs) {
            val maxPrevEnd = activeIndices.maxOfOrNull { lines.getOrNull(it)?.endTimeMs ?: 0.0 } ?: 0.0
            val lastPrevIdx = activeIndices.last()
            val exitedGap = lines.getOrNull(lastPrevIdx)?.isGap == true
            val exitedLast = lastPrevIdx == lastRealIdx
            if (!exitedGap && !exitedLast && (predictiveTime - maxPrevEnd) < 1000.0 + scrollLookAhead) {
                for (prevIdx in activeIndices) {
                    if (lines.getOrNull(prevIdx)?.isGap == false) {
                        rawActive.add(prevIdx)
                    }
                }
            }
        }

        return rawActive
    }

    private data class TickEvalOutcome(
        val anyActiveAnim: Boolean,
        val lifecycleChanged: Boolean,
    )

    private fun evaluateAllLinesInTick(
        song: YouLyAssembledLyrics,
        geom: MeasuredSongLayout,
        activeSet: Set<Int>,
        firstActive: Int,
        lastActive: Int,
        nextPrimary: Int,
        currentTime: Double,
        wordClockMs: Double,
        wallTimeMs: Double,
        isSeek: Boolean,
        lightweight: Boolean,
        initialLifecycleChanged: Boolean,
    ): TickEvalOutcome {
        var anyActiveAnim = false
        var lifecycleChanged = initialLifecycleChanged

        for ((idx, line) in song.lines.withIndex()) {
            val isActive = idx in activeSet
            val deact = deactStates[idx]
            val isCatchingUp = !isActive && deact != null && (wallTimeMs - deact.wallT0Ms) < deact.keepAliveMs
            if (isCatchingUp) anyActiveAnim = true
            if (!isCatchingUp && deact != null) {
                deactStates.remove(idx)
                lifecycleChanged = true
            }

            val bgSt = bgStates[idx]
            val hasBgAnim = bgSt != null && (wallTimeMs - bgSt.startWallMs) < bgSt.totalAnimMs
            if (!hasBgAnim && bgSt != null) {
                bgStates.remove(idx)
                lifecycleChanged = true
            }
            if (hasBgAnim) anyActiveAnim = true

            val hasGapAnim = line.isGap && (idx in openGapIndices || gapExitWallMs.containsKey(idx))
            val alreadySettled = !isActive && !isCatchingUp && !hasBgAnim && !hasGapAnim && !lifecycleChanged && idx in resetLinesDone
            if (alreadySettled) continue

            val posClass = positionClassFor(idx, firstActive, lastActive, song.lines)
            val isGapOpen = line.isGap && idx in openGapIndices
            val gapEval = evaluateGapState(idx, line, isActive, isGapOpen, currentTime, wallTimeMs)
            if (gapEval.anyActiveAnim) anyActiveAnim = true
            if (gapEval.lifecycleChanged) lifecycleChanged = true

            var bgProg = if (idx in activeBgSet) 1.0 else 0.0
            var bgOpacity = if (idx in activeBgSet) CSS_BG_OPACITY else 0.0
            var bgSiblingTy = 0.0
            if (line.hasBackgroundVocals) {
                bgProg = evalBgProg(idx, wallTimeMs, idx in activeBgSet)
                bgOpacity = evalBgOpacity(idx, wallTimeMs, idx in activeBgSet)
                if (line.bgOnTop) {
                    bgSiblingTy = evalBgSiblingTy(idx, wallTimeMs)
                }
            }

            lineEvals[idx] = YouLyLineEval(
                index = idx,
                isActive = isActive,
                isCatchingUp = isCatchingUp,
                isNoFade = isSeek,
                isPast = nextPrimary >= 0 && idx < nextPrimary && !isActive,
                positionClass = posClass,
                scrollTranslateY = 0.0,
                bgSiblingTranslateY = bgSiblingTy,
                isGapOpen = isGapOpen,
                gapOpacity = gapEval.opacity,
                gapLoopScale = gapEval.loopScale,
                gapEndedScale = gapEval.endedScale,
                gapDotAlphas = gapEval.dotAlphas,
                bgProgress = bgProg,
                bgOpacity = bgOpacity,
                hasActiveBgAnim = hasBgAnim,
            )

            val measuredLine = geom.lines.getOrNull(idx) ?: continue
            val lineWords = wordEvals.getOrPut(idx) { HashMap() }

            if (isActive || isCatchingUp) {
                anyActiveAnim = true
                resetLinesDone.remove(idx)
                val deactArg = if (isActive) null else deact
                evaluateTrackWords(measuredLine.mainTrack, measuredLine.mainTrack.isRtl, wordClockMs, lightweight, deactArg, wallTimeMs, lineWords)
                evaluateTrackWords(measuredLine.bgTrack, measuredLine.bgTrack.isRtl, wordClockMs, true, deactArg, wallTimeMs, lineWords)
                evaluateTrackWords(measuredLine.translitTrack, measuredLine.translitTrack.isRtl, wordClockMs, true, deactArg, wallTimeMs, lineWords)
                evaluateTrackWords(measuredLine.bgTranslitTrack, measuredLine.bgTranslitTrack.isRtl, wordClockMs, true, deactArg, wallTimeMs, lineWords)
                evaluateTrackWords(measuredLine.rubyTrack, measuredLine.rubyTrack.isRtl, wordClockMs, true, deactArg, wallTimeMs, lineWords)
                evaluateTrackWords(measuredLine.bgRubyTrack, measuredLine.bgRubyTrack.isRtl, wordClockMs, true, deactArg, wallTimeMs, lineWords)
            } else if (idx !in resetLinesDone) {
                resetLinesDone.add(idx)
                resetTrackWords(measuredLine.mainTrack, measuredLine.mainTrack.isRtl, lineWords)
                resetTrackWords(measuredLine.bgTrack, measuredLine.bgTrack.isRtl, lineWords)
                resetTrackWords(measuredLine.translitTrack, measuredLine.translitTrack.isRtl, lineWords)
                resetTrackWords(measuredLine.bgTranslitTrack, measuredLine.bgTranslitTrack.isRtl, lineWords)
                resetTrackWords(measuredLine.rubyTrack, measuredLine.rubyTrack.isRtl, lineWords)
                resetTrackWords(measuredLine.bgRubyTrack, measuredLine.bgRubyTrack.isRtl, lineWords)
            }
        }

        return TickEvalOutcome(anyActiveAnim = anyActiveAnim, lifecycleChanged = lifecycleChanged)
    }

    private data class GapEvalState(
        val opacity: Double,
        val loopScale: Double,
        val endedScale: Double,
        val dotAlphas: List<Double>,
        val anyActiveAnim: Boolean,
        val lifecycleChanged: Boolean,
    )

    private fun evaluateGapState(
        idx: Int,
        line: YouLyTimedLine,
        isActive: Boolean,
        isGapOpen: Boolean,
        currentTime: Double,
        wallTimeMs: Double,
    ): GapEvalState {
        if (!line.isGap) {
            return GapEvalState(0.0, 1.0, 0.0, emptyList(), anyActiveAnim = false, lifecycleChanged = false)
        }
        var gapOpacity = 0.0
        var gapLoopScale = 1.0
        var gapEndedScale = 0.0
        val gapAlphas = ArrayList<Double>(3)
        var anyActiveAnim = false
        var lifecycleChanged = false

        if (idx in openGapIndices && isActive) {
            anyActiveAnim = true
            val enterT0 = gapEnterWallMs[idx] ?: wallTimeMs
            val el = max(0.0, wallTimeMs - enterT0)
            gapOpacity = if (el <= 300.0) 0.0 else cubicBezierY(((el - 300.0) / 200.0).coerceIn(0.0, 1.0), 0.25, 0.1, 0.25, 1.0)
            val phase = (el % (GAP_LOOP_HALF_PERIOD_MS * 2.0)) / GAP_LOOP_HALF_PERIOD_MS
            val rawT = if (phase <= 1.0) phase else (2.0 - phase)
            val easedLoop = cubicBezierY(rawT.coerceIn(0.0, 1.0), 0.25, 0.1, 0.25, 1.0)
            gapLoopScale = 1.1 - 0.2 * easedLoop

            if (line.gapDots.isNotEmpty()) {
                val dotCount = min(3, line.gapDots.size)
                for (d in 0 until dotCount) {
                    val dot = line.gapDots[d]
                    val dDur = max(1.0, if (dot.durationMs > 0.0) dot.durationMs else (dot.endTimeMs - dot.startTimeMs))
                    val p = ((currentTime - dot.startTimeMs) / dDur).coerceIn(0.0, 1.0)
                    val easedDot = cubicBezierY(p, 0.0, 0.0, 0.58, 1.0)
                    gapAlphas.add(0.35 + 0.65 * easedDot)
                }
                while (gapAlphas.size < 3) gapAlphas.add(0.35)
            } else {
                val dur = max(1.0, line.endTimeMs - line.startTimeMs)
                val segDur = dur / 3.0
                val gapPad = segDur * 0.3
                val sylDur = max(1.0, segDur * 0.7)
                for (d in 0 until 3) {
                    val dStart = line.startTimeMs + d * segDur + gapPad
                    val p = ((currentTime - dStart) / sylDur).coerceIn(0.0, 1.0)
                    val easedDot = cubicBezierY(p, 0.0, 0.0, 0.58, 1.0)
                    gapAlphas.add(0.35 + 0.65 * easedDot)
                }
            }
        } else if (gapExitWallMs.containsKey(idx)) {
            val exitT0 = gapExitWallMs[idx] ?: wallTimeMs
            val el = max(0.0, wallTimeMs - exitT0)
            if (el < GAP_ENDED_DURATION_MS) {
                anyActiveAnim = true
                gapOpacity = if (el <= 500.0) 1.0 else (1.0 - ((el - 500.0) / 200.0).coerceIn(0.0, 1.0))
                val p = (el / GAP_ENDED_DURATION_MS).coerceIn(0.0, 1.0)
                val easedEnd = cubicBezierY(p, 0.25, 0.1, 0.25, 1.0)
                gapEndedScale = if (easedEnd < 0.35) {
                    1.0 + 0.2 * (easedEnd / 0.35)
                } else {
                    1.2 * (1.0 - ((easedEnd - 0.35) / 0.65).coerceIn(0.0, 1.0))
                }
                for (d in 0 until 3) gapAlphas.add(1.0)
            } else {
                gapExitWallMs.remove(idx)
                if (isGapOpen) anyActiveAnim = true
                lifecycleChanged = true
            }
        } else if (isGapOpen) {
            anyActiveAnim = true
        }

        return GapEvalState(gapOpacity, gapLoopScale, gapEndedScale, gapAlphas, anyActiveAnim, lifecycleChanged)
    }

    private data class SpringParams(
        val peakTimeS: Double,
        val settleTailS: Double,
        val totalDurMs: Double,
        val peakValue: Double,
    )

    private fun computeSpringParams(durMs: Double, zeta: Double): SpringParams {
        val peakTimeMs = max(10.0, round(durMs / 20.0) * 20.0)
        val settleTailMs = max(10.0, round((durMs * SETTLE_RATIO) / 20.0) * 20.0)
        val peakS = peakTimeMs / 1000.0
        val settleS = settleTailMs / 1000.0
        val totalMs = round((peakS + settleS) * 1000.0)
        val omegaD = PI / peakS
        val omega0 = omegaD / sqrt(1.0 - zeta * zeta)
        val decay = zeta * omega0
        val peakVal = 1.0 - exp(-decay * peakS) * (cos(omegaD * peakS) + (decay / omegaD) * sin(omegaD * peakS))
        return SpringParams(peakS, settleS, totalMs, peakVal)
    }



    private fun resetTrackWords(
        trackLayout: MeasuredTrackLayout,
        isRtl: Boolean,
        outMap: MutableMap<Long, YouLyWordEval>,
    ) {
        val fadeWidth = trackLayout.fadeWidthPx
        for (box in trackLayout.boxes) {
            outMap[wordKey(box.arrayIndex, box.track)] = YouLyWordEval(
                wordIndex = box.arrayIndex,
                track = box.track,
                state = 0,
                maskPosX = 0.0,
                itemWidth = box.widthPx.toDouble(),
                fadeWidth = fadeWidth,
                dimAlpha = CSS_DIM_ALPHA,
                rtl = isRtl,
            )
        }
    }

    private fun evaluateTrackWords(
        trackLayout: MeasuredTrackLayout,
        isRtl: Boolean,
        wordClockMs: Double,
        lightweight: Boolean,
        deact: DeactState?,
        wallTimeMs: Double,
        outMap: MutableMap<Long, YouLyWordEval>,
    ) {
        if (trackLayout.rows.isEmpty()) return

        val fadeWidth = trackLayout.fadeWidthPx
        val deactElapsed = if (deact != null) max(0.0, wallTimeMs - deact.wallT0Ms) else 0.0
        val catchToFillDone = deact != null && deactElapsed >= FILL_TO_END_MS
        val deactFadeAlpha = if (catchToFillDone) {
            val fadeP = ((deactElapsed - FILL_TO_END_MS) / 500.0).coerceIn(0.0, 1.0)
            val eased = cubicBezierY(fadeP, 0.25, 0.1, 0.25, 1.0)
            1.0 - (1.0 - CSS_DIM_ALPHA) * eased
        } else {
            CSS_DIM_ALPHA
        }

        val groupGrowResults = if (!lightweight && trackLayout.hasGrowable) {
            val map = HashMap<Int, List<YouLyCharEmphasis>>(trackLayout.growGroups.size)
            for ((gid, grp) in trackLayout.growGroups) {
                val elapsedMs = wordClockMs - grp.startMs
                if (elapsedMs < 0.0 && deact == null) continue
                map[gid] = evalGrowCharsExact(
                    wordDurMs = grp.durationMs,
                    charWidthsEm = grp.charWidthsEm,
                    elapsedMs = max(0.0, elapsedMs),
                    deact = deact,
                    wallTimeMs = wallTimeMs,
                )
            }
            map
        } else {
            emptyMap()
        }

        for (rowTimeline in trackLayout.rows) {
            val evalClockMs = if (deact != null) {
                val fillP = (deactElapsed / FILL_TO_END_MS).coerceIn(0.0, 1.0)
                if (deact.wordClockAtDeactMs < rowTimeline.rowEndMs) {
                    deact.wordClockAtDeactMs + (rowTimeline.rowEndMs - deact.wordClockAtDeactMs) * fillP
                } else {
                    deact.wordClockAtDeactMs
                }
            } else {
                wordClockMs
            }

            val currentLineP = rowTimeline.sampleAt(evalClockMs)

            for (box in rowTimeline.boxes) {
                val syl = box.syllable
                val w = box.widthPx.toDouble()
                val sweepPos = (currentLineP - box.readingDistPx).coerceIn(0.0, w + fadeWidth)

                val state = when {
                    catchToFillDone -> 0
                    evalClockMs < syl.startTimeMs && sweepPos <= 0.5 -> 0
                    sweepPos >= w + fadeWidth - 0.5 -> 2
                    else -> 1
                }

                val isGrow = !lightweight && syl.isGrowable && box.graphemes.isNotEmpty()

                val liftEm = if (!lightweight && !isGrow && (state >= 1 || deact != null)) {
                    val elapsedSec = max(0.0, wordClockMs - syl.startTimeMs) / 1000.0
                    val riseP = springElevationProgress(elapsedSec)
                    if (deact != null) {
                        val fallSec = max(0.0, wallTimeMs - deact.wallT0Ms) / 1000.0
                        val fallP = springElevationProgress(fallSec)
                        LYRICS_ELEVATION_EM * riseP * (1.0 - fallP)
                    } else {
                        LYRICS_ELEVATION_EM * riseP
                    }
                } else {
                    0.0
                }

                val charEmph = if (isGrow) {
                    val fullWordEmph = groupGrowResults[syl.wordGroupIdx]
                    val localNonSpaceCount = box.graphemes.count { !it.isSpace }
                    if (fullWordEmph != null && localNonSpaceCount > 0) {
                        val from = syl.charIndexOffset.coerceIn(0, fullWordEmph.size)
                        val to = (from + localNonSpaceCount).coerceIn(from, fullWordEmph.size)
                        if (to > from) fullWordEmph.subList(from, to) else emptyList()
                    } else {
                        emptyList()
                    }
                } else {
                    emptyList()
                }

                outMap[wordKey(box.arrayIndex, box.track)] = YouLyWordEval(
                    wordIndex = box.arrayIndex,
                    track = box.track,
                    state = state,
                    maskPosX = sweepPos,
                    itemWidth = w,
                    fadeWidth = fadeWidth,
                    dimAlpha = if (catchToFillDone) deactFadeAlpha else CSS_DIM_ALPHA,
                    rtl = isRtl,
                    liftEm = liftEm,
                    charEmphasis = charEmph,
                )
            }
        }
    }

    private fun evalGrowCharsExact(
        wordDurMs: Double,
        charWidthsEm: DoubleArray,
        elapsedMs: Double,
        deact: DeactState?,
        wallTimeMs: Double,
    ): List<YouLyCharEmphasis> {
        val count = charWidthsEm.size
        val rawDur = max(0.001, wordDurMs / 1000.0)
        val phaseDur = min(3.0, rawDur)
        val delay = min((0.4 * rawDur) / count, 0.4)
        val hold = (2.0 * rawDur) / count
        val maxScale = 1.0 + EMPHASIS_SCALE_GAIN * (rawDur.coerceIn(1.0, 2.0) - 1.0)
        val peakEnvelope = cubicBezierY(min(1.0, hold / phaseDur), 0.25, 0.1, 0.25, 1.0)
        val spanDuration = hold + phaseDur
        val wordT = elapsedMs / 1000.0

        val scales = DoubleArray(count) { 1.0 }
        val envs = DoubleArray(count)
        val halfExpand = DoubleArray(count)
        val tys = DoubleArray(count)

        val fallFactor = if (deact != null) {
            1.0 - springElevationProgress(max(0.0, wallTimeMs - deact.wallT0Ms) / 1000.0)
        } else {
            1.0
        }

        for (j in 0 until count) {
            val localT = wordT - j * delay
            if (localT <= 0.0) continue
            val p = springElevationProgress(localT)
            tys[j] = LYRICS_ELEVATION_EM * p * fallFactor

            if (localT < spanDuration) {
                val env = if (localT <= hold) {
                    cubicBezierY((localT / phaseDur).coerceIn(0.0, 1.0), 0.25, 0.1, 0.25, 1.0)
                } else {
                    peakEnvelope * (1.0 - cubicBezierY(((localT - hold) / phaseDur).coerceIn(0.0, 1.0), 0.25, 0.1, 0.25, 1.0))
                }
                envs[j] = env
                scales[j] = 1.0 + (maxScale - 1.0) * env
                halfExpand[j] = ((scales[j] - 1.0) * charWidthsEm[j]) * 0.5
            }
        }

        val txs = DoubleArray(count)
        val mid = if (count % 2 == 0) (count / 2.0) - 0.5 else floor(count / 2.0)
        val floorIdx = if (floor(mid) == mid) (mid - 1.0).toInt() else floor(mid).toInt()
        val ceilIdx = if (ceil(mid) == mid) (mid + 1.0).toInt() else ceil(mid).toInt()

        var j = floorIdx
        while (j >= 0) {
            var shift = halfExpand[j]
            val next = j + 1
            if (next.toDouble() <= mid) shift += halfExpand[next]
            if (next.toDouble() < mid) shift += abs(txs[next])
            txs[j] = -shift * 0.5
            j--
        }
        for (ju in ceilIdx until count) {
            var shift = halfExpand[ju]
            val prev = ju - 1
            if (prev.toDouble() >= mid) shift += halfExpand[prev]
            if (prev.toDouble() > mid) shift += abs(txs[prev])
            txs[ju] = shift * 0.5
        }

        return List(count) { idx ->
            YouLyCharEmphasis(
                txEm = txs[idx],
                tyEm = tys[idx],
                scale = scales[idx],
                glowOpacity = (EMPHASIS_GLOW_MAX * envs[idx]).coerceIn(0.0, 1.0),
            )
        }
    }

    private fun evalBgProg(idx: Int, wallTimeMs: Double, isExpanded: Boolean): Double {
        val st = bgStates[idx] ?: return if (isExpanded) 1.0 else 0.0
        val el = max(0.0, wallTimeMs - st.startWallMs - st.ownTransformDelayMs)
        val target = if (st.expanding) 1.0 else 0.0
        if (el >= st.scrollDurMs) return target
        val p = cubicBezierY((el / max(1.0, st.scrollDurMs)).coerceIn(0.0, 1.0), 0.25, 0.1, 0.25, 1.0)
        return st.startProgress + (target - st.startProgress) * p
    }

    private fun evalBgOpacity(idx: Int, wallTimeMs: Double, isExpanded: Boolean): Double {
        val st = bgStates[idx] ?: return if (isExpanded) CSS_BG_OPACITY else 0.0
        val dur = st.opacityDurMs
        val delay = st.opacityDelayMs
        val el = max(0.0, wallTimeMs - st.startWallMs - delay)
        val target = if (st.expanding) CSS_BG_OPACITY else 0.0
        if (el >= dur) return target
        val p = cubicBezierY((el / max(1.0, dur)).coerceIn(0.0, 1.0), 0.0, 0.0, 0.58, 1.0)
        return st.startOpacity + (target - st.startOpacity) * p
    }

    private fun evalBgSiblingTy(idx: Int, wallTimeMs: Double): Double {
        val st = bgStates[idx] ?: return 0.0
        if (abs(st.siblingStartOffsetPx) < 0.5) return 0.0
        val el = wallTimeMs - st.startWallMs - st.ownTransformDelayMs
        if (el <= 0.0) return st.siblingStartOffsetPx
        if (el >= st.totalSpringMs) return 0.0
        val tSec = el / 1000.0
        val progress = if (tSec <= st.peakTimeS) {
            val u = (tSec / st.peakTimeS).coerceIn(0.0, 1.0)
            st.peakValue * cubicBezierY(u, 0.41, 0.0, 0.12, 0.99)
        } else {
            val u = ((tSec - st.peakTimeS) / max(0.001, st.settleTailS)).coerceIn(0.0, 1.0)
            1.0 + (st.peakValue - 1.0) * 0.5 * (1.0 + cos(PI * u))
        }
        return st.siblingStartOffsetPx * (1.0 - progress)
    }

    private fun hasActiveMainVocals(line: YouLyTimedLine, currentTimeMs: Double): Boolean {
        return line.syllables.any { !it.isBackground && currentTimeMs >= it.startTimeMs && currentTimeMs < it.endTimeMs }
    }

    private fun selectPrimaryIndex(
        current: List<Int>,
        prev: List<Int>,
        lines: List<YouLyTimedLine>,
        currentTime: Double,
    ): Int {
        if (current.isEmpty()) return findNearestLineIndex(lines, currentTime)
        val rFirst = current.first()
        val rLast = current.last()
        val sLast = prev.lastOrNull() ?: -1
        val prevSet = prev.toHashSet()
        val hasIntersection = current.any { it in prevSet }
        val isContiguous = current.size <= 1 || (0 until current.lastIndex).all { current[it + 1] - current[it] == 1 }
        return when {
            hasIntersection && rLast > sLast && !isContiguous -> rLast
            current.size > 3 -> max(rFirst, rLast - 2)
            else -> rFirst
        }
    }

    private fun getLineIndexAtTime(lines: List<YouLyTimedLine>, timeMs: Double, hint: Int): Int {
        if (lines.isEmpty()) return -1
        for (idx in intArrayOf(hint, hint + 1, hint - 1)) {
            val l = lines.getOrNull(idx) ?: continue
            if (!l.isMetadata && timeMs >= l.startTimeMs && timeMs < l.endTimeMs) return idx
        }
        return findNearestLineIndex(lines, timeMs)
    }

    private fun findNearestLineIndex(lines: List<YouLyTimedLine>, timeMs: Double): Int {
        var best = -1
        for (line in lines) {
            if (line.isMetadata || line.isGap) continue
            if (line.startTimeMs <= timeMs) {
                best = line.index
            } else {
                break
            }
        }
        return if (best >= 0) best else lines.indexOfFirst { !it.isMetadata && !it.isGap }
    }

    private fun positionClassFor(idx: Int, firstActive: Int, lastActive: Int, lines: List<YouLyTimedLine>): String {
        if (firstActive < 0 || lastActive < 0) return ""
        if (idx in firstActive..lastActive) return "lyrics-activest"
        if (idx < firstActive) {
            var rank = 0
            for (i in (firstActive - 1) downTo idx) {
                if (lines.getOrNull(i)?.isGap == false) rank++
            }
            return when (rank) {
                1 -> "post-active-line"
                2 -> "prev-2"
                3 -> "prev-3"
                else -> "prev-4"
            }
        }
        var rank = 0
        for (i in (lastActive + 1)..idx) {
            if (lines.getOrNull(i)?.isGap == false) rank++
        }
        return when (rank) {
            1 -> "next-active-line"
            2 -> "next-2"
            3 -> "next-3"
            else -> "next-4"
        }
    }


    private fun springElevationProgress(tSec: Double): Double {
        if (tSec <= 0.0) return 0.0
        val zeta = 0.93
        val omega0 = 5.0
        val omegaD = omega0 * sqrt(1.0 - zeta * zeta)
        val decay = zeta * omega0
        return (1.0 - exp(-decay * tSec) * (cos(omegaD * tSec) + (decay / omegaD) * sin(omegaD * tSec)))
            .coerceIn(0.0, 1.0)
    }

    private fun cubicBezierY(t: Double, x1: Double, y1: Double, x2: Double, y2: Double): Double {
        val cx = 3.0 * x1
        val bx = 3.0 * (x2 - x1) - cx
        val ax = 1.0 - cx - bx
        val cy = 3.0 * y1
        val by = 3.0 * (y2 - y1) - cy
        val ay = 1.0 - cy - by
        var u = t
        for (i in 0 until 8) {
            val x = ((ax * u + bx) * u + cx) * u - t
            val dx = (3.0 * ax * u + 2.0 * bx) * u + cx
            if (abs(dx) < 1e-6) break
            u -= x / dx
        }
        return ((ay * u + by) * u + cy) * u
    }

    private fun wordKey(wordIndex: Int, track: Int): Long =
        (track.toLong() shl 32) or (wordIndex.toLong() and 0xFFFF_FFFFL)
}
