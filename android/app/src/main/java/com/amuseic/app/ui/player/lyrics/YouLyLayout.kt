package com.amuseic.app.ui.player.lyrics

import androidx.compose.runtime.Immutable
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextMotion
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.round

internal data class MeasuredGrapheme(
    val text: String,
    val isSpace: Boolean,
    val localX: Float,
    val widthPx: Float,
    val heightPx: Float,
    val pivotX: Float,
    val pivotY: Float,
    val nonSpaceIdx: Int,
    val textLayout: TextLayoutResult,
)

@Immutable
internal data class MeasuredSyllableBox(
    val arrayIndex: Int,
    val track: Int,
    val syllable: YouLyTimedSyllable,
    val displayText: String,
    val widthPx: Float,
    val heightPx: Float,
    val paddingPx: Float,
    val gapAfterPx: Float,
    val rowIndex: Int,
    val rowX: Float,
    val rowY: Float,
    val readingDistPx: Double,
    val spanWidthPx: Double,
    val graphemes: List<MeasuredGrapheme>,
    val wordGroupStartMs: Double,
    val wordGroupDurationMs: Double,
    val wordCharLen: Int,
    val sylCharLen: Int,
    val isSubSyllable: Boolean,
    val isSplitScript: Boolean,
    val textLayout: TextLayoutResult?,
    val rubyText: String? = null,
    val rubyLayout: TextLayoutResult? = null,
    val rubyWidthPx: Float = 0f,
    val rubyOffsetX: Float = 0f,
    val rubyOffsetY: Float = 0f,
    val mainOffsetX: Float = 0f,
    val cellWidthPx: Float = widthPx,
)

internal data class RowSweepTimeline(
    val rowIndex: Int,
    val lineStartMs: Double,
    val totalFadeDurationMs: Double,
    val rowEndMs: Double,
    val times: DoubleArray,
    val positions: DoubleArray,
    val boxes: List<MeasuredSyllableBox>,
) {
    fun sampleAt(clockMs: Double): Double {
        if (times.isEmpty() || positions.isEmpty()) return 0.0
        if (totalFadeDurationMs <= 0.0) return positions.last()
        val tNorm = ((clockMs - lineStartMs) / totalFadeDurationMs).coerceIn(0.0, 1.0)
        if (tNorm <= times[0]) return positions[0]
        val lastIdx = times.lastIndex
        if (tNorm >= times[lastIdx]) return positions[lastIdx]
        var lo = 0
        var hi = lastIdx
        while (lo + 1 < hi) {
            val mid = (lo + hi) ushr 1
            if (times[mid] <= tNorm) lo = mid else hi = mid
        }
        val t0 = times[lo]
        val t1 = times[hi]
        if (t1 <= t0) return positions[hi]
        val alpha = ((tNorm - t0) / (t1 - t0)).coerceIn(0.0, 1.0)
        return positions[lo] + (positions[hi] - positions[lo]) * alpha
    }
}

internal data class GrowableWordGroup(
    val wordGroupIdx: Int,
    val startMs: Double,
    val durationMs: Double,
    val charWidthsEm: DoubleArray,
    val wordSpanDurationMs: Double,
)

@Immutable
internal data class MeasuredTrackLayout(
    val rowsCount: Int,
    val totalHeightPx: Float,
    val fadeWidthPx: Double,
    val boxes: List<MeasuredSyllableBox>,
    val rows: List<RowSweepTimeline>,
    val growGroups: Map<Int, GrowableWordGroup>,
    val hasGrowable: Boolean,
    val isRtl: Boolean = false,
    val isJoiningScript: Boolean = false,
)

@Immutable
internal data class MeasuredLineLayout(
    val line: YouLyTimedLine,
    val offsetTopPx: Float,
    val offsetHeightPx: Float,
    val contentWidthPx: Float,
    val containerMarginHorizPx: Float,
    val innerPadLeftPx: Float,
    val innerPadRightPx: Float,
    val innerPadTopPx: Float,
    val innerPadBottomPx: Float,
    val lineBetweenSpacingPx: Float,
    val padLeftPx: Float,
    val padRightPx: Float,
    val isRightAligned: Boolean,
    val originIsRight: Boolean,
    val targetRight: Boolean,
    val isJoiningScript: Boolean,
    val isInterleavedRtlSubrows: Boolean,
    val romanizedRightAligned: Boolean,
    val translatedRightAligned: Boolean,
    val bgRomanizedRightAligned: Boolean,
    val bgTranslatedRightAligned: Boolean,
    val bgHeightPx: Float,
    val bgWrapPadPx: Float = 0f,
    val bgTrack: MeasuredTrackLayout,
    val bgRubyTrack: MeasuredTrackLayout = EmptyTrackLayout,
    val bgTranslitTrack: MeasuredTrackLayout,
    val mainTrack: MeasuredTrackLayout,
    val rubyTrack: MeasuredTrackLayout = EmptyTrackLayout,
    val translitTrack: MeasuredTrackLayout,
    val plainTextHeightPx: Float,
    val romanizedHeightPx: Float,
    val translatedHeightPx: Float,
    val bgRomanizedHeightPx: Float,
    val bgTranslatedHeightPx: Float,
)

internal data class MeasuredSongLayout(
    val lines: List<MeasuredLineLayout>,
    val linesColumnTopPx: Float,
    val scrollHeightPx: Float,
    val scrollPaddingTopPx: Float,
    val fontSizePx: Float,
    val containerMarginHorizPx: Float,
    val innerPadHorizPx: Float,
    val baseSidePadPx: Float,
    val isPlainTextMode: Boolean,
)

internal const val YOULY_ANCHOR_TOP_RATIO = 0.08f
internal const val YOULY_SECONDARY_TEXT_RATIO = 22f / 34f
internal val YOULY_CONTAINER_MARGIN_H_DP = 20.dp
internal val YOULY_INNER_PAD_H_DP = 12.dp
internal val YOULY_INNER_PAD_TOP_DP = 2.dp
internal val YOULY_INNER_PAD_BOTTOM_DP = 10.dp
internal val YOULY_BETWEEN_LINE_SPACING_DP = 32.dp
internal val YOULY_STATIC_TOP_MARGIN_DP = 30.dp
internal val YOULY_STATIC_BETWEEN_LINE_SPACING_DP = 40.dp
internal val YOULY_BG_MARGIN_TOP_DP = 22.dp
internal val YOULY_RIPPLE_CORNER_RADIUS_DP = 16.dp
private const val YOULY_DUET_WIDTH_PERCENT = 0.85f

private val EmptyTrackLayout = MeasuredTrackLayout(
    rowsCount = 0,
    totalHeightPx = 0f,
    fadeWidthPx = 0.0,
    boxes = emptyList(),
    rows = emptyList(),
    growGroups = emptyMap(),
    hasGrowable = false,
)

private class YouLyMeasureConfig(
    val safeWidth: Float,
    val safeHeight: Float,
    val isPlainTextMode: Boolean,
    val containerMarginHorizPx: Float,
    val innerPadHorizPx: Float,
    val innerPadTopPx: Float,
    val innerPadBottomPx: Float,
    val baseSidePadPx: Float,
    val scrollPaddingTopPx: Float,
    val linesColumnTopPx: Float,
    val lineBetweenSpacingPx: Float,
    val dualExtraInsetPx: Float,
    val fontSizePx: Float,
    val bgFontSizePx: Float,
    val subFontSizePx: Float,
    val bgSubFontSizePx: Float,
    val sylPadX: Float,
    val growSylPadX: Float,
    val bgPadX: Float,
    val bgSubPadX: Float,
    val bgWrapPadPx: Float,
    val mainStyleLtr: TextStyle,
    val mainStyleRtl: TextStyle,
    val bgStyleLtr: TextStyle,
    val bgStyleRtl: TextStyle,
    val subStyle: TextStyle,
    val bgSubStyle: TextStyle,
    val bgTransStyle: TextStyle,
    val spaceWidthMain: Float,
    val spaceWidthBg: Float,
    val spaceWidthSub: Float,
    val spaceWidthBgSub: Float,
    val mainFadeWidth: Double,
    val showTranslation: Boolean,
    val showTransliteration: Boolean,
    val lightweight: Boolean,
    val isDualSide: Boolean,
    val isMixedDirection: Boolean,
    val isWordByWord: Boolean,
)

private class MainTracksResult(
    val mainTrack: MeasuredTrackLayout,
    val rubyTrack: MeasuredTrackLayout,
    val translitTrack: MeasuredTrackLayout,
    val useRtlSubrows: Boolean,
    val hasInlinePerSylTranslit: Boolean,
)

private class BgTracksResult(
    val bgTrack: MeasuredTrackLayout,
    val bgRubyTrack: MeasuredTrackLayout,
    val bgTranslitTrack: MeasuredTrackLayout,
    val bgHasInlinePerSylTranslit: Boolean,
)

// Kept split from measureYouLySongLayout so ARM32 ART JIT doesn't hit vldr spill limits.
private fun buildYouLyMeasureConfig(
    assembled: YouLyAssembledLyrics,
    textMeasurer: TextMeasurer,
    density: Density,
    fontFamily: FontFamily?,
    viewportWidthPx: Float,
    viewportHeightPx: Float,
    fontSizePx: Float,
    showTranslation: Boolean,
    showTransliteration: Boolean,
    isSynced: Boolean,
    lightweight: Boolean,
    anchorTopRatio: Float,
    lineSpacingDp: Dp,
    bgSpacingDp: Dp,
): YouLyMeasureConfig {
    val safeWidth = max(1f, viewportWidthPx)
    val safeHeight = max(1f, viewportHeightPx)
    val isPlainTextMode = !isSynced

    val containerMarginHorizPx = round(with(density) { YOULY_CONTAINER_MARGIN_H_DP.toPx() })
    val innerPadHorizPx = round(with(density) { YOULY_INNER_PAD_H_DP.toPx() })
    val innerPadTopPx = round(with(density) { YOULY_INNER_PAD_TOP_DP.toPx() })
    val innerPadBottomPx = round(with(density) { YOULY_INNER_PAD_BOTTOM_DP.toPx() })
    val baseSidePadPx = containerMarginHorizPx + innerPadHorizPx

    val scrollPaddingTopPx = max(0f, round(safeHeight * anchorTopRatio) - innerPadTopPx)
    val linesColumnTopPx = if (isPlainTextMode) {
        round(with(density) { YOULY_STATIC_TOP_MARGIN_DP.toPx() })
    } else {
        scrollPaddingTopPx
    }
    val lineBetweenSpacingPx = if (isPlainTextMode) {
        val staticSpacingDp = if (lineSpacingDp == YOULY_BETWEEN_LINE_SPACING_DP) {
            YOULY_STATIC_BETWEEN_LINE_SPACING_DP
        } else {
            lineSpacingDp + 6.dp
        }
        max(0f, round(with(density) { staticSpacingDp.toPx() }) - innerPadTopPx - innerPadBottomPx)
    } else {
        max(0f, round(with(density) { lineSpacingDp.toPx() }) - innerPadTopPx - innerPadBottomPx)
    }

    val containerWidthPx = max(40f, safeWidth - containerMarginHorizPx * 2f)
    val dualExtraInsetPx = round(containerWidthPx * (1f - YOULY_DUET_WIDTH_PERCENT))

    val mainFontSizeSp = with(density) { fontSizePx.toSp() }
    val mainLineHeightSp = with(density) { round(fontSizePx * 1.22f).toSp() }
    val bgFontSizePx = round(fontSizePx * YOULY_SECONDARY_TEXT_RATIO)
    val bgFontSizeSp = with(density) { bgFontSizePx.toSp() }
    val bgLineHeightSp = with(density) { round(bgFontSizePx * 1.2f).toSp() }
    val subFontSizePx = round(fontSizePx * YOULY_SECONDARY_TEXT_RATIO)
    val subFontSizeSp = with(density) { subFontSizePx.toSp() }
    val subLineHeightSp = with(density) { round(subFontSizePx * 1.3f).toSp() }
    val bgSubFontSizePx = max(10f, round(fontSizePx * 0.6f * 0.6f))
    val bgSubFontSizeSp = with(density) { bgSubFontSizePx.toSp() }
    val bgSubLineHeightSp = with(density) { round(bgSubFontSizePx * 1.3f).toSp() }
    val bgTransFontSizePx = round(fontSizePx * 0.52f)
    val bgTransFontSizeSp = with(density) { bgTransFontSizePx.toSp() }
    val bgTransLineHeightSp = with(density) { round(bgTransFontSizePx * 1.3f).toSp() }

    val sylPadX = round(fontSizePx * 0.25f)
    val growSylPadX = max(sylPadX, ceil(fontSizePx * 0.45f))
    val bgPadX = round(bgFontSizePx * 0.25f)
    val bgSubPadX = round(bgSubFontSizePx * 0.25f)
    val bgWrapPadPx = round(with(density) { bgSpacingDp.toPx() })

    val mainStyleLtr = TextStyle(
        fontFamily = fontFamily,
        fontSize = mainFontSizeSp,
        lineHeight = mainLineHeightSp,
        fontWeight = FontWeight.Bold,
        fontFeatureSettings = "\"liga\" 0",
        textMotion = TextMotion.Animated,
    )
    val mainStyleRtl = TextStyle(
        fontFamily = fontFamily,
        fontSize = mainFontSizeSp,
        lineHeight = mainLineHeightSp,
        fontWeight = FontWeight.Bold,
        letterSpacing = 0.sp,
        textMotion = TextMotion.Animated,
    )
    val bgStyleLtr = TextStyle(
        fontFamily = fontFamily,
        fontSize = bgFontSizeSp,
        lineHeight = bgLineHeightSp,
        fontWeight = FontWeight.Bold,
        fontFeatureSettings = "\"liga\" 0",
        textMotion = TextMotion.Animated,
    )
    val bgStyleRtl = TextStyle(
        fontFamily = fontFamily,
        fontSize = bgFontSizeSp,
        lineHeight = bgLineHeightSp,
        fontWeight = FontWeight.Bold,
        letterSpacing = 0.sp,
        textMotion = TextMotion.Animated,
    )
    val subStyle = TextStyle(
        fontFamily = fontFamily,
        fontSize = subFontSizeSp,
        lineHeight = subLineHeightSp,
        fontWeight = FontWeight.SemiBold,
    )
    val bgSubStyle = TextStyle(
        fontFamily = fontFamily,
        fontSize = bgSubFontSizeSp,
        lineHeight = bgSubLineHeightSp,
        fontWeight = FontWeight.SemiBold,
    )
    val bgTransStyle = TextStyle(
        fontFamily = fontFamily,
        fontSize = bgTransFontSizeSp,
        lineHeight = bgTransLineHeightSp,
        fontWeight = FontWeight.SemiBold,
    )

    // Preserve trailing space advance on Android TextMeasurer using NBSP (\u00A0).
    val spaceWidthMain = measureTextWidth(textMeasurer, "\u00A0", mainStyleLtr)
    val spaceWidthBg = measureTextWidth(textMeasurer, "\u00A0", bgStyleLtr)
    val spaceWidthSub = measureTextWidth(textMeasurer, "\u00A0", subStyle)
    val spaceWidthBgSub = measureTextWidth(textMeasurer, "\u00A0", bgSubStyle)

    return YouLyMeasureConfig(
        safeWidth = safeWidth,
        safeHeight = safeHeight,
        isPlainTextMode = isPlainTextMode,
        containerMarginHorizPx = containerMarginHorizPx,
        innerPadHorizPx = innerPadHorizPx,
        innerPadTopPx = innerPadTopPx,
        innerPadBottomPx = innerPadBottomPx,
        baseSidePadPx = baseSidePadPx,
        scrollPaddingTopPx = scrollPaddingTopPx,
        linesColumnTopPx = linesColumnTopPx,
        lineBetweenSpacingPx = lineBetweenSpacingPx,
        dualExtraInsetPx = dualExtraInsetPx,
        fontSizePx = fontSizePx,
        bgFontSizePx = bgFontSizePx,
        subFontSizePx = subFontSizePx,
        bgSubFontSizePx = bgSubFontSizePx,
        sylPadX = sylPadX,
        growSylPadX = growSylPadX,
        bgPadX = bgPadX,
        bgSubPadX = bgSubPadX,
        bgWrapPadPx = bgWrapPadPx,
        mainStyleLtr = mainStyleLtr,
        mainStyleRtl = mainStyleRtl,
        bgStyleLtr = bgStyleLtr,
        bgStyleRtl = bgStyleRtl,
        subStyle = subStyle,
        bgSubStyle = bgSubStyle,
        bgTransStyle = bgTransStyle,
        spaceWidthMain = spaceWidthMain,
        spaceWidthBg = spaceWidthBg,
        spaceWidthSub = spaceWidthSub,
        spaceWidthBgSub = spaceWidthBgSub,
        mainFadeWidth = 0.88 * fontSizePx.toDouble(),
        showTranslation = showTranslation,
        showTransliteration = showTransliteration,
        lightweight = lightweight,
        isDualSide = assembled.isDualSide,
        isMixedDirection = assembled.isMixedDirection,
        isWordByWord = assembled.isWordByWord,
    )
}

private fun measureMainLineTracks(
    line: YouLyTimedLine,
    cfg: YouLyMeasureConfig,
    textMeasurer: TextMeasurer,
    mainStyle: TextStyle,
    flowWidth: Float,
    isRightAligned: Boolean,
    targetRight: Boolean,
    isJoining: Boolean,
    lineWordByWord: Boolean,
): MainTracksResult {
    val mainTranslitSource = when {
        !cfg.showTransliteration -> emptyList()
        line.translitSyllables.isNotEmpty() -> line.translitSyllables
        lineWordByWord && line.syllables.any { !it.isBackground && !it.romanizedText.isNullOrBlank() } -> line.syllables
        else -> emptyList()
    }
    val mainTranslitSample = buildString {
        for (s in mainTranslitSource) {
            if (!s.isBackground) append(s.romanizedText ?: s.text)
        }
    }.ifBlank { line.romanizedText.orEmpty() }
    val mainTranslitIsRtl = isRtlText(mainTranslitSample)
    val mainTranslitJoining = hasJoiningScript(mainTranslitSample) || mainTranslitIsRtl
    val mainTranslitTargetRight = resolveSubtextRightAligned(
        subText = mainTranslitSample,
        isRom = true,
        lineIsRtl = line.isRtl,
        isRightAligned = isRightAligned,
        isDualSide = cfg.isDualSide,
        isMixedDirection = cfg.isMixedDirection,
    )

    val hasInlinePerSylTranslit = cfg.showTransliteration &&
        lineWordByWord &&
        !line.isRtl &&
        !mainTranslitIsRtl &&
        line.translitSyllables.isEmpty() &&
        line.syllables.any { !it.isBackground && !it.romanizedText.isNullOrBlank() }

    val useRtlSubrows = cfg.showTransliteration &&
        lineWordByWord &&
        mainTranslitSource.isNotEmpty() &&
        !hasInlinePerSylTranslit &&
        (line.isRtl || mainTranslitIsRtl)

    val mainTrack: MeasuredTrackLayout
    val rubyTrack: MeasuredTrackLayout
    val translitTrack: MeasuredTrackLayout
    if (useRtlSubrows) {
        val (mTrack, tTrack) = layoutInterleavedRtlTracks(
            mainSyllables = line.syllables,
            translitSyllables = mainTranslitSource,
            mainStyle = mainStyle,
            subStyle = cfg.subStyle,
            textMeasurer = textMeasurer,
            flowWidth = flowWidth,
            padX = cfg.sylPadX,
            growPadX = cfg.growSylPadX,
            subPadX = cfg.bgSubPadX,
            spaceWidthMain = cfg.spaceWidthMain,
            spaceWidthSub = cfg.spaceWidthSub,
            mainRowHeightPx = round(cfg.fontSizePx * 1.22f),
            subRowHeightPx = round(cfg.subFontSizePx * 1.3f),
            fontSizePx = cfg.fontSizePx,
            subFontSizePx = cfg.subFontSizePx,
            fadeWidth = cfg.mainFadeWidth,
            lineStartMs = line.startTimeMs,
            mainTargetRight = targetRight,
            translitTargetRight = mainTranslitTargetRight,
            mainIsRtl = line.isRtl,
            mainIsJoining = isJoining,
            translitIsRtl = mainTranslitIsRtl,
            translitIsJoining = mainTranslitJoining,
            lightweight = cfg.lightweight,
        )
        mainTrack = mTrack
        rubyTrack = EmptyTrackLayout
        translitTrack = tTrack
    } else if (hasInlinePerSylTranslit) {
        val (mTrack, rTrack) = layoutMainWithInlineRuby(
            syllables = line.syllables,
            isBackground = false,
            mainTrackId = 0,
            rubyTrackId = 3,
            mainStyle = mainStyle,
            rubyStyle = cfg.subStyle,
            rubyGapPx = round(cfg.fontSizePx * 0.06f),
            textMeasurer = textMeasurer,
            flowWidth = flowWidth,
            padX = cfg.sylPadX,
            growPadX = cfg.growSylPadX,
            rubyPadX = cfg.bgSubPadX,
            spaceWidthMain = cfg.spaceWidthMain,
            spaceWidthRuby = cfg.spaceWidthSub,
            mainRowHeightPx = round(cfg.fontSizePx * 1.22f),
            rubyRowHeightPx = round(cfg.subFontSizePx * 1.3f),
            fontSizePx = cfg.fontSizePx.toDouble(),
            fadeWidth = cfg.mainFadeWidth,
            lineStartMs = line.startTimeMs,
            targetRight = targetRight,
            isRtl = line.isRtl,
            isJoiningScript = isJoining,
            rubyIsRtl = mainTranslitIsRtl,
            rubyIsJoining = mainTranslitJoining,
            lightweight = cfg.lightweight,
        )
        mainTrack = mTrack
        rubyTrack = rTrack
        translitTrack = EmptyTrackLayout
    } else {
        mainTrack = if (lineWordByWord) {
            layoutTrackSyllables(
                syllables = line.syllables,
                isBackground = false,
                isPronunciation = false,
                track = 0,
                style = mainStyle,
                rubyStyle = null,
                rubyGapPx = 0f,
                textMeasurer = textMeasurer,
                flowWidth = flowWidth,
                padX = cfg.sylPadX,
                growPadX = cfg.growSylPadX,
                spaceWidth = cfg.spaceWidthMain,
                rowHeightPx = round(cfg.fontSizePx * 1.22f),
                fontSizePx = cfg.fontSizePx.toDouble(),
                fadeWidth = cfg.mainFadeWidth,
                lineStartMs = line.startTimeMs,
                targetRight = targetRight,
                isRtl = line.isRtl,
                isJoiningScript = isJoining,
                lightweight = cfg.lightweight,
            )
        } else {
            EmptyTrackLayout
        }
        rubyTrack = EmptyTrackLayout
        translitTrack = if (mainTranslitSource.isNotEmpty()) {
            layoutTrackSyllables(
                syllables = mainTranslitSource,
                isBackground = false,
                isPronunciation = true,
                track = 2,
                style = cfg.subStyle,
                rubyStyle = null,
                rubyGapPx = 0f,
                textMeasurer = textMeasurer,
                flowWidth = flowWidth,
                padX = cfg.bgSubPadX,
                growPadX = cfg.bgSubPadX,
                spaceWidth = cfg.spaceWidthSub,
                rowHeightPx = round(cfg.subFontSizePx * 1.3f),
                fontSizePx = cfg.subFontSizePx.toDouble(),
                fadeWidth = cfg.mainFadeWidth,
                lineStartMs = line.startTimeMs,
                targetRight = mainTranslitTargetRight,
                isRtl = mainTranslitIsRtl,
                isJoiningScript = mainTranslitJoining,
                lightweight = cfg.lightweight,
            )
        } else {
            EmptyTrackLayout
        }
    }

    return MainTracksResult(
        mainTrack = mainTrack,
        rubyTrack = rubyTrack,
        translitTrack = translitTrack,
        useRtlSubrows = useRtlSubrows,
        hasInlinePerSylTranslit = hasInlinePerSylTranslit,
    )
}

private fun measureBgLineTracks(
    line: YouLyTimedLine,
    cfg: YouLyMeasureConfig,
    textMeasurer: TextMeasurer,
    bgStyle: TextStyle,
    flowWidth: Float,
    isRightAligned: Boolean,
    targetRight: Boolean,
    isJoining: Boolean,
    lineWordByWord: Boolean,
): BgTracksResult {
    val bgTranslitSource = when {
        !cfg.showTransliteration || !line.hasBackgroundVocals -> emptyList()
        line.translitSyllables.isNotEmpty() -> line.translitSyllables
        lineWordByWord && line.syllables.any { it.isBackground && !it.romanizedText.isNullOrBlank() } -> line.syllables
        else -> emptyList()
    }
    val bgTranslitSample = buildString {
        for (s in bgTranslitSource) {
            if (s.isBackground) append(s.romanizedText ?: s.text)
        }
    }.ifBlank { line.bgRomanizedText.orEmpty() }
    val bgTranslitIsRtl = isRtlText(bgTranslitSample)
    val bgTranslitJoining = hasJoiningScript(bgTranslitSample) || bgTranslitIsRtl
    val bgTranslitTargetRight = resolveSubtextRightAligned(
        subText = bgTranslitSample,
        isRom = true,
        lineIsRtl = line.isRtl,
        isRightAligned = isRightAligned,
        isDualSide = cfg.isDualSide,
        isMixedDirection = cfg.isMixedDirection,
    )
    val bgHasInlinePerSylTranslit = cfg.showTransliteration &&
        lineWordByWord &&
        line.hasBackgroundVocals &&
        !line.isRtl &&
        !bgTranslitIsRtl &&
        line.translitSyllables.isEmpty() &&
        line.syllables.any { it.isBackground && !it.romanizedText.isNullOrBlank() }

    val bgTrack: MeasuredTrackLayout
    val bgRubyTrack: MeasuredTrackLayout
    if (bgHasInlinePerSylTranslit) {
        val (bTrack, brTrack) = layoutMainWithInlineRuby(
            syllables = line.syllables,
            isBackground = true,
            mainTrackId = 1,
            rubyTrackId = 4,
            mainStyle = bgStyle,
            rubyStyle = cfg.bgSubStyle,
            rubyGapPx = round(cfg.bgFontSizePx * 0.06f),
            textMeasurer = textMeasurer,
            flowWidth = flowWidth,
            padX = cfg.bgPadX,
            growPadX = cfg.bgPadX,
            rubyPadX = cfg.bgSubPadX,
            spaceWidthMain = cfg.spaceWidthBg,
            spaceWidthRuby = cfg.spaceWidthBgSub,
            mainRowHeightPx = round(cfg.bgFontSizePx * 1.2f),
            rubyRowHeightPx = round(cfg.bgSubFontSizePx * 1.3f),
            fontSizePx = cfg.bgFontSizePx.toDouble(),
            fadeWidth = cfg.mainFadeWidth,
            lineStartMs = line.startTimeMs,
            targetRight = targetRight,
            isRtl = line.isRtl,
            isJoiningScript = isJoining,
            rubyIsRtl = bgTranslitIsRtl,
            rubyIsJoining = bgTranslitJoining,
            lightweight = cfg.lightweight,
        )
        bgTrack = bTrack
        bgRubyTrack = brTrack
    } else {
        bgTrack = if (lineWordByWord && line.hasBackgroundVocals) {
            layoutTrackSyllables(
                syllables = line.syllables,
                isBackground = true,
                isPronunciation = false,
                track = 1,
                style = bgStyle,
                rubyStyle = null,
                rubyGapPx = 0f,
                textMeasurer = textMeasurer,
                flowWidth = flowWidth,
                padX = cfg.bgPadX,
                growPadX = cfg.bgPadX,
                spaceWidth = cfg.spaceWidthBg,
                rowHeightPx = round(cfg.bgFontSizePx * 1.2f),
                fontSizePx = cfg.bgFontSizePx.toDouble(),
                fadeWidth = cfg.mainFadeWidth,
                lineStartMs = line.startTimeMs,
                targetRight = targetRight,
                isRtl = line.isRtl,
                isJoiningScript = isJoining,
                lightweight = true,
            )
        } else {
            EmptyTrackLayout
        }
        bgRubyTrack = EmptyTrackLayout
    }

    val bgTranslitTrack = if (bgTranslitSource.isNotEmpty() && !bgHasInlinePerSylTranslit) {
        layoutTrackSyllables(
            syllables = bgTranslitSource,
            isBackground = true,
            isPronunciation = true,
            track = 5,
            style = cfg.bgSubStyle,
            rubyStyle = null,
            rubyGapPx = 0f,
            textMeasurer = textMeasurer,
            flowWidth = flowWidth,
            padX = cfg.bgSubPadX,
            growPadX = cfg.bgSubPadX,
            spaceWidth = cfg.spaceWidthBgSub,
            rowHeightPx = round(cfg.bgSubFontSizePx * 1.3f),
            fontSizePx = cfg.bgSubFontSizePx.toDouble(),
            fadeWidth = cfg.mainFadeWidth,
            lineStartMs = line.startTimeMs,
            targetRight = bgTranslitTargetRight,
            isRtl = bgTranslitIsRtl,
            isJoiningScript = bgTranslitJoining,
            lightweight = cfg.lightweight,
        )
    } else {
        EmptyTrackLayout
    }

    return BgTracksResult(
        bgTrack = bgTrack,
        bgRubyTrack = bgRubyTrack,
        bgTranslitTrack = bgTranslitTrack,
        bgHasInlinePerSylTranslit = bgHasInlinePerSylTranslit,
    )
}

private fun measureYouLyLine(
    line: YouLyTimedLine,
    runningY: Float,
    cfg: YouLyMeasureConfig,
    textMeasurer: TextMeasurer,
): MeasuredLineLayout {
    val isMixedDual = cfg.isMixedDirection && cfg.isDualSide
    val isRightAligned = line.singerSide == "singer-right"
    val isSingerLeft = line.singerSide == "singer-left"
    val originIsRight = (isRightAligned && !line.isRtl) ||
        (line.isRtl && !isRightAligned && !isMixedDual) ||
        (isMixedDual && line.isRtl && isRightAligned)
    val targetRight = if (isMixedDual) {
        isRightAligned
    } else if (line.isRtl) {
        !isRightAligned
    } else {
        isRightAligned
    }

    val padRight20 = cfg.isDualSide && (
        (!line.isRtl && !isRightAligned && isSingerLeft) ||
            (!isMixedDual && line.isRtl && isRightAligned) ||
            (isMixedDual && line.isRtl && !isRightAligned && isSingerLeft)
        )
    val padLeft20 = cfg.isDualSide && (
        (!line.isRtl && isRightAligned) ||
            (!isMixedDual && line.isRtl && !isRightAligned && isSingerLeft) ||
            (isMixedDual && line.isRtl && isRightAligned)
        )
    val innerPadLeft = if (padLeft20) cfg.innerPadHorizPx + cfg.dualExtraInsetPx else cfg.innerPadHorizPx
    val innerPadRight = if (padRight20) cfg.innerPadHorizPx + cfg.dualExtraInsetPx else cfg.innerPadHorizPx
    val padLeft = cfg.containerMarginHorizPx + innerPadLeft
    val padRight = cfg.containerMarginHorizPx + innerPadRight
    val flowWidth = max(40f, cfg.safeWidth - padLeft - padRight)

    if (line.isMetadata) {
        return MeasuredLineLayout(
            line = line,
            offsetTopPx = runningY,
            offsetHeightPx = 0f,
            contentWidthPx = flowWidth,
            containerMarginHorizPx = cfg.containerMarginHorizPx,
            innerPadLeftPx = cfg.innerPadHorizPx,
            innerPadRightPx = cfg.innerPadHorizPx,
            innerPadTopPx = 0f,
            innerPadBottomPx = 0f,
            lineBetweenSpacingPx = 0f,
            padLeftPx = cfg.baseSidePadPx,
            padRightPx = cfg.baseSidePadPx,
            isRightAligned = isRightAligned,
            originIsRight = originIsRight,
            targetRight = targetRight,
            isJoiningScript = false,
            isInterleavedRtlSubrows = false,
            romanizedRightAligned = targetRight,
            translatedRightAligned = targetRight,
            bgRomanizedRightAligned = targetRight,
            bgTranslatedRightAligned = targetRight,
            bgHeightPx = 0f,
            bgTrack = EmptyTrackLayout,
            bgTranslitTrack = EmptyTrackLayout,
            mainTrack = EmptyTrackLayout,
            translitTrack = EmptyTrackLayout,
            plainTextHeightPx = 0f,
            romanizedHeightPx = 0f,
            translatedHeightPx = 0f,
            bgRomanizedHeightPx = 0f,
            bgTranslatedHeightPx = 0f,
        )
    }

    if (line.isGap) {
        val gapH = round(cfg.fontSizePx * 1.8f)
        return MeasuredLineLayout(
            line = line,
            offsetTopPx = runningY,
            offsetHeightPx = gapH,
            contentWidthPx = flowWidth,
            containerMarginHorizPx = cfg.containerMarginHorizPx,
            innerPadLeftPx = innerPadLeft,
            innerPadRightPx = innerPadRight,
            innerPadTopPx = 0f,
            innerPadBottomPx = 0f,
            lineBetweenSpacingPx = 0f,
            padLeftPx = padLeft,
            padRightPx = padRight,
            isRightAligned = isRightAligned,
            originIsRight = originIsRight,
            targetRight = targetRight,
            isJoiningScript = false,
            isInterleavedRtlSubrows = false,
            romanizedRightAligned = targetRight,
            translatedRightAligned = targetRight,
            bgRomanizedRightAligned = targetRight,
            bgTranslatedRightAligned = targetRight,
            bgHeightPx = 0f,
            bgTrack = EmptyTrackLayout,
            bgTranslitTrack = EmptyTrackLayout,
            mainTrack = EmptyTrackLayout,
            translitTrack = EmptyTrackLayout,
            plainTextHeightPx = 0f,
            romanizedHeightPx = 0f,
            translatedHeightPx = 0f,
            bgRomanizedHeightPx = 0f,
            bgTranslatedHeightPx = 0f,
        )
    }

    val isJoining = hasJoiningScript(line.text) || line.isRtl
    val mainStyle = if (isJoining) cfg.mainStyleRtl else cfg.mainStyleLtr
    val bgStyle = if (isJoining) cfg.bgStyleRtl else cfg.bgStyleLtr
    val lineWordByWord = cfg.isWordByWord && !cfg.isPlainTextMode && line.syllables.isNotEmpty()

    val mainRes = measureMainLineTracks(
        line = line,
        cfg = cfg,
        textMeasurer = textMeasurer,
        mainStyle = mainStyle,
        flowWidth = flowWidth,
        isRightAligned = isRightAligned,
        targetRight = targetRight,
        isJoining = isJoining,
        lineWordByWord = lineWordByWord,
    )
    val bgRes = measureBgLineTracks(
        line = line,
        cfg = cfg,
        textMeasurer = textMeasurer,
        bgStyle = bgStyle,
        flowWidth = flowWidth,
        isRightAligned = isRightAligned,
        targetRight = targetRight,
        isJoining = isJoining,
        lineWordByWord = lineWordByWord,
    )

    val subTopPadPx = round(cfg.fontSizePx * 0.2f)
    val plainTextHeightPx = if (!lineWordByWord && line.text.isNotBlank()) {
        measureWrappedHeight(textMeasurer, line.text, mainStyle, flowWidth)
    } else {
        0f
    }

    val romanizedRightAligned = resolveSubtextRightAligned(
        subText = line.romanizedText.orEmpty(),
        isRom = true,
        lineIsRtl = line.isRtl,
        isRightAligned = isRightAligned,
        isDualSide = cfg.isDualSide,
        isMixedDirection = cfg.isMixedDirection,
    )
    val translatedRightAligned = resolveSubtextRightAligned(
        subText = line.translatedText.orEmpty(),
        isRom = false,
        lineIsRtl = line.isRtl,
        isRightAligned = isRightAligned,
        isDualSide = cfg.isDualSide,
        isMixedDirection = cfg.isMixedDirection,
    )
    val bgRomanizedRightAligned = resolveSubtextRightAligned(
        subText = line.bgRomanizedText.orEmpty(),
        isRom = true,
        lineIsRtl = line.isRtl,
        isRightAligned = isRightAligned,
        isDualSide = cfg.isDualSide,
        isMixedDirection = cfg.isMixedDirection,
    )
    val bgTranslatedRightAligned = resolveSubtextRightAligned(
        subText = line.bgTranslatedText.orEmpty(),
        isRom = false,
        lineIsRtl = line.isRtl,
        isRightAligned = isRightAligned,
        isDualSide = cfg.isDualSide,
        isMixedDirection = cfg.isMixedDirection,
    )

    val romanizedHeightPx = if (cfg.showTransliteration && !mainRes.hasInlinePerSylTranslit && mainRes.translitTrack.boxes.isEmpty() && !line.romanizedText.isNullOrBlank()) {
        measureWrappedHeight(textMeasurer, line.romanizedText, cfg.subStyle, flowWidth) + subTopPadPx
    } else {
        0f
    }
    val translatedHeightPx = if (cfg.showTranslation && !line.translatedText.isNullOrBlank()) {
        measureWrappedHeight(textMeasurer, line.translatedText, cfg.subStyle, flowWidth) + subTopPadPx
    } else {
        0f
    }
    val bgRomanizedHeightPx = if (cfg.showTransliteration && line.hasBackgroundVocals && !bgRes.bgHasInlinePerSylTranslit && bgRes.bgTranslitTrack.boxes.isEmpty() && !line.bgRomanizedText.isNullOrBlank()) {
        measureWrappedHeight(textMeasurer, line.bgRomanizedText, cfg.bgSubStyle, flowWidth)
    } else {
        0f
    }
    val bgTranslatedHeightPx = if (cfg.showTranslation && line.hasBackgroundVocals && !line.bgTranslatedText.isNullOrBlank()) {
        measureWrappedHeight(textMeasurer, line.bgTranslatedText, cfg.bgTransStyle, flowWidth)
    } else {
        0f
    }

    val bgContentH = bgRes.bgTrack.totalHeightPx + bgRes.bgTranslitTrack.totalHeightPx + bgRomanizedHeightPx + bgTranslatedHeightPx
    val bgHeightPx = if (bgContentH > 0f) bgContentH + cfg.bgWrapPadPx else 0f

    val separateTranslitH = if (!mainRes.useRtlSubrows && mainRes.translitTrack.boxes.isNotEmpty()) {
        mainRes.translitTrack.totalHeightPx + subTopPadPx
    } else {
        0f
    }
    val mainContentH = max(mainRes.mainTrack.totalHeightPx, plainTextHeightPx) +
        separateTranslitH +
        romanizedHeightPx +
        translatedHeightPx

    val lineHeightPx = mainContentH + cfg.innerPadTopPx + cfg.innerPadBottomPx + cfg.lineBetweenSpacingPx

    return MeasuredLineLayout(
        line = line,
        offsetTopPx = runningY,
        offsetHeightPx = lineHeightPx,
        contentWidthPx = flowWidth,
        containerMarginHorizPx = cfg.containerMarginHorizPx,
        innerPadLeftPx = innerPadLeft,
        innerPadRightPx = innerPadRight,
        innerPadTopPx = cfg.innerPadTopPx,
        innerPadBottomPx = cfg.innerPadBottomPx,
        lineBetweenSpacingPx = cfg.lineBetweenSpacingPx,
        padLeftPx = padLeft,
        padRightPx = padRight,
        isRightAligned = isRightAligned,
        originIsRight = originIsRight,
        targetRight = targetRight,
        isJoiningScript = isJoining,
        isInterleavedRtlSubrows = mainRes.useRtlSubrows,
        romanizedRightAligned = romanizedRightAligned,
        translatedRightAligned = translatedRightAligned,
        bgRomanizedRightAligned = bgRomanizedRightAligned,
        bgTranslatedRightAligned = bgTranslatedRightAligned,
        bgHeightPx = bgHeightPx,
        bgWrapPadPx = cfg.bgWrapPadPx,
        bgTrack = bgRes.bgTrack,
        bgRubyTrack = bgRes.bgRubyTrack,
        bgTranslitTrack = bgRes.bgTranslitTrack,
        mainTrack = mainRes.mainTrack,
        rubyTrack = mainRes.rubyTrack,
        translitTrack = mainRes.translitTrack,
        plainTextHeightPx = plainTextHeightPx,
        romanizedHeightPx = romanizedHeightPx,
        translatedHeightPx = translatedHeightPx,
        bgRomanizedHeightPx = bgRomanizedHeightPx,
        bgTranslatedHeightPx = bgTranslatedHeightPx,
    )
}

internal fun measureYouLySongLayout(
    assembled: YouLyAssembledLyrics,
    textMeasurer: TextMeasurer,
    density: Density,
    fontFamily: FontFamily?,
    viewportWidthPx: Float,
    viewportHeightPx: Float,
    fontSizePx: Float,
    showTranslation: Boolean,
    showTransliteration: Boolean,
    isSynced: Boolean,
    lightweight: Boolean,
    anchorTopRatio: Float = YOULY_ANCHOR_TOP_RATIO,
    lineSpacingDp: Dp = YOULY_BETWEEN_LINE_SPACING_DP,
    bgSpacingDp: Dp = YOULY_BG_MARGIN_TOP_DP,
): MeasuredSongLayout {
    val cfg = buildYouLyMeasureConfig(
        assembled = assembled,
        textMeasurer = textMeasurer,
        density = density,
        fontFamily = fontFamily,
        viewportWidthPx = viewportWidthPx,
        viewportHeightPx = viewportHeightPx,
        fontSizePx = fontSizePx,
        showTranslation = showTranslation,
        showTransliteration = showTransliteration,
        isSynced = isSynced,
        lightweight = lightweight,
        anchorTopRatio = anchorTopRatio,
        lineSpacingDp = lineSpacingDp,
        bgSpacingDp = bgSpacingDp,
    )
    val measuredLines = ArrayList<MeasuredLineLayout>(assembled.lines.size)
    var runningY = cfg.linesColumnTopPx

    for (line in assembled.lines) {
        val measured = measureYouLyLine(line, runningY, cfg, textMeasurer)
        measuredLines.add(measured)
        if (!line.isMetadata && !line.isGap) {
            runningY += measured.offsetHeightPx
        }
    }

    val scrollHeightPx = runningY + if (cfg.isPlainTextMode) round(cfg.fontSizePx * 2f) else round(cfg.safeHeight)
    return MeasuredSongLayout(
        lines = measuredLines,
        linesColumnTopPx = cfg.linesColumnTopPx,
        scrollHeightPx = scrollHeightPx,
        scrollPaddingTopPx = cfg.scrollPaddingTopPx,
        fontSizePx = cfg.fontSizePx,
        containerMarginHorizPx = cfg.containerMarginHorizPx,
        innerPadHorizPx = cfg.innerPadHorizPx,
        baseSidePadPx = cfg.baseSidePadPx,
        isPlainTextMode = cfg.isPlainTextMode,
    )
}

private fun layoutTrackSyllables(
    syllables: List<YouLyTimedSyllable>,
    isBackground: Boolean,
    isPronunciation: Boolean,
    track: Int,
    style: TextStyle,
    rubyStyle: TextStyle? = null,
    rubyGapPx: Float = 0f,
    textMeasurer: TextMeasurer,
    flowWidth: Float,
    padX: Float,
    growPadX: Float,
    spaceWidth: Float,
    rowHeightPx: Float,
    fontSizePx: Double,
    fadeWidth: Double,
    lineStartMs: Double,
    targetRight: Boolean,
    isRtl: Boolean,
    isJoiningScript: Boolean = false,
    lightweight: Boolean,
): MeasuredTrackLayout {
    data class RawPiece(
        val arrayIdx: Int,
        val syl: YouLyTimedSyllable,
        val displayText: String,
        val widthPx: Float,
        val cellWidthPx: Float,
        val mainOffsetX: Float,
        val mainHeightPx: Float,
        val heightPx: Float,
        val padPx: Float,
        val gapAfterPx: Float,
        val graphemes: List<MeasuredGrapheme>,
        val wordGroupStartMs: Double,
        val wordGroupDurationMs: Double,
        val wordCharLen: Int,
        val sylCharLen: Int,
        val isSubSyllable: Boolean,
        val isSplitScript: Boolean,
        val textLayout: TextLayoutResult?,
        val rubyText: String?,
        val rubyLayout: TextLayoutResult?,
        val rubyWidthPx: Float,
        val rubyOffsetX: Float,
    )

    val groupStartMap = HashMap<Int, Double>()
    val groupEndMap = HashMap<Int, Double>()
    val groupCharLenMap = HashMap<Int, Int>()
    for (syl in syllables) {
        if (syl.isBackground != isBackground) continue
        val gid = syl.wordGroupIdx
        val sStart = syl.startTimeMs
        val sEnd = max(sStart + max(1.0, syl.durationMs), syl.endTimeMs)
        groupStartMap[gid] = minOf(groupStartMap[gid] ?: sStart, sStart)
        groupEndMap[gid] = max(groupEndMap[gid] ?: sEnd, sEnd)
        val rawText = if (isPronunciation) (syl.romanizedText ?: syl.text) else syl.text
        groupCharLenMap[gid] = (groupCharLenMap[gid] ?: 0) + rawText.trimEnd(' ', '\u00A0').length
    }

    val pieces = ArrayList<RawPiece>(syllables.size)
    for ((idx, syl) in syllables.withIndex()) {
        if (syl.isBackground != isBackground) continue
        val rawText = if (isPronunciation) (syl.romanizedText ?: syl.text) else syl.text
        val hasTrailingSpace = rawText.endsWith(' ') || rawText.endsWith('\u00A0') ||
            (isPronunciation && (syl.text.endsWith(' ') || syl.text.endsWith('\u00A0')))
        val trimmed = rawText.trimEnd(' ', '\u00A0')
        if (trimmed.isEmpty() && !hasTrailingSpace) continue

        val measured = if (trimmed.isNotEmpty()) {
            textMeasurer.measure(
                text = trimmed,
                style = style,
                maxLines = 1,
                softWrap = false,
            )
        } else {
            null
        }
        val w = measured?.size?.width?.toFloat() ?: 0f
        val mainH = measured?.size?.height?.toFloat()?.coerceAtLeast(rowHeightPx) ?: rowHeightPx
        val rubyRaw = if (rubyStyle != null && !isPronunciation) syl.romanizedText?.trim() else null
        val rubyMeasured = if (rubyStyle != null && !rubyRaw.isNullOrEmpty()) {
            textMeasurer.measure(
                text = rubyRaw,
                style = rubyStyle,
                maxLines = 1,
                softWrap = false,
            )
        } else {
            null
        }
        val rubyW = rubyMeasured?.size?.width?.toFloat() ?: 0f
        val rubyH = rubyMeasured?.size?.height?.toFloat() ?: 0f
        val cellW = max(w, rubyW)
        // Align start (left for LTR, right for RTL) when paired with transliteration.
        val mainOffX = if (isRtl && cellW > w) cellW - w else 0f
        val rubyOffX = if (isRtl && cellW > rubyW) cellW - rubyW else 0f
        val h = if (rubyMeasured != null) mainH + rubyGapPx + rubyH else mainH
        val gapAfter = if (hasTrailingSpace) spaceWidth else 0f

        val isGrow = !lightweight && !isBackground && !isPronunciation && syl.isGrowable && syl.graphemes.isNotEmpty()
        val pad = if (isGrow) growPadX else padX

        val graphemeList = ArrayList<MeasuredGrapheme>()
        if (isGrow && measured != null && trimmed.isNotEmpty()) {
            var nonSpaceIdx = 0
            var charCursor = 0
            for (g in syl.graphemes) {
                if (charCursor >= trimmed.length) break
                val stepLen = g.length.coerceAtMost(trimmed.length - charCursor)
                val sub = trimmed.substring(charCursor, charCursor + stepLen)
                val startX = measured.getHorizontalPosition(charCursor, usePrimaryDirection = true)
                val endX = measured.getHorizontalPosition(charCursor + stepLen, usePrimaryDirection = true)
                val localX = minOf(startX, endX)
                val advW = abs(endX - startX).coerceAtLeast(1f)
                charCursor += stepLen

                val isSpace = sub.isBlank()
                val gm = textMeasurer.measure(
                    text = sub,
                    style = style,
                    maxLines = 1,
                    softWrap = false,
                )
                val gw = gm.size.width.toFloat().coerceAtLeast(1f)
                val gh = gm.size.height.toFloat().coerceAtLeast(h)
                graphemeList.add(
                    MeasuredGrapheme(
                        text = sub,
                        isSpace = isSpace,
                        localX = localX,
                        widthPx = advW,
                        heightPx = gh,
                        pivotX = gw * 0.5f,
                        pivotY = gh * 0.8f,
                        nonSpaceIdx = if (isSpace) -1 else nonSpaceIdx++,
                        textLayout = gm,
                    )
                )
            }
        }

        val gid = syl.wordGroupIdx
        val grpStart = if (syl.wordDurationMs > 0.0) syl.wordStartMs else (groupStartMap[gid] ?: syl.startTimeMs)
        val grpDur = if (syl.wordDurationMs > 0.0) {
            syl.wordDurationMs
        } else {
            val grpEnd = groupEndMap[gid] ?: max(syl.startTimeMs + syl.durationMs, syl.endTimeMs)
            max(1.0, grpEnd - grpStart)
        }
        val sylCharLen = if (syl.sylCharLen > 0) syl.sylCharLen else max(1, trimmed.length)
        val wordCharLen = if (syl.wordCharLen > 0) syl.wordCharLen else max(1, groupCharLenMap[gid] ?: sylCharLen)
        val isSubSyl = if (syl.isSubSyllable || syl.isStandaloneSyl) {
            syl.isSubSyllable
        } else {
            gapAfter <= 0f && !isPronunciation && !syl.isWordEnd
        }

        pieces.add(
            RawPiece(
                arrayIdx = idx,
                syl = syl,
                displayText = trimmed,
                widthPx = w,
                cellWidthPx = cellW,
                mainOffsetX = mainOffX,
                mainHeightPx = mainH,
                heightPx = h,
                padPx = pad,
                gapAfterPx = gapAfter,
                graphemes = graphemeList,
                wordGroupStartMs = grpStart,
                wordGroupDurationMs = grpDur,
                wordCharLen = wordCharLen,
                sylCharLen = sylCharLen,
                isSubSyllable = isSubSyl,
                isSplitScript = syl.isSplitScript,
                textLayout = measured,
                rubyText = rubyRaw,
                rubyLayout = rubyMeasured,
                rubyWidthPx = rubyW,
                rubyOffsetX = rubyOffX,
            )
        )
    }

    if (pieces.isEmpty()) return EmptyTrackLayout

    val groups = ArrayList<List<RawPiece>>()
    var currentGroup = ArrayList<RawPiece>()
    var currentGroupId: Int? = null
    for (p in pieces) {
        if (currentGroupId != null && p.syl.wordGroupIdx != currentGroupId && currentGroup.isNotEmpty()) {
            groups.add(currentGroup)
            currentGroup = ArrayList()
        }
        currentGroupId = p.syl.wordGroupIdx
        currentGroup.add(p)
        if (p.gapAfterPx > 0f || p.syl.isWordEnd) {
            groups.add(currentGroup)
            currentGroup = ArrayList()
            currentGroupId = null
        }
    }
    if (currentGroup.isNotEmpty()) groups.add(currentGroup)

    val rows = ArrayList<MutableList<Pair<RawPiece, Float>>>()
    var activeRow = ArrayList<Pair<RawPiece, Float>>()
    var cursorX = 0f

    for (grp in groups) {
        val groupWidth = grp.sumOf { (it.cellWidthPx + it.gapAfterPx).toDouble() }.toFloat()
        if (activeRow.isNotEmpty() && cursorX + groupWidth > flowWidth) {
            rows.add(activeRow)
            activeRow = ArrayList()
            cursorX = 0f
        }
        for (p in grp) {
            if (activeRow.isNotEmpty() && cursorX + p.cellWidthPx > flowWidth) {
                rows.add(activeRow)
                activeRow = ArrayList()
                cursorX = 0f
            }
            activeRow.add(p to cursorX)
            cursorX += p.cellWidthPx + p.gapAfterPx
        }
    }
    if (activeRow.isNotEmpty()) rows.add(activeRow)

    val allBoxes = ArrayList<MeasuredSyllableBox>(pieces.size)
    val rowBoxLists = ArrayList<List<MeasuredSyllableBox>>(rows.size)
    var rowY = 0f

    for ((rowIdx, row) in rows.withIndex()) {
        val last = row.last()
        val rowContentW = last.second + last.first.cellWidthPx
        val rowMainH = row.maxOfOrNull { it.first.mainHeightPx } ?: rowHeightPx
        val rowH = row.maxOfOrNull { it.first.heightPx } ?: rowHeightPx
        val shift = if (targetRight) max(0f, flowWidth - rowContentW) else 0f

        val rowBoxes = ArrayList<MeasuredSyllableBox>(row.size)
        for ((i, entry) in row.withIndex()) {
            val (p, localX) = entry
            val alignedX = if (isRtl) {
                (rowContentW - (localX + p.cellWidthPx)) + shift
            } else {
                localX + shift
            }
            val readingDist = localX.toDouble()
            val nextLocalX = row.getOrNull(i + 1)?.second?.toDouble()
            val spanW = if (nextLocalX != null) {
                max(p.cellWidthPx.toDouble(), nextLocalX - readingDist)
            } else {
                p.cellWidthPx.toDouble()
            }
            val box = MeasuredSyllableBox(
                arrayIndex = p.arrayIdx,
                track = track,
                syllable = p.syl,
                displayText = p.displayText,
                widthPx = p.widthPx,
                heightPx = rowH,
                paddingPx = p.padPx,
                gapAfterPx = p.gapAfterPx,
                rowIndex = rowIdx,
                rowX = alignedX,
                rowY = rowY,
                readingDistPx = readingDist,
                spanWidthPx = spanW,
                graphemes = p.graphemes,
                wordGroupStartMs = p.wordGroupStartMs,
                wordGroupDurationMs = p.wordGroupDurationMs,
                wordCharLen = p.wordCharLen,
                sylCharLen = p.sylCharLen,
                isSubSyllable = p.isSubSyllable,
                isSplitScript = p.isSplitScript,
                textLayout = p.textLayout,
                rubyText = p.rubyText,
                rubyLayout = p.rubyLayout,
                rubyWidthPx = p.rubyWidthPx,
                rubyOffsetX = p.rubyOffsetX,
                rubyOffsetY = if (p.rubyLayout != null) rowMainH + rubyGapPx else 0f,
                mainOffsetX = p.mainOffsetX,
                cellWidthPx = p.cellWidthPx,
            )
            rowBoxes.add(box)
            allBoxes.add(box)
        }
        rowBoxLists.add(rowBoxes)
        rowY += rowH
    }

    // Include +500ms tail on split-script (CJK) lines so sweep/glow doesn't cut off early.
    var trackLineStart = lineStartMs
    var trackLineEnd = lineStartMs
    for (box in allBoxes) {
        val s = box.syllable
        if (trackLineStart <= 0.0 || s.startTimeMs < trackLineStart) {
            trackLineStart = min(trackLineStart, s.startTimeMs)
        }
        val end = max(s.startTimeMs + max(0.0, s.durationMs), s.endTimeMs)
        if (end > trackLineEnd) trackLineEnd = end
    }
    for (rowBoxes in rowBoxLists) {
        val lastBox = rowBoxes.lastOrNull() ?: continue
        if (lastBox.isSplitScript && !isPronunciation) {
            val end = max(lastBox.syllable.startTimeMs + max(0.0, lastBox.syllable.durationMs), lastBox.syllable.endTimeMs)
            val tailEnd = end + 500.0
            if (tailEnd > trackLineEnd) trackLineEnd = tailEnd
        }
    }
    val totalFadeDurationMs = max(1.0, trackLineEnd - trackLineStart)

    val timelines = ArrayList<RowSweepTimeline>(rowBoxLists.size)
    for (r in rowBoxLists.indices) {
        val rowBoxes = rowBoxLists[r]
        if (rowBoxes.isEmpty()) continue
        val nextRowFirst = rowBoxLists.getOrNull(r + 1)?.firstOrNull()
        val nextRowSnapMs = if (nextRowFirst != null && (isPronunciation || !nextRowFirst.isSplitScript)) {
            nextRowFirst.syllable.startTimeMs
        } else {
            Double.POSITIVE_INFINITY
        }
        timelines.add(
            buildRowSweepTimeline(
                rowIndex = r,
                boxes = rowBoxes,
                fadeWidth = fadeWidth,
                lineStartMs = trackLineStart,
                totalFadeDurationMs = totalFadeDurationMs,
                rowContainerWidth = flowWidth.toDouble(),
                nextRowSnapMs = nextRowSnapMs,
                isPronunciation = isPronunciation,
                applySpring = !lightweight,
            )
        )
    }

    // Group growable words across rows so multi-syllable wrapped words share one center.
    val growGroups = HashMap<Int, GrowableWordGroup>()
    if (!lightweight && !isBackground && !isPronunciation) {
        val groupChars = HashMap<Int, ArrayList<Pair<Int, Double>>>()
        val groupTiming = HashMap<Int, Pair<Double, Double>>()
        for (box in allBoxes) {
            if (!box.syllable.isGrowable || box.graphemes.isEmpty()) continue
            val gid = box.syllable.wordGroupIdx
            val list = groupChars.getOrPut(gid) { ArrayList() }
            var localNonSpace = 0
            for (g in box.graphemes) {
                if (!g.isSpace) {
                    list.add((box.syllable.charIndexOffset + localNonSpace) to (g.widthPx.toDouble() / max(1.0, fontSizePx)))
                    localNonSpace++
                }
            }
            if (!groupTiming.containsKey(gid)) {
                groupTiming[gid] = box.wordGroupStartMs to box.wordGroupDurationMs
            }
        }
        for ((gid, indexed) in groupChars) {
            val timing = groupTiming[gid] ?: continue
            if (indexed.isEmpty()) continue
            indexed.sortBy { it.first }
            val count = indexed.size
            val widthsEm = DoubleArray(count) { indexed[it].second }
            val rawDur = max(0.001, timing.second / 1000.0)
            val phaseDur = min(3.0, rawDur)
            val delay = min((0.4 * rawDur) / count, 0.4)
            val hold = (2.0 * rawDur) / count
            val wordSpanMs = ((count - 1) * delay + hold + phaseDur) * 1000.0
            growGroups[gid] = GrowableWordGroup(
                wordGroupIdx = gid,
                startMs = timing.first,
                durationMs = timing.second,
                charWidthsEm = widthsEm,
                wordSpanDurationMs = wordSpanMs,
            )
        }
    }

    return MeasuredTrackLayout(
        rowsCount = rows.size,
        totalHeightPx = rowY,
        fadeWidthPx = fadeWidth,
        boxes = allBoxes,
        rows = timelines,
        growGroups = growGroups,
        hasGrowable = growGroups.isNotEmpty(),
        isRtl = isRtl,
        isJoiningScript = isJoiningScript,
    )
}

/**
 * Lays out lyrics with inline per-syllable ruby/romanization as aligned mainTrack + rubyTrack pairs.
 */
private fun layoutMainWithInlineRuby(
    syllables: List<YouLyTimedSyllable>,
    isBackground: Boolean,
    mainTrackId: Int,
    rubyTrackId: Int,
    mainStyle: TextStyle,
    rubyStyle: TextStyle,
    rubyGapPx: Float,
    textMeasurer: TextMeasurer,
    flowWidth: Float,
    padX: Float,
    growPadX: Float,
    rubyPadX: Float,
    spaceWidthMain: Float,
    spaceWidthRuby: Float,
    mainRowHeightPx: Float,
    rubyRowHeightPx: Float,
    fontSizePx: Double,
    fadeWidth: Double,
    lineStartMs: Double,
    targetRight: Boolean,
    isRtl: Boolean,
    isJoiningScript: Boolean,
    rubyIsRtl: Boolean,
    rubyIsJoining: Boolean,
    lightweight: Boolean,
): Pair<MeasuredTrackLayout, MeasuredTrackLayout> {
    data class RawMainMember(
        val arrayIdx: Int,
        val syl: YouLyTimedSyllable,
        val displayText: String,
        val widthPx: Float,
        val heightPx: Float,
        val padPx: Float,
        val gapAfterPx: Float,
        val graphemes: List<MeasuredGrapheme>,
        val wordGroupStartMs: Double,
        val wordGroupDurationMs: Double,
        val wordCharLen: Int,
        val sylCharLen: Int,
        val isSubSyllable: Boolean,
        val isSplitScript: Boolean,
        val textLayout: TextLayoutResult?,
    )

    data class RubyWrap(
        val mainMembers: List<RawMainMember>,
        val mainGroupW: Float,
        val mainGroupGapAfter: Float,
        val mainGroupH: Float,
        val rubyArrayIdx: Int,
        val rubySyl: YouLyTimedSyllable?,
        val rubyTrimmed: String,
        val rubyMeasured: TextLayoutResult?,
        val rubyW: Float,
        val rubyH: Float,
        val rubyGapAfter: Float,
        val cellContentW: Float,
        val cellAdvanceW: Float,
        val wordGroupIdx: Int,
        val endsWord: Boolean,
    )

    val groupStartMap = HashMap<Int, Double>()
    val groupEndMap = HashMap<Int, Double>()
    val groupCharLenMap = HashMap<Int, Int>()
    for (syl in syllables) {
        if (syl.isBackground != isBackground) continue
        val gid = syl.wordGroupIdx
        val sStart = syl.startTimeMs
        val sEnd = max(sStart + max(1.0, syl.durationMs), syl.endTimeMs)
        groupStartMap[gid] = minOf(groupStartMap[gid] ?: sStart, sStart)
        groupEndMap[gid] = max(groupEndMap[gid] ?: sEnd, sEnd)
        groupCharLenMap[gid] = (groupCharLenMap[gid] ?: 0) + syl.text.trimEnd(' ', '\u00A0').length
    }

    val rawMembers = ArrayList<RawMainMember>(syllables.size)
    for ((idx, syl) in syllables.withIndex()) {
        if (syl.isBackground != isBackground) continue
        val rawText = syl.text
        val hasTrailingSpace = rawText.endsWith(' ') || rawText.endsWith('\u00A0')
        val trimmed = rawText.trimEnd(' ', '\u00A0')
        if (trimmed.isEmpty() && !hasTrailingSpace && syl.romanizedText.isNullOrBlank()) continue

        val measured = if (trimmed.isNotEmpty()) {
            textMeasurer.measure(
                text = trimmed,
                style = mainStyle,
                maxLines = 1,
                softWrap = false,
            )
        } else {
            null
        }
        val w = measured?.size?.width?.toFloat() ?: 0f
        val h = measured?.size?.height?.toFloat()?.coerceAtLeast(mainRowHeightPx) ?: mainRowHeightPx
        val gapAfter = if (hasTrailingSpace) spaceWidthMain else 0f

        val isGrow = !lightweight && !isBackground && syl.isGrowable && syl.graphemes.isNotEmpty()
        val pad = if (isGrow) growPadX else padX

        val graphemeList = ArrayList<MeasuredGrapheme>()
        if (isGrow && measured != null && trimmed.isNotEmpty()) {
            var nonSpaceIdx = 0
            var charCursor = 0
            for (g in syl.graphemes) {
                if (charCursor >= trimmed.length) break
                val stepLen = g.length.coerceAtMost(trimmed.length - charCursor)
                val sub = trimmed.substring(charCursor, charCursor + stepLen)
                val startX = measured.getHorizontalPosition(charCursor, usePrimaryDirection = true)
                val endX = measured.getHorizontalPosition(charCursor + stepLen, usePrimaryDirection = true)
                val localX = minOf(startX, endX)
                val advW = abs(endX - startX).coerceAtLeast(1f)
                charCursor += stepLen

                val isSpace = sub.isBlank()
                val gm = textMeasurer.measure(
                    text = sub,
                    style = mainStyle,
                    maxLines = 1,
                    softWrap = false,
                )
                val gw = gm.size.width.toFloat().coerceAtLeast(1f)
                val gh = gm.size.height.toFloat().coerceAtLeast(h)
                graphemeList.add(
                    MeasuredGrapheme(
                        text = sub,
                        isSpace = isSpace,
                        localX = localX,
                        widthPx = advW,
                        heightPx = gh,
                        pivotX = gw * 0.5f,
                        pivotY = gh * 0.8f,
                        nonSpaceIdx = if (isSpace) -1 else nonSpaceIdx++,
                        textLayout = gm,
                    )
                )
            }
        }

        val gid = syl.wordGroupIdx
        val grpStart = if (syl.wordDurationMs > 0.0) syl.wordStartMs else (groupStartMap[gid] ?: syl.startTimeMs)
        val grpDur = if (syl.wordDurationMs > 0.0) {
            syl.wordDurationMs
        } else {
            val grpEnd = groupEndMap[gid] ?: max(syl.startTimeMs + syl.durationMs, syl.endTimeMs)
            max(1.0, grpEnd - grpStart)
        }
        val sylCharLen = if (syl.sylCharLen > 0) syl.sylCharLen else max(1, trimmed.length)
        val wordCharLen = if (syl.wordCharLen > 0) syl.wordCharLen else max(1, groupCharLenMap[gid] ?: sylCharLen)
        val isSubSyl = if (syl.isSubSyllable || syl.isStandaloneSyl) {
            syl.isSubSyllable
        } else {
            gapAfter <= 0f && !syl.isWordEnd
        }

        rawMembers.add(
            RawMainMember(
                arrayIdx = idx,
                syl = syl,
                displayText = trimmed,
                widthPx = w,
                heightPx = h,
                padPx = pad,
                gapAfterPx = gapAfter,
                graphemes = graphemeList,
                wordGroupStartMs = grpStart,
                wordGroupDurationMs = grpDur,
                wordCharLen = wordCharLen,
                sylCharLen = sylCharLen,
                isSubSyllable = isSubSyl,
                isSplitScript = syl.isSplitScript,
                textLayout = measured,
            )
        )
    }

    if (rawMembers.isEmpty()) return EmptyTrackLayout to EmptyTrackLayout

    // Merge split CJK pieces sharing origSylIdx into one RubyWrap.
    val wraps = ArrayList<RubyWrap>(rawMembers.size)
    var iMember = 0
    while (iMember < rawMembers.size) {
        val first = rawMembers[iMember]
        val members = ArrayList<RawMainMember>()
        members.add(first)
        iMember++
        if (first.syl.isSplitPiece && first.syl.origSylIdx >= 0) {
            val origIdx = first.syl.origSylIdx
            while (iMember < rawMembers.size) {
                val next = rawMembers[iMember]
                if (next.syl.isSplitPiece && next.syl.origSylIdx == origIdx) {
                    members.add(next)
                    iMember++
                } else {
                    break
                }
            }
        }

        var mainGroupW = 0f
        for ((mIdx, m) in members.withIndex()) {
            mainGroupW += m.widthPx
            if (mIdx < members.lastIndex) mainGroupW += m.gapAfterPx
        }
        val mainGroupGapAfter = members.last().gapAfterPx
        val mainGroupH = members.maxOf { it.heightPx }

        val rubyRaw = members.firstNotNullOfOrNull { it.syl.romanizedText?.takeIf { r -> r.isNotEmpty() } }
        val rubyHasTrailingSpace = rubyRaw != null && (rubyRaw.endsWith(' ') || rubyRaw.endsWith('\u00A0'))
        val rubyTrimmed = rubyRaw?.trimEnd(' ', '\u00A0') ?: ""
        val rubyMeasured = if (rubyTrimmed.isNotEmpty()) {
            textMeasurer.measure(
                text = rubyTrimmed,
                style = rubyStyle,
                maxLines = 1,
                softWrap = false,
            )
        } else {
            null
        }
        val rubyW = rubyMeasured?.size?.width?.toFloat() ?: 0f
        val rubyH = rubyMeasured?.size?.height?.toFloat()?.coerceAtLeast(rubyRowHeightPx) ?: 0f
        val rubyGapAfter = if (rubyHasTrailingSpace || (rubyMeasured != null && mainGroupGapAfter > 0f)) {
            spaceWidthRuby
        } else {
            0f
        }

        val rubySyl = if (rubyMeasured != null) {
            val rStart = members.minOf { it.syl.startTimeMs }
            val rEnd = members.maxOf { max(it.syl.startTimeMs + max(0.0, it.syl.durationMs), it.syl.endTimeMs) }
            val rDur = max(0.0, rEnd - rStart)
            first.syl.copy(
                text = rubyRaw ?: rubyTrimmed,
                startTimeMs = rStart,
                durationMs = rDur,
                endTimeMs = rEnd,
                segments = if (members.size == 1) first.syl.segments else null,
                isGrowable = false,
                graphemes = emptyList(),
            )
        } else {
            null
        }

        val cellContentW = max(mainGroupW, rubyW)
        val cellAdvanceW = max(mainGroupW + mainGroupGapAfter, rubyW + rubyGapAfter)
        val endsWord = mainGroupGapAfter > 0f || rubyGapAfter > 0f || members.last().syl.isWordEnd

        wraps.add(
            RubyWrap(
                mainMembers = members,
                mainGroupW = mainGroupW,
                mainGroupGapAfter = mainGroupGapAfter,
                mainGroupH = mainGroupH,
                rubyArrayIdx = first.arrayIdx,
                rubySyl = rubySyl,
                rubyTrimmed = rubyTrimmed,
                rubyMeasured = rubyMeasured,
                rubyW = rubyW,
                rubyH = rubyH,
                rubyGapAfter = rubyGapAfter,
                cellContentW = cellContentW,
                cellAdvanceW = cellAdvanceW,
                wordGroupIdx = first.syl.wordGroupIdx,
                endsWord = endsWord,
            )
        )
    }

    // Group wraps into word groups so multi-syllable words never break mid-word.
    val wordGroups = ArrayList<List<RubyWrap>>()
    var currentGrp = ArrayList<RubyWrap>()
    var currentGrpId: Int? = null
    for (w in wraps) {
        if (currentGrpId != null && w.wordGroupIdx != currentGrpId && currentGrp.isNotEmpty()) {
            wordGroups.add(currentGrp)
            currentGrp = ArrayList()
        }
        currentGrpId = w.wordGroupIdx
        currentGrp.add(w)
        if (w.endsWord) {
            wordGroups.add(currentGrp)
            currentGrp = ArrayList()
            currentGrpId = null
        }
    }
    if (currentGrp.isNotEmpty()) wordGroups.add(currentGrp)

    val rows = ArrayList<MutableList<Pair<RubyWrap, Float>>>()
    var activeRow = ArrayList<Pair<RubyWrap, Float>>()
    var cursorX = 0f
    for (grp in wordGroups) {
        val groupAdvance = grp.sumOf { it.cellAdvanceW.toDouble() }.toFloat()
        val lastTrail = grp.last().cellAdvanceW - grp.last().cellContentW
        val groupVisibleW = (groupAdvance - lastTrail).coerceAtLeast(0f)
        if (activeRow.isNotEmpty() && cursorX + groupVisibleW > flowWidth) {
            rows.add(activeRow)
            activeRow = ArrayList()
            cursorX = 0f
        }
        for (w in grp) {
            if (activeRow.isNotEmpty() && cursorX + w.cellContentW > flowWidth) {
                rows.add(activeRow)
                activeRow = ArrayList()
                cursorX = 0f
            }
            activeRow.add(w to cursorX)
            cursorX += w.cellAdvanceW
        }
    }
    if (activeRow.isNotEmpty()) rows.add(activeRow)

    val allMainBoxes = ArrayList<MeasuredSyllableBox>(rawMembers.size)
    val mainRowLists = ArrayList<List<MeasuredSyllableBox>>(rows.size)
    val allRubyBoxes = ArrayList<MeasuredSyllableBox>(wraps.size)
    val rubyRowLists = ArrayList<List<MeasuredSyllableBox>>(rows.size)
    var runningY = 0f
    var rubyRowCounter = 0

    for ((rowIdx, row) in rows.withIndex()) {
        val last = row.last()
        val rowContentW = last.second + last.first.cellContentW
        val rowMainH = row.maxOfOrNull { it.first.mainGroupH } ?: mainRowHeightPx
        val rowHasRuby = row.any { it.first.rubyMeasured != null }
        val rowRubyH = if (rowHasRuby) (row.maxOfOrNull { it.first.rubyH } ?: rubyRowHeightPx) else 0f
        val rowTotalH = if (rowHasRuby) rowMainH + rubyGapPx + rowRubyH else rowMainH
        val shift = if (targetRight) max(0f, flowWidth - rowContentW) else 0f

        val mainRowBoxes = ArrayList<MeasuredSyllableBox>(row.size)
        val rubyRowBoxes = ArrayList<MeasuredSyllableBox>(row.size)

        for ((entryIdx, entry) in row.withIndex()) {
            val (wrap, localX) = entry
            val nextWrapLocalX = row.getOrNull(entryIdx + 1)?.second?.toDouble()
            val wrapAlignedX = if (isRtl) {
                (rowContentW - (localX + wrap.cellContentW)) + shift
            } else {
                localX + shift
            }
            val mainOffX = if (isRtl && wrap.cellContentW > wrap.mainGroupW) wrap.cellContentW - wrap.mainGroupW else 0f
            val rubyOffX = if (isRtl && wrap.cellContentW > wrap.rubyW) wrap.cellContentW - wrap.rubyW else 0f

            var memberCursor = 0f
            for ((mIdx, m) in wrap.mainMembers.withIndex()) {
                val mReadingDist = (localX + memberCursor).toDouble()
                val mAlignedX = if (isRtl) {
                    wrapAlignedX + (wrap.cellContentW - (memberCursor + m.widthPx))
                } else {
                    wrapAlignedX + mainOffX + memberCursor
                }
                val nextMemberReadingDist = if (mIdx < wrap.mainMembers.lastIndex) {
                    (localX + memberCursor + m.widthPx + m.gapAfterPx).toDouble()
                } else {
                    nextWrapLocalX
                }
                val mSpanW = if (nextMemberReadingDist != null) {
                    max(m.widthPx.toDouble(), nextMemberReadingDist - mReadingDist)
                } else {
                    m.widthPx.toDouble()
                }
                val mainBox = MeasuredSyllableBox(
                    arrayIndex = m.arrayIdx,
                    track = mainTrackId,
                    syllable = m.syl,
                    displayText = m.displayText,
                    widthPx = m.widthPx,
                    heightPx = rowMainH,
                    paddingPx = m.padPx,
                    gapAfterPx = if (mIdx == wrap.mainMembers.lastIndex) (wrap.cellAdvanceW - wrap.mainGroupW).coerceAtLeast(m.gapAfterPx) else m.gapAfterPx,
                    rowIndex = rowIdx,
                    rowX = mAlignedX,
                    rowY = runningY,
                    readingDistPx = mReadingDist,
                    spanWidthPx = mSpanW,
                    graphemes = m.graphemes,
                    wordGroupStartMs = m.wordGroupStartMs,
                    wordGroupDurationMs = m.wordGroupDurationMs,
                    wordCharLen = m.wordCharLen,
                    sylCharLen = m.sylCharLen,
                    isSubSyllable = m.isSubSyllable,
                    isSplitScript = m.isSplitScript,
                    textLayout = m.textLayout,
                )
                mainRowBoxes.add(mainBox)
                allMainBoxes.add(mainBox)
                memberCursor += m.widthPx + m.gapAfterPx
            }

            val rubySyl = wrap.rubySyl
            val rubyMeasured = wrap.rubyMeasured
            if (rubySyl != null && rubyMeasured != null) {
                val rReadingDist = localX.toDouble()
                val rAlignedX = wrapAlignedX + rubyOffX
                val rSpanW = if (nextWrapLocalX != null) {
                    max(wrap.rubyW.toDouble(), nextWrapLocalX - rReadingDist)
                } else {
                    wrap.rubyW.toDouble()
                }
                val rubyBox = MeasuredSyllableBox(
                    arrayIndex = wrap.rubyArrayIdx,
                    track = rubyTrackId,
                    syllable = rubySyl,
                    displayText = wrap.rubyTrimmed,
                    widthPx = wrap.rubyW,
                    heightPx = rowRubyH,
                    paddingPx = rubyPadX,
                    gapAfterPx = wrap.rubyGapAfter,
                    rowIndex = rubyRowCounter,
                    rowX = rAlignedX,
                    rowY = runningY + rowMainH + rubyGapPx,
                    readingDistPx = rReadingDist,
                    spanWidthPx = rSpanW,
                    graphemes = emptyList(),
                    wordGroupStartMs = wrap.mainMembers.first().wordGroupStartMs,
                    wordGroupDurationMs = wrap.mainMembers.first().wordGroupDurationMs,
                    wordCharLen = max(1, wrap.rubyTrimmed.length),
                    sylCharLen = max(1, wrap.rubyTrimmed.length),
                    isSubSyllable = wrap.rubyGapAfter <= 0f && !wrap.endsWord,
                    isSplitScript = false,
                    textLayout = rubyMeasured,
                )
                rubyRowBoxes.add(rubyBox)
                allRubyBoxes.add(rubyBox)
            }
        }

        mainRowLists.add(mainRowBoxes)
        if (rubyRowBoxes.isNotEmpty()) {
            rubyRowLists.add(rubyRowBoxes)
            rubyRowCounter++
        }
        runningY += rowTotalH
    }

    var mainLineStart = lineStartMs
    var mainLineEnd = lineStartMs
    for (box in allMainBoxes) {
        val s = box.syllable
        if (mainLineStart <= 0.0 || s.startTimeMs < mainLineStart) mainLineStart = min(mainLineStart, s.startTimeMs)
        val end = max(s.startTimeMs + max(0.0, s.durationMs), s.endTimeMs)
        if (end > mainLineEnd) mainLineEnd = end
    }
    for (rBoxes in mainRowLists) {
        val lastBox = rBoxes.lastOrNull() ?: continue
        if (lastBox.isSplitScript) {
            val end = max(lastBox.syllable.startTimeMs + max(0.0, lastBox.syllable.durationMs), lastBox.syllable.endTimeMs)
            val tailEnd = end + 500.0
            if (tailEnd > mainLineEnd) mainLineEnd = tailEnd
        }
    }
    val mainTotalFadeDur = max(1.0, mainLineEnd - mainLineStart)
    val mainTimelines = ArrayList<RowSweepTimeline>(mainRowLists.size)
    for (r in mainRowLists.indices) {
        val rBoxes = mainRowLists[r]
        if (rBoxes.isEmpty()) continue
        val nextRowFirst = mainRowLists.getOrNull(r + 1)?.firstOrNull()
        val nextRowSnapMs = if (nextRowFirst != null && !nextRowFirst.isSplitScript) {
            nextRowFirst.syllable.startTimeMs
        } else {
            Double.POSITIVE_INFINITY
        }
        mainTimelines.add(
            buildRowSweepTimeline(
                rowIndex = r,
                boxes = rBoxes,
                fadeWidth = fadeWidth,
                lineStartMs = mainLineStart,
                totalFadeDurationMs = mainTotalFadeDur,
                rowContainerWidth = flowWidth.toDouble(),
                nextRowSnapMs = nextRowSnapMs,
                isPronunciation = false,
                applySpring = !lightweight,
            )
        )
    }

    var rubyLineStart = lineStartMs
    var rubyLineEnd = lineStartMs
    for (box in allRubyBoxes) {
        val s = box.syllable
        if (rubyLineStart <= 0.0 || s.startTimeMs < rubyLineStart) rubyLineStart = min(rubyLineStart, s.startTimeMs)
        val end = max(s.startTimeMs + max(0.0, s.durationMs), s.endTimeMs)
        if (end > rubyLineEnd) rubyLineEnd = end
    }
    val rubyTotalFadeDur = max(1.0, rubyLineEnd - rubyLineStart)
    val rubyTimelines = ArrayList<RowSweepTimeline>(rubyRowLists.size)
    for (r in rubyRowLists.indices) {
        val rBoxes = rubyRowLists[r]
        if (rBoxes.isEmpty()) continue
        val nextRowFirst = rubyRowLists.getOrNull(r + 1)?.firstOrNull()
        val nextRowSnapMs = nextRowFirst?.syllable?.startTimeMs ?: Double.POSITIVE_INFINITY
        rubyTimelines.add(
            buildRowSweepTimeline(
                rowIndex = r,
                boxes = rBoxes,
                fadeWidth = fadeWidth,
                lineStartMs = rubyLineStart,
                totalFadeDurationMs = rubyTotalFadeDur,
                rowContainerWidth = flowWidth.toDouble(),
                nextRowSnapMs = nextRowSnapMs,
                isPronunciation = true,
                applySpring = !lightweight,
            )
        )
    }

    val growGroups = HashMap<Int, GrowableWordGroup>()
    if (!lightweight && !isBackground) {
        val groupChars = HashMap<Int, ArrayList<Pair<Int, Double>>>()
        val groupTiming = HashMap<Int, Pair<Double, Double>>()
        for (box in allMainBoxes) {
            if (!box.syllable.isGrowable || box.graphemes.isEmpty()) continue
            val gid = box.syllable.wordGroupIdx
            val list = groupChars.getOrPut(gid) { ArrayList() }
            var localNonSpace = 0
            for (g in box.graphemes) {
                if (!g.isSpace) {
                    list.add((box.syllable.charIndexOffset + localNonSpace) to (g.widthPx.toDouble() / max(1.0, fontSizePx)))
                    localNonSpace++
                }
            }
            if (!groupTiming.containsKey(gid)) {
                groupTiming[gid] = box.wordGroupStartMs to box.wordGroupDurationMs
            }
        }
        for ((gid, indexed) in groupChars) {
            val timing = groupTiming[gid] ?: continue
            if (indexed.isEmpty()) continue
            indexed.sortBy { it.first }
            val count = indexed.size
            val widthsEm = DoubleArray(count) { indexed[it].second }
            val rawDur = max(0.001, timing.second / 1000.0)
            val phaseDur = min(3.0, rawDur)
            val delay = min((0.4 * rawDur) / count, 0.4)
            val hold = (2.0 * rawDur) / count
            val wordSpanMs = ((count - 1) * delay + hold + phaseDur) * 1000.0
            growGroups[gid] = GrowableWordGroup(
                wordGroupIdx = gid,
                startMs = timing.first,
                durationMs = timing.second,
                charWidthsEm = widthsEm,
                wordSpanDurationMs = wordSpanMs,
            )
        }
    }

    val mainTrack = MeasuredTrackLayout(
        rowsCount = mainRowLists.size,
        totalHeightPx = runningY,
        fadeWidthPx = fadeWidth,
        boxes = allMainBoxes,
        rows = mainTimelines,
        growGroups = growGroups,
        hasGrowable = growGroups.isNotEmpty(),
        isRtl = isRtl,
        isJoiningScript = isJoiningScript,
    )
    val rubyTrack = if (allRubyBoxes.isNotEmpty()) {
        MeasuredTrackLayout(
            rowsCount = rubyRowLists.size,
            totalHeightPx = runningY,
            fadeWidthPx = fadeWidth,
            boxes = allRubyBoxes,
            rows = rubyTimelines,
            growGroups = emptyMap(),
            hasGrowable = false,
            isRtl = rubyIsRtl,
            isJoiningScript = rubyIsJoining,
        )
    } else {
        EmptyTrackLayout
    }
    return mainTrack to rubyTrack
}

/**
 * Interleaves visual rows of main RTL/bidi lyrics with their corresponding romanization subrows.
 */
private fun layoutInterleavedRtlTracks(
    mainSyllables: List<YouLyTimedSyllable>,
    translitSyllables: List<YouLyTimedSyllable>,
    mainStyle: TextStyle,
    subStyle: TextStyle,
    textMeasurer: TextMeasurer,
    flowWidth: Float,
    padX: Float,
    growPadX: Float,
    subPadX: Float,
    spaceWidthMain: Float,
    spaceWidthSub: Float,
    mainRowHeightPx: Float,
    subRowHeightPx: Float,
    fontSizePx: Float,
    subFontSizePx: Float,
    fadeWidth: Double,
    lineStartMs: Double,
    mainTargetRight: Boolean,
    translitTargetRight: Boolean,
    mainIsRtl: Boolean,
    mainIsJoining: Boolean,
    translitIsRtl: Boolean,
    translitIsJoining: Boolean,
    lightweight: Boolean,
): Pair<MeasuredTrackLayout, MeasuredTrackLayout> {
    val rawMain = layoutTrackSyllables(
        syllables = mainSyllables,
        isBackground = false,
        isPronunciation = false,
        track = 0,
        style = mainStyle,
        rubyStyle = null,
        rubyGapPx = 0f,
        textMeasurer = textMeasurer,
        flowWidth = flowWidth,
        padX = padX,
        growPadX = growPadX,
        spaceWidth = spaceWidthMain,
        rowHeightPx = mainRowHeightPx,
        fontSizePx = fontSizePx.toDouble(),
        fadeWidth = fadeWidth,
        lineStartMs = lineStartMs,
        targetRight = mainTargetRight,
        isRtl = mainIsRtl,
        isJoiningScript = mainIsJoining,
        lightweight = lightweight,
    )
    val rawTranslit = layoutTrackSyllables(
        syllables = translitSyllables,
        isBackground = false,
        isPronunciation = true,
        track = 2,
        style = subStyle,
        rubyStyle = null,
        rubyGapPx = 0f,
        textMeasurer = textMeasurer,
        flowWidth = flowWidth,
        padX = subPadX,
        growPadX = subPadX,
        spaceWidth = spaceWidthSub,
        rowHeightPx = subRowHeightPx,
        fontSizePx = subFontSizePx.toDouble(),
        fadeWidth = fadeWidth,
        lineStartMs = lineStartMs,
        targetRight = translitTargetRight,
        isRtl = translitIsRtl,
        isJoiningScript = translitIsJoining,
        lightweight = lightweight,
    )
    if (rawMain.boxes.isEmpty() || rawTranslit.boxes.isEmpty()) {
        return rawMain to rawTranslit
    }

    val mainRowsByIdx = rawMain.boxes.groupBy { it.rowIndex }.toSortedMap()
    val rowCount = mainRowsByIdx.size
    val rowKeys = mainRowsByIdx.keys.toList()

    val wgToVisualRow = HashMap<Int, Int>()
    val rowTimeBounds = ArrayList<Pair<Double, Double>>(rowCount)
    for ((vIdx, rKey) in rowKeys.withIndex()) {
        val rBoxes = mainRowsByIdx[rKey].orEmpty()
        var rStart = Double.POSITIVE_INFINITY
        var rEnd = Double.NEGATIVE_INFINITY
        for (b in rBoxes) {
            wgToVisualRow[b.syllable.wordGroupIdx] = vIdx
            if (b.syllable.startTimeMs < rStart) rStart = b.syllable.startTimeMs
            val bEnd = max(b.syllable.startTimeMs + max(0.0, b.syllable.durationMs), b.syllable.endTimeMs)
            if (bEnd > rEnd) rEnd = bEnd
        }
        rowTimeBounds.add(rStart to rEnd)
    }

    val subrowAssigned = Array(rowCount) { ArrayList<MeasuredSyllableBox>() }
    for (tb in rawTranslit.boxes) {
        val linkedWg = tb.syllable.linkedWordGroupIdx ?: tb.syllable.wordGroupIdx
        val mappedRow = wgToVisualRow[linkedWg] ?: run {
            val tMid = tb.syllable.startTimeMs + max(0.0, tb.syllable.durationMs) * 0.5
            var bestRow = 0
            var bestDist = Double.POSITIVE_INFINITY
            for (vIdx in rowTimeBounds.indices) {
                val (rs, re) = rowTimeBounds[vIdx]
                if (tMid >= rs && tMid <= re) {
                    bestRow = vIdx
                    break
                }
                val dist = min(abs(tMid - rs), abs(tMid - re))
                if (dist < bestDist) {
                    bestDist = dist
                    bestRow = vIdx
                }
            }
            bestRow
        }
        subrowAssigned[mappedRow.coerceIn(0, rowCount - 1)].add(tb)
    }

    val subrowTopPad = round(fontSizePx * 0.1f)
    val subrowBottomPad = round(fontSizePx * 0.25f)
    val finalMainBoxes = ArrayList<MeasuredSyllableBox>(rawMain.boxes.size)
    val finalMainRowLists = ArrayList<List<MeasuredSyllableBox>>(rowCount)
    val finalTranslitBoxes = ArrayList<MeasuredSyllableBox>(rawTranslit.boxes.size)
    val finalTranslitRowLists = ArrayList<List<MeasuredSyllableBox>>()
    var runningY = 0f
    var translitRowCounter = 0

    for ((vIdx, rKey) in rowKeys.withIndex()) {
        val mainRow = mainRowsByIdx[rKey].orEmpty()
        val mainH = mainRow.maxOfOrNull { it.heightPx } ?: mainRowHeightPx
        val shiftedMainRow = mainRow.map { it.copy(rowY = runningY) }
        finalMainBoxes.addAll(shiftedMainRow)
        finalMainRowLists.add(shiftedMainRow)
        runningY += mainH

        val subBoxes = subrowAssigned[vIdx]
        if (subBoxes.isNotEmpty()) {
            runningY += subrowTopPad
            val subGroups = ArrayList<List<MeasuredSyllableBox>>()
            var curSubGrp = ArrayList<MeasuredSyllableBox>()
            var curSubGid: Int? = null
            for (sb in subBoxes) {
                if (curSubGid != null && sb.syllable.wordGroupIdx != curSubGid && curSubGrp.isNotEmpty()) {
                    subGroups.add(curSubGrp)
                    curSubGrp = ArrayList()
                }
                curSubGid = sb.syllable.wordGroupIdx
                curSubGrp.add(sb)
                if (sb.gapAfterPx > 0f || sb.syllable.isWordEnd) {
                    subGroups.add(curSubGrp)
                    curSubGrp = ArrayList()
                    curSubGid = null
                }
            }
            if (curSubGrp.isNotEmpty()) subGroups.add(curSubGrp)

            val wrappedSubRows = ArrayList<MutableList<Pair<MeasuredSyllableBox, Float>>>()
            var curSubRow = ArrayList<Pair<MeasuredSyllableBox, Float>>()
            var cx = 0f
            for (grp in subGroups) {
                val grpAdv = grp.sumOf { (it.widthPx + it.gapAfterPx).toDouble() }.toFloat()
                val grpVis = (grpAdv - grp.last().gapAfterPx).coerceAtLeast(0f)
                if (curSubRow.isNotEmpty() && cx + grpVis > flowWidth) {
                    wrappedSubRows.add(curSubRow)
                    curSubRow = ArrayList()
                    cx = 0f
                }
                for (sb in grp) {
                    if (curSubRow.isNotEmpty() && cx + sb.widthPx > flowWidth) {
                        wrappedSubRows.add(curSubRow)
                        curSubRow = ArrayList()
                        cx = 0f
                    }
                    curSubRow.add(sb to cx)
                    cx += sb.widthPx + sb.gapAfterPx
                }
            }
            if (curSubRow.isNotEmpty()) wrappedSubRows.add(curSubRow)

            for (wSubRow in wrappedSubRows) {
                val last = wSubRow.last()
                val rowContentW = last.second + last.first.widthPx
                val subH = wSubRow.maxOfOrNull { it.first.heightPx } ?: subRowHeightPx
                val shift = if (translitTargetRight) max(0f, flowWidth - rowContentW) else 0f
                val placedSubRow = ArrayList<MeasuredSyllableBox>(wSubRow.size)
                for ((i, entry) in wSubRow.withIndex()) {
                    val (sb, localX) = entry
                    val alignedX = if (translitIsRtl) {
                        (rowContentW - (localX + sb.widthPx)) + shift
                    } else {
                        localX + shift
                    }
                    val readingDist = localX.toDouble()
                    val nextLocalX = wSubRow.getOrNull(i + 1)?.second?.toDouble()
                    val spanW = if (nextLocalX != null) {
                        max(sb.widthPx.toDouble(), nextLocalX - readingDist)
                    } else {
                        sb.widthPx.toDouble()
                    }
                    val placed = sb.copy(
                        rowIndex = translitRowCounter,
                        rowX = alignedX,
                        rowY = runningY,
                        readingDistPx = readingDist,
                        spanWidthPx = spanW,
                    )
                    placedSubRow.add(placed)
                    finalTranslitBoxes.add(placed)
                }
                finalTranslitRowLists.add(placedSubRow)
                translitRowCounter++
                runningY += subH
            }
        }
        if (vIdx < rowCount - 1) {
            runningY += subrowBottomPad
        }
    }

    val mainTimelines = rawMain.rows.mapIndexed { idx, tl ->
        tl.copy(boxes = finalMainRowLists.getOrElse(idx) { tl.boxes })
    }

    var tLineStart = lineStartMs
    var tLineEnd = lineStartMs
    for (box in finalTranslitBoxes) {
        val s = box.syllable
        if (tLineStart <= 0.0 || s.startTimeMs < tLineStart) tLineStart = min(tLineStart, s.startTimeMs)
        val end = max(s.startTimeMs + max(0.0, s.durationMs), s.endTimeMs)
        if (end > tLineEnd) tLineEnd = end
    }
    val tTotalFadeDur = max(1.0, tLineEnd - tLineStart)
    val translitTimelines = ArrayList<RowSweepTimeline>(finalTranslitRowLists.size)
    for (r in finalTranslitRowLists.indices) {
        val rBoxes = finalTranslitRowLists[r]
        if (rBoxes.isEmpty()) continue
        val nextFirst = finalTranslitRowLists.getOrNull(r + 1)?.firstOrNull()
        val nextSnap = nextFirst?.syllable?.startTimeMs ?: Double.POSITIVE_INFINITY
        translitTimelines.add(
            buildRowSweepTimeline(
                rowIndex = r,
                boxes = rBoxes,
                fadeWidth = fadeWidth,
                lineStartMs = tLineStart,
                totalFadeDurationMs = tTotalFadeDur,
                rowContainerWidth = flowWidth.toDouble(),
                nextRowSnapMs = nextSnap,
                isPronunciation = true,
                applySpring = !lightweight,
            )
        )
    }

    val finalMain = rawMain.copy(
        totalHeightPx = runningY,
        boxes = finalMainBoxes,
        rows = mainTimelines,
    )
    val finalTranslit = rawTranslit.copy(
        rowsCount = finalTranslitRowLists.size,
        totalHeightPx = runningY,
        boxes = finalTranslitBoxes,
        rows = translitTimelines,
    )
    return finalMain to finalTranslit
}

private data class SweepPiece(
    val rowX: Double,
    val width: Double,
    val gapAfter: Double,
    val spanWidth: Double,
    val padding: Double,
    val startTime: Double,
    val endTime: Double,
    val isInternalSegment: Boolean,
    val isSplitScript: Boolean,
    val isSubSyllable: Boolean,
    val sylCharLen: Int,
    val wordCharLen: Int,
    val isPronunciation: Boolean,
)

private fun buildRowSweepTimeline(
    rowIndex: Int,
    boxes: List<MeasuredSyllableBox>,
    fadeWidth: Double,
    lineStartMs: Double,
    totalFadeDurationMs: Double,
    rowContainerWidth: Double,
    nextRowSnapMs: Double,
    isPronunciation: Boolean,
    applySpring: Boolean,
): RowSweepTimeline {
    val pieces = ArrayList<SweepPiece>(boxes.size)
    var rowEndMs = lineStartMs
    for (box in boxes) {
        val syl = box.syllable
        val start = syl.startTimeMs
        val end = max(start, max(syl.startTimeMs + max(0.0, syl.durationMs), syl.endTimeMs))
        if (end > rowEndMs) rowEndMs = end
        val segs = syl.segments
        if (segs != null && segs.size > 1) {
            var segX = box.readingDistPx
            for ((k, seg) in segs.withIndex()) {
                val isLastSeg = k == segs.lastIndex
                val segW = box.widthPx.toDouble() * seg.frac.coerceAtLeast(0.0)
                val segEnd = max(seg.startTime, seg.endTime)
                if (segEnd > rowEndMs) rowEndMs = segEnd
                pieces.add(
                    SweepPiece(
                        rowX = segX,
                        width = segW,
                        gapAfter = if (isLastSeg) box.gapAfterPx.toDouble() else 0.0,
                        spanWidth = if (isLastSeg) max(segW, box.spanWidthPx - (segX - box.readingDistPx)) else segW,
                        padding = if (isLastSeg) box.paddingPx.toDouble() else 0.0,
                        startTime = seg.startTime,
                        endTime = segEnd,
                        isInternalSegment = !isLastSeg,
                        isSplitScript = box.isSplitScript,
                        isSubSyllable = box.isSubSyllable,
                        sylCharLen = box.sylCharLen,
                        wordCharLen = box.wordCharLen,
                        isPronunciation = isPronunciation,
                    )
                )
                segX += segW
            }
        } else {
            pieces.add(
                SweepPiece(
                    rowX = box.readingDistPx,
                    width = box.widthPx.toDouble(),
                    gapAfter = box.gapAfterPx.toDouble(),
                    spanWidth = box.spanWidthPx,
                    padding = box.paddingPx.toDouble(),
                    startTime = start,
                    endTime = end,
                    isInternalSegment = false,
                    isSplitScript = box.isSplitScript,
                    isSubSyllable = box.isSubSyllable,
                    sylCharLen = box.sylCharLen,
                    wordCharLen = box.wordCharLen,
                    isPronunciation = isPronunciation,
                )
            )
        }
    }

    val times = ArrayList<Double>(pieces.size * 2 + 4)
    val positions = ArrayList<Double>(pieces.size * 2 + 4)
    times.add(0.0)
    positions.add(0.0)
    var lastTime = 0.0
    var lastTimeMs = lineStartMs
    var currentLineP = 0.0

    fun pushPoint(t: Double, p: Double) {
        val time = min(1.0, max(lastTime, t))
        val len = times.size
        if (len >= 2 && abs(positions[len - 1] - p) < 0.01 && abs(positions[len - 2] - p) < 0.01) {
            times[len - 1] = time
            positions[len - 1] = p
        } else if (len >= 1 && abs(times[len - 1] - time) < 1e-6 && abs(positions[len - 1] - p) < 0.01) {
            positions[len - 1] = p
        } else {
            times.add(time)
            positions.add(p)
        }
        lastTime = time
    }

    fun computeSweepLead(piece: SweepPiece, isRowEnd: Boolean): Double {
        if (piece.isInternalSegment) return 0.0
        if (piece.isSplitScript) return 0.0
        if (isRowEnd) return fadeWidth
        if (piece.isSubSyllable) {
            return fadeWidth * (if (piece.sylCharLen <= 2) 0.25 else 0.12)
        }
        return fadeWidth * (if (piece.wordCharLen <= 2) 0.5 else 0.25)
    }

    for (j in pieces.indices) {
        val piece = pieces[j]
        val pieceX = piece.rowX
        val wordWidth = piece.width + piece.gapAfter
        val effectiveStart = max(lastTimeMs, piece.startTime)
        val effectiveEnd = max(effectiveStart, piece.endTime)
        val startOffset = min(1.0, max(lastTime, (effectiveStart - lineStartMs) / totalFadeDurationMs))
        val startLineP = max(currentLineP, pieceX)

        if (startOffset > lastTime) {
            pushPoint(startOffset, currentLineP)
            if (abs(startLineP - currentLineP) > 0.01) {
                pushPoint(startOffset, startLineP)
            }
        } else if (abs(startLineP - currentLineP) > 0.01) {
            if (j == 0 && times.size == 1 && startOffset == 0.0) {
                positions[0] = startLineP
            } else {
                pushPoint(startOffset, startLineP)
            }
        }
        currentLineP = startLineP

        val nextPiece = pieces.getOrNull(j + 1)
        val isRowEnd = j == pieces.lastIndex
        val nextStartTime = when {
            nextPiece != null -> nextPiece.startTime
            isRowEnd && nextRowSnapMs.isFinite() -> nextRowSnapMs
            else -> Double.POSITIVE_INFINITY
        }
        val leadPx = computeSweepLead(piece, isRowEnd)
        val allowSplitRush = isRowEnd && !piece.isInternalSegment && piece.isSplitScript && !piece.isPronunciation
        val includeEndPad = isRowEnd && !piece.isInternalSegment && !piece.isSplitScript
        val rowEdgeFullP = max(rowContainerWidth, pieceX + wordWidth) + fadeWidth
        val padSnapP = pieceX + wordWidth + fadeWidth + piece.padding
        val targetEndLineP = max(
            currentLineP,
            pieceX + wordWidth + leadPx + if (includeEndPad) piece.padding else 0.0,
        )
        val movePx = targetEndLineP - currentLineP
        val dur = effectiveEnd - effectiveStart

        if (dur > 0.0 && nextStartTime < effectiveEnd) {
            val cutTime = max(effectiveStart, nextStartTime)
            val fraction = (cutTime - effectiveStart) / dur
            val cutOffset = min(1.0, max(startOffset, (cutTime - lineStartMs) / totalFadeDurationMs))
            if (fraction > 0.0 && cutOffset > startOffset) {
                currentLineP += movePx * fraction
                pushPoint(cutOffset, currentLineP)
            }
            currentLineP = if (isRowEnd) max(targetEndLineP, padSnapP) else targetEndLineP
            pushPoint(cutOffset, currentLineP)
            lastTimeMs = cutTime
        } else {
            val endOffset = if (dur > 0.0) {
                min(1.0, max(startOffset, (effectiveEnd - lineStartMs) / totalFadeDurationMs))
            } else {
                startOffset
            }
            currentLineP = targetEndLineP
            pushPoint(endOffset, currentLineP)
            lastTimeMs = effectiveEnd

            if (allowSplitRush) {
                val tailEndMs = min(lineStartMs + totalFadeDurationMs, effectiveEnd + 500.0)
                val tailOffset = min(1.0, max(endOffset, (tailEndMs - lineStartMs) / totalFadeDurationMs))
                val tailTargetP = max(currentLineP, max(rowEdgeFullP, padSnapP))
                if (tailOffset > lastTime) {
                    currentLineP = tailTargetP
                    pushPoint(tailOffset, currentLineP)
                    lastTimeMs = tailEndMs
                    if (tailEndMs > rowEndMs) rowEndMs = tailEndMs
                }
            }
        }
    }

    if (lastTime < 1.0) {
        pushPoint(1.0, currentLineP)
    }
    times[times.lastIndex] = 1.0

    val rawTimes = DoubleArray(times.size) { times[it] }
    val rawPos = DoubleArray(positions.size) { positions[it] }

    val (finalTimes, finalPos) = if (applySpring && rawTimes.size >= 2 && totalFadeDurationMs > 0.0) {
        applySpringToRowTimeline(rawTimes, rawPos, totalFadeDurationMs, zeta = 1.0, responseSec = 0.18)
    } else {
        rawTimes to rawPos
    }

    return RowSweepTimeline(
        rowIndex = rowIndex,
        lineStartMs = lineStartMs,
        totalFadeDurationMs = totalFadeDurationMs,
        rowEndMs = rowEndMs,
        times = finalTimes,
        positions = finalPos,
        boxes = boxes,
    )
}

private fun applySpringToRowTimeline(
    srcTimes: DoubleArray,
    srcPos: DoubleArray,
    totalFadeDurationMs: Double,
    zeta: Double,
    responseSec: Double,
): Pair<DoubleArray, DoubleArray> {
    val totalSec = totalFadeDurationMs / 1000.0
    val omega = (2.0 * PI) / max(0.02, responseSec)
    val omegaSq = omega * omega
    val damp = 2.0 * zeta * omega

    val sampleDtMs = max(12.0, totalFadeDurationMs / 480.0)
    val numSamples = max(2, ceil(totalFadeDurationMs / sampleDtMs).toInt())
    val dtOutSec = totalSec / numSamples
    val subSteps = max(1, ceil(dtOutSec / 0.004).toInt())
    val dt = dtOutSec / subSteps

    var seg = 0
    fun sampleTarget(tNorm: Double): Double {
        while (seg < srcTimes.size - 2 && tNorm > srcTimes[seg + 1]) seg++
        val t0 = srcTimes[seg]
        val t1 = srcTimes[seg + 1]
        if (t1 <= t0) return srcPos[seg + 1]
        val alpha = ((tNorm - t0) / (t1 - t0)).coerceIn(0.0, 1.0)
        return srcPos[seg] + (srcPos[seg + 1] - srcPos[seg]) * alpha
    }

    var x = srcPos[0]
    var v = 0.0
    val outTimes = ArrayList<Double>(numSamples + 2)
    val outPos = ArrayList<Double>(numSamples + 2)
    outTimes.add(0.0)
    outPos.add(x)
    var lastEmittedX = x
    var wasIdle = false
    var lastIdleTime = 0.0
    var lastIdleX = x

    for (i in 1..numSamples) {
        val tStartSec = (i - 1) * dtOutSec
        for (s in 0 until subSteps) {
            val tSubNorm = min(1.0, (tStartSec + (s + 1) * dt) / totalSec)
            val target = sampleTarget(tSubNorm)
            val acc = omegaSq * (target - x) - damp * v
            v += acc * dt
            x += v * dt
        }
        val tNorm = if (i == numSamples) 1.0 else i.toDouble() / numSamples
        val targetNow = sampleTarget(tNorm)
        val isIdle = abs(x - lastEmittedX) < 0.05 && abs(v) < 0.5 && abs(targetNow - x) < 0.05
        if (isIdle && i < numSamples) {
            wasIdle = true
            lastIdleTime = tNorm
            lastIdleX = x
            continue
        }
        if (wasIdle) {
            outTimes.add(lastIdleTime)
            outPos.add(lastIdleX)
            wasIdle = false
        }
        val finalX = if (i == numSamples) srcPos.last() else x
        outTimes.add(tNorm)
        outPos.add(finalX)
        lastEmittedX = finalX
    }

    return DoubleArray(outTimes.size) { outTimes[it] } to DoubleArray(outPos.size) { outPos[it] }
}

internal fun isRtlText(text: String): Boolean {
    for (ch in text) {
        val code = ch.code
        if (code in 0x0590..0x08FF || code in 0xFB1D..0xFDFF || code in 0xFE70..0xFEFF) {
            return true
        }
    }
    return false
}

internal fun resolveSubtextRightAligned(
    subText: String,
    isRom: Boolean,
    lineIsRtl: Boolean,
    isRightAligned: Boolean,
    isDualSide: Boolean,
    isMixedDirection: Boolean,
): Boolean {
    val subRtl = isRtlText(subText)
    val isMixedDual = isMixedDirection && isDualSide
    if (isMixedDual) {
        if (isRom && lineIsRtl) {
            return if (isRightAligned) !subRtl else subRtl
        }
        return isRightAligned
    }
    if (isRom && isDualSide && lineIsRtl) {
        return if (isRightAligned) subRtl else !subRtl
    }
    if (subRtl) return true
    if (lineIsRtl) return !isRightAligned
    return isRightAligned
}

private fun hasJoiningScript(text: String): Boolean {
    for (ch in text) {
        val code = ch.code
        if (code in 0x0600..0x06FF || code in 0x0750..0x077F || code in 0x08A0..0x08FF ||
            code in 0xFB50..0xFDFF || code in 0xFE70..0xFEFF || code == 0x200C || code == 0x200D
        ) {
            return true
        }
    }
    return false
}

private fun measureTextWidth(
    textMeasurer: TextMeasurer,
    text: String,
    style: TextStyle,
): Float {
    if (text.isEmpty()) return 0f
    return textMeasurer.measure(
        text = text,
        style = style,
        maxLines = 1,
        softWrap = false,
    ).size.width.toFloat()
}

private fun measureWrappedHeight(
    textMeasurer: TextMeasurer,
    text: String,
    style: TextStyle,
    maxWidthPx: Float,
): Float {
    if (text.isBlank()) return 0f
    val maxW = max(1, maxWidthPx.toInt())
    return textMeasurer.measure(
        text = text,
        style = style,
        constraints = Constraints(maxWidth = maxW),
    ).size.height.toFloat()
}
