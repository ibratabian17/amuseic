package com.amuseic.app.ui.player.lyrics

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

internal val YouLyJson = Json {
    ignoreUnknownKeys = true
    coerceInputValues = true
}

@Serializable
data class YouLyAssembledLyrics(
    val lines: List<YouLyTimedLine> = emptyList(),
    val isDualSide: Boolean = false,
    val isMixedDirection: Boolean = false,
    val isWordByWord: Boolean = true,
)

@Serializable
data class YouLyGapDotSyllable(
    val index: Int = 0,
    val startTimeMs: Double = 0.0,
    val durationMs: Double = 0.0,
    val endTimeMs: Double = 0.0,
)

@Serializable
data class YouLyWordSegment(
    val text: String? = null,
    val startTime: Double = 0.0,
    val endTime: Double = 0.0,
    val frac: Double = 0.0,
)

@Serializable
data class YouLyTimedWordGroup(
    val wordGroupIdx: Int = 0,
    val isBackground: Boolean = false,
    val isGrowable: Boolean = false,
    val allowBreak: Boolean = false,
    val startTimeMs: Double = 0.0,
    val durationMs: Double = 0.0,
    val endTimeMs: Double = 0.0,
    val wordCharLen: Int = 0,
    val hasTrailingSpace: Boolean = false,
    val syllableIndices: List<Int> = emptyList(),
    val totalNonSpaceChars: Int = 0,
    val isRtlWord: Boolean = false,
)

@Serializable
data class YouLyTimedLine(
    val id: String = "",
    val index: Int = 0,
    val isGap: Boolean = false,
    val isLyricsLine: Boolean = true,
    val startTimeMs: Double = 0.0,
    val endTimeMs: Double = 0.0,
    val text: String = "",
    val isRtl: Boolean = false,
    val singerSide: String = "none",
    val hasBackgroundVocals: Boolean = false,
    val bgOnTop: Boolean = false,
    val isLineBidi: Boolean = false,
    val isMetadata: Boolean = false,
    val syllables: List<YouLyTimedSyllable> = emptyList(),
    val wordGroups: List<YouLyTimedWordGroup> = emptyList(),
    val translitSyllables: List<YouLyTimedSyllable> = emptyList(),
    val gapDots: List<YouLyGapDotSyllable> = emptyList(),
    val translatedText: String? = null,
    val romanizedText: String? = null,
    val bgTranslatedText: String? = null,
    val bgRomanizedText: String? = null,
)

@Serializable
data class YouLyTimedSyllable(
    val text: String = "",
    val startTimeMs: Double = 0.0,
    val durationMs: Double = 0.0,
    val endTimeMs: Double = 0.0,
    val isBackground: Boolean = false,
    val isGrowable: Boolean = false,
    val syllableIdx: Int = 0,
    val graphemes: List<String> = emptyList(),
    val isWordEnd: Boolean = false,
    val wordGroupIdx: Int = 0,
    val wordStartMs: Double = 0.0,
    val wordDurationMs: Double = 0.0,
    val wordCharLen: Int = 0,
    val sylCharLen: Int = 0,
    val isSubSyllable: Boolean = false,
    val isStandaloneSyl: Boolean = false,
    val isSplitScript: Boolean = false,
    val charIndexOffset: Int = 0,
    val wordTotalChars: Int = 0,
    val romanizedText: String? = null,
    val origSylIdx: Int = 0,
    val isSplitPiece: Boolean = false,
    val origPiecePos: Int = 0,
    val origPieceCount: Int = 0,
    val segments: List<YouLyWordSegment>? = null,
    val linkedWordGroupIdx: Int? = null,
)

data class YouLyCharEmphasis(
    val txEm: Double = 0.0,
    val tyEm: Double = 0.0,
    val scale: Double = 1.0,
    val glowOpacity: Double = 0.0,
)

data class YouLyWordEval(
    val wordIndex: Int = 0,
    val track: Int = 0,
    val state: Int = 0,
    val maskPosX: Double = 0.0,
    val itemWidth: Double = 0.0,
    val fadeWidth: Double = 0.0,
    val dimAlpha: Double = 0.35,
    val rtl: Boolean = false,
    val liftEm: Double = 0.0,
    val charEmphasis: List<YouLyCharEmphasis> = emptyList(),
)

data class YouLyLineEval(
    val index: Int = 0,
    val isActive: Boolean = false,
    val isCatchingUp: Boolean = false,
    val isNoFade: Boolean = false,
    val isPast: Boolean = false,
    val positionClass: String = "",
    val scrollTranslateY: Double = 0.0,
    val bgSiblingTranslateY: Double = 0.0,
    val isGapOpen: Boolean = false,
    val gapOpacity: Double = 0.0,
    val gapLoopScale: Double = 1.0,
    val gapEndedScale: Double = 0.0,
    val gapDotAlphas: List<Double> = emptyList(),
    val bgProgress: Double = 0.0,
    val bgOpacity: Double = 0.0,
    val hasActiveBgAnim: Boolean = false,
)
