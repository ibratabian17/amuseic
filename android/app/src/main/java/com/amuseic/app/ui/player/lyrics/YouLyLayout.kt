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
)

@Immutable
internal data class MeasuredLineLayout(
    val line: YouLyTimedLine,
    val offsetTopPx: Float,
    val offsetHeightPx: Float,
    val contentWidthPx: Float,
    val padLeftPx: Float,
    val padRightPx: Float,
    val linePadVerticalPx: Float,
    val isRightAligned: Boolean,
    val originIsRight: Boolean,
    val targetRight: Boolean,
    val isJoiningScript: Boolean,
    val bgHeightPx: Float,
    val bgTrack: MeasuredTrackLayout,
    val bgTranslitTrack: MeasuredTrackLayout,
    val mainTrack: MeasuredTrackLayout,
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
    val isPlainTextMode: Boolean,
)

private val EmptyTrackLayout = MeasuredTrackLayout(
    rowsCount = 0,
    totalHeightPx = 0f,
    fadeWidthPx = 0.0,
    boxes = emptyList(),
    rows = emptyList(),
    growGroups = emptyMap(),
    hasGrowable = false,
)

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
): MeasuredSongLayout {
    val safeWidth = max(1f, viewportWidthPx)
    val safeHeight = max(1f, viewportHeightPx)
    val isPlainTextMode = !isSynced

    val scrollPaddingTopPx = round(safeHeight * 0.25f)
    val linesColumnTopPx = if (isPlainTextMode) {
        round(fontSizePx)
    } else {
        round(fontSizePx + scrollPaddingTopPx)
    }

    // Match lyrics.css: padding: 10px (10dp on mobile) on all 4 sides, 0px margin-bottom.
    val linePadPx = round(with(density) { 10.dp.toPx() })
    val dualSidePad = round(safeWidth * 0.20f)

    val mainFontSizeSp = with(density) { fontSizePx.toSp() }
    val mainLineHeightSp = with(density) { round(fontSizePx * 1.22f).toSp() }
    val bgFontSizePx = round(fontSizePx * 0.6f)
    val bgFontSizeSp = with(density) { bgFontSizePx.toSp() }
    val bgLineHeightSp = with(density) { round(bgFontSizePx * 1.2f).toSp() }
    val subFontSizePx = round(fontSizePx * 0.6f)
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

    // Preserve trailing space advance on Android TextMeasurer using NBSP (\u00A0), matching Metrolist.
    val spaceWidthMain = measureTextWidth(textMeasurer, "\u00A0", mainStyleLtr)
    val spaceWidthBg = measureTextWidth(textMeasurer, "\u00A0", bgStyleLtr)
    val spaceWidthSub = measureTextWidth(textMeasurer, "\u00A0", subStyle)
    val spaceWidthBgSub = measureTextWidth(textMeasurer, "\u00A0", bgSubStyle)

    val mainFadeWidth = 0.88 * fontSizePx.toDouble()
    val measuredLines = ArrayList<MeasuredLineLayout>(assembled.lines.size)

    var runningY = linesColumnTopPx
    val isMixedDual = assembled.isMixedDirection && assembled.isDualSide

    for (line in assembled.lines) {
        val isRightAligned = line.singerSide == "singer-right"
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

        val padRight20 = assembled.isDualSide && (
            (!line.isRtl && !isRightAligned) ||
                (!isMixedDual && line.isRtl && isRightAligned) ||
                (isMixedDual && line.isRtl && !isRightAligned)
            )
        val padLeft20 = assembled.isDualSide && (
            (!line.isRtl && isRightAligned) ||
                (!isMixedDual && line.isRtl && !isRightAligned) ||
                (isMixedDual && line.isRtl && isRightAligned)
            )
        val padLeft = if (padLeft20) max(linePadPx, dualSidePad) else linePadPx
        val padRight = if (padRight20) max(linePadPx, dualSidePad) else linePadPx
        val flowWidth = max(40f, safeWidth - padLeft - padRight)

        if (line.isMetadata) {
            measuredLines.add(
                MeasuredLineLayout(
                    line = line,
                    offsetTopPx = runningY,
                    offsetHeightPx = 0f,
                    contentWidthPx = flowWidth,
                    padLeftPx = padLeft,
                    padRightPx = padRight,
                    linePadVerticalPx = 0f,
                    isRightAligned = isRightAligned,
                    originIsRight = originIsRight,
                    targetRight = targetRight,
                    isJoiningScript = false,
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
            )
            continue
        }

        if (line.isGap) {
            val gapH = round(fontSizePx * 1.8f)
            measuredLines.add(
                MeasuredLineLayout(
                    line = line,
                    offsetTopPx = runningY,
                    offsetHeightPx = gapH,
                    contentWidthPx = flowWidth,
                    padLeftPx = padLeft,
                    padRightPx = padRight,
                    linePadVerticalPx = 0f,
                    isRightAligned = isRightAligned,
                    originIsRight = originIsRight,
                    targetRight = targetRight,
                    isJoiningScript = false,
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
            )
            continue
        }

        val isJoining = hasJoiningScript(line.text) || line.isRtl
        val mainStyle = if (isJoining) mainStyleRtl else mainStyleLtr
        val bgStyle = if (isJoining) bgStyleRtl else bgStyleLtr
        val lineWordByWord = assembled.isWordByWord && !isPlainTextMode && line.syllables.isNotEmpty()

        val mainTrack = if (lineWordByWord) {
            layoutTrackSyllables(
                syllables = line.syllables,
                isBackground = false,
                isPronunciation = false,
                track = 0,
                style = mainStyle,
                textMeasurer = textMeasurer,
                flowWidth = flowWidth,
                padX = sylPadX,
                growPadX = growSylPadX,
                spaceWidth = spaceWidthMain,
                rowHeightPx = round(fontSizePx * 1.22f),
                fontSizePx = fontSizePx.toDouble(),
                fadeWidth = mainFadeWidth,
                lineStartMs = line.startTimeMs,
                targetRight = targetRight,
                isRtl = line.isRtl,
                lightweight = lightweight,
            )
        } else {
            EmptyTrackLayout
        }

        val bgTrack = if (lineWordByWord && line.hasBackgroundVocals) {
            layoutTrackSyllables(
                syllables = line.syllables,
                isBackground = true,
                isPronunciation = false,
                track = 1,
                style = bgStyle,
                textMeasurer = textMeasurer,
                flowWidth = flowWidth,
                padX = bgPadX,
                growPadX = bgPadX,
                spaceWidth = spaceWidthBg,
                rowHeightPx = round(bgFontSizePx * 1.2f),
                fontSizePx = bgFontSizePx.toDouble(),
                fadeWidth = mainFadeWidth,
                lineStartMs = line.startTimeMs,
                targetRight = targetRight,
                isRtl = line.isRtl,
                lightweight = true,
            )
        } else {
            EmptyTrackLayout
        }

        val translitTrack = if (showTransliteration && line.translitSyllables.isNotEmpty()) {
            layoutTrackSyllables(
                syllables = line.translitSyllables,
                isBackground = false,
                isPronunciation = true,
                track = 2,
                style = subStyle,
                textMeasurer = textMeasurer,
                flowWidth = flowWidth,
                padX = bgSubPadX,
                growPadX = bgSubPadX,
                spaceWidth = spaceWidthSub,
                rowHeightPx = round(subFontSizePx * 1.3f),
                fontSizePx = subFontSizePx.toDouble(),
                fadeWidth = mainFadeWidth,
                lineStartMs = line.startTimeMs,
                targetRight = targetRight,
                isRtl = line.isRtl,
                lightweight = true,
            )
        } else {
            EmptyTrackLayout
        }

        val bgTranslitTrack = if (showTransliteration && line.hasBackgroundVocals && line.translitSyllables.isNotEmpty()) {
            layoutTrackSyllables(
                syllables = line.translitSyllables,
                isBackground = true,
                isPronunciation = true,
                track = 5,
                style = bgSubStyle,
                textMeasurer = textMeasurer,
                flowWidth = flowWidth,
                padX = bgSubPadX,
                growPadX = bgSubPadX,
                spaceWidth = spaceWidthBgSub,
                rowHeightPx = round(bgSubFontSizePx * 1.3f),
                fontSizePx = bgSubFontSizePx.toDouble(),
                fadeWidth = mainFadeWidth,
                lineStartMs = line.startTimeMs,
                targetRight = targetRight,
                isRtl = line.isRtl,
                lightweight = true,
            )
        } else {
            EmptyTrackLayout
        }

        val plainTextHeightPx = if (!lineWordByWord && line.text.isNotBlank()) {
            measureWrappedHeight(textMeasurer, line.text, mainStyle, flowWidth)
        } else {
            0f
        }

        val romanizedHeightPx = if (showTransliteration && translitTrack.boxes.isEmpty() && !line.romanizedText.isNullOrBlank()) {
            measureWrappedHeight(textMeasurer, line.romanizedText, subStyle, flowWidth)
        } else {
            0f
        }

        val translatedHeightPx = if (showTranslation && !line.translatedText.isNullOrBlank()) {
            measureWrappedHeight(textMeasurer, line.translatedText, subStyle, flowWidth) + round(fontSizePx * 0.2f)
        } else {
            0f
        }

        val bgRomanizedHeightPx = if (showTransliteration && line.hasBackgroundVocals && bgTranslitTrack.boxes.isEmpty() && !line.bgRomanizedText.isNullOrBlank()) {
            measureWrappedHeight(textMeasurer, line.bgRomanizedText, bgSubStyle, flowWidth)
        } else {
            0f
        }

        val bgTranslatedHeightPx = if (showTranslation && line.hasBackgroundVocals && !line.bgTranslatedText.isNullOrBlank()) {
            measureWrappedHeight(textMeasurer, line.bgTranslatedText, bgTransStyle, flowWidth)
        } else {
            0f
        }

        // Match lyrics.css .background-vocal-wrap padding-top/bottom: 0.6em (of bgFontSize = 0.6 * mainFontSize -> ~0.36em)
        val bgWrapPadPx = round(bgFontSizePx * 0.6f)
        val bgContentH = bgTrack.totalHeightPx + bgTranslitTrack.totalHeightPx + bgRomanizedHeightPx + bgTranslatedHeightPx
        val bgHeightPx = if (bgContentH > 0f) bgContentH + bgWrapPadPx else 0f

        val mainContentH = max(mainTrack.totalHeightPx, plainTextHeightPx) +
            translitTrack.totalHeightPx +
            romanizedHeightPx +
            translatedHeightPx

        val linePadVerticalPx = if (isPlainTextMode) round(fontSizePx * 0.3f) else linePadPx
        val lineHeightPx = mainContentH + linePadVerticalPx * 2f

        measuredLines.add(
            MeasuredLineLayout(
                line = line,
                offsetTopPx = runningY,
                offsetHeightPx = lineHeightPx,
                contentWidthPx = flowWidth,
                padLeftPx = padLeft,
                padRightPx = padRight,
                linePadVerticalPx = linePadVerticalPx,
                isRightAligned = isRightAligned,
                originIsRight = originIsRight,
                targetRight = targetRight,
                isJoiningScript = isJoining,
                bgHeightPx = bgHeightPx,
                bgTrack = bgTrack,
                bgTranslitTrack = bgTranslitTrack,
                mainTrack = mainTrack,
                translitTrack = translitTrack,
                plainTextHeightPx = plainTextHeightPx,
                romanizedHeightPx = romanizedHeightPx,
                translatedHeightPx = translatedHeightPx,
                bgRomanizedHeightPx = bgRomanizedHeightPx,
                bgTranslatedHeightPx = bgTranslatedHeightPx,
            )
        )
        runningY += lineHeightPx
    }

    val scrollHeightPx = runningY + if (isPlainTextMode) round(fontSizePx * 2f) else round(safeHeight)
    return MeasuredSongLayout(
        lines = measuredLines,
        linesColumnTopPx = linesColumnTopPx,
        scrollHeightPx = scrollHeightPx,
        scrollPaddingTopPx = scrollPaddingTopPx,
        fontSizePx = fontSizePx,
        isPlainTextMode = isPlainTextMode,
    )
}

private fun layoutTrackSyllables(
    syllables: List<YouLyTimedSyllable>,
    isBackground: Boolean,
    isPronunciation: Boolean,
    track: Int,
    style: TextStyle,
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
    lightweight: Boolean,
): MeasuredTrackLayout {
    data class RawPiece(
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
        groupCharLenMap[gid] = (groupCharLenMap[gid] ?: 0) + syl.text.trimEnd(' ').length
    }

    val pieces = ArrayList<RawPiece>(syllables.size)
    for ((idx, syl) in syllables.withIndex()) {
        if (syl.isBackground != isBackground) continue
        val hasTrailingSpace = syl.text.endsWith(" ")
        val trimmed = if (hasTrailingSpace) syl.text.trimEnd(' ') else syl.text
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
        val h = measured?.size?.height?.toFloat()?.coerceAtLeast(rowHeightPx) ?: rowHeightPx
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
        val groupWidth = grp.sumOf { (it.widthPx + it.gapAfterPx).toDouble() }.toFloat()
        if (activeRow.isNotEmpty() && cursorX + groupWidth > flowWidth) {
            rows.add(activeRow)
            activeRow = ArrayList()
            cursorX = 0f
        }
        for (p in grp) {
            if (activeRow.isNotEmpty() && cursorX + p.widthPx > flowWidth) {
                rows.add(activeRow)
                activeRow = ArrayList()
                cursorX = 0f
            }
            activeRow.add(p to cursorX)
            cursorX += p.widthPx + p.gapAfterPx
        }
    }
    if (activeRow.isNotEmpty()) rows.add(activeRow)

    val allBoxes = ArrayList<MeasuredSyllableBox>(pieces.size)
    val rowBoxLists = ArrayList<List<MeasuredSyllableBox>>(rows.size)
    var rowY = 0f

    for ((rowIdx, row) in rows.withIndex()) {
        val last = row.last()
        val rowContentW = last.second + last.first.widthPx
        val rowH = row.maxOfOrNull { it.first.heightPx } ?: rowHeightPx
        val shift = if (targetRight) max(0f, flowWidth - rowContentW) else 0f

        val rowBoxes = ArrayList<MeasuredSyllableBox>(row.size)
        for ((i, entry) in row.withIndex()) {
            val (p, localX) = entry
            val alignedX = if (isRtl) {
                (rowContentW - (localX + p.widthPx)) + shift
            } else {
                localX + shift
            }
            val readingDist = localX.toDouble()
            val nextLocalX = row.getOrNull(i + 1)?.second?.toDouble()
            val spanW = if (nextLocalX != null) {
                max(p.widthPx.toDouble(), nextLocalX - readingDist)
            } else {
                p.widthPx.toDouble()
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
            )
            rowBoxes.add(box)
            allBoxes.add(box)
        }
        rowBoxLists.add(rowBoxes)
        rowY += rowH
    }

    // Compute track lineEndTime matching lyricsRenderer.js:6039-6049 (including +500ms CJK tail)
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

    // Precompute 1:1 JS RowSweepTimeline + spring-damper filter for every visual row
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

    // Precompute whole-track growable word groups across ALL rows so multi-syllable/wrapped words share one center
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
    )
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

/**
 * 1:1 port of LyricsPlusRenderer._flattenSegments + _buildRowSweepTimeline + _applySpringToRowTimeline
 * (reference/YouLyPlusEngine/lyricsRenderer.js:5066-5280).
 */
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
