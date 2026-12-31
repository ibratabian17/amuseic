package com.amuseic.app.ui.player.lyrics

import android.os.Build
import android.view.Choreographer
import android.view.Display
import android.view.View
import androidx.annotation.RequiresApi
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.platform.LocalView
import kotlin.math.roundToLong

private const val DEFAULT_REFRESH_RATE_HZ = 60f
private const val MAX_DISPLAY_PRESENTATION_LEAD_MS = 120L
private const val FRAME_SPAN_SMOOTHING_DIVISOR = 8L

internal class FixedMotionDurationScale(
    override val scaleFactor: Float,
) : MotionDurationScale

@Composable
internal fun rememberDisplayPresentationLeadProvider(
    active: Boolean,
): AndroidLyricsPresentationLeadProvider {
    val view = LocalView.current
    val provider = remember(view) { AndroidLyricsPresentationLeadProvider(view) }
    DisposableEffect(provider, active) {
        if (active) {
            provider.start()
        } else {
            provider.stop()
        }
        onDispose { provider.stop() }
    }
    return provider
}

internal class AndroidLyricsPresentationLeadProvider(
    private val view: View,
) {
    private var smoothedFrameSpanNs = Long.MIN_VALUE
    private var sampledRefreshPeriodNs = 0L
    private var active = false
    private val vsyncTracker =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            Api33VsyncTracker()
        } else {
            null
        }

    fun start() {
        active = true
        vsyncTracker?.start()
    }

    fun stop() {
        active = false
        vsyncTracker?.stop()
    }

    fun leadMs(frameTimeNanos: Long): Long {
        if (!active) return 0L
        val display = view.display
        val refreshPeriodNs = refreshPeriodNanos(display)
        val halfRefreshNs = refreshPeriodNs / 2L
        if (smoothedFrameSpanNs > 0L && sampledRefreshPeriodNs != refreshPeriodNs) {
            smoothedFrameSpanNs = Long.MIN_VALUE
            vsyncTracker?.start()
        }
        val spanNs = if (smoothedFrameSpanNs > 0L) {
            smoothedFrameSpanNs
        } else {
            fallbackPipelineNanos(display, refreshPeriodNs)
        }
        val leadNs = if (frameTimeNanos > 0L) {
            val nowNs = System.nanoTime()
            var targetPresentNs = frameTimeNanos + spanNs
            if (targetPresentNs - nowNs < halfRefreshNs) {
                val missedFrames = ((nowNs + halfRefreshNs - targetPresentNs) / refreshPeriodNs) + 1L
                targetPresentNs += missedFrames * refreshPeriodNs
            }
            targetPresentNs - nowNs + halfRefreshNs
        } else {
            spanNs + halfRefreshNs
        }
        return (leadNs / 1_000_000L).coerceIn(0L, MAX_DISPLAY_PRESENTATION_LEAD_MS)
    }

    private fun refreshPeriodNanos(display: Display?): Long {
        val rate = display?.refreshRate?.takeIf { it.isFinite() && it >= 1f } ?: DEFAULT_REFRESH_RATE_HZ
        return (1_000_000_000.0 / rate.toDouble()).roundToLong()
    }

    private fun fallbackPipelineNanos(
        display: Display?,
        refreshPeriodNs: Long,
    ): Long {
        if (display == null) return refreshPeriodNs * 2L
        val deadlineNs = display.presentationDeadlineNanos.coerceAtLeast(0L)
        val appOffsetNs = display.appVsyncOffsetNanos.coerceIn(0L, refreshPeriodNs)
        val appFrameNs = (refreshPeriodNs - appOffsetNs).coerceAtLeast(0L)
        return (appFrameNs + deadlineNs).coerceAtLeast(refreshPeriodNs)
    }

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    private inner class Api33VsyncTracker : Choreographer.VsyncCallback {
        private var registered = false

        fun start() {
            if (!registered) {
                registered = true
                Choreographer.getInstance().postVsyncCallback(this)
            }
        }

        fun stop() {
            if (registered) {
                registered = false
                Choreographer.getInstance().removeVsyncCallback(this)
            }
        }

        override fun onVsync(data: Choreographer.FrameData) {
            registered = false
            if (!active) return
            val expectedPresentNs = data.preferredFrameTimeline.expectedPresentationTimeNanos
            val spanNs = (expectedPresentNs - data.frameTimeNanos).coerceAtLeast(0L)
            if (spanNs > 0L) {
                sampledRefreshPeriodNs = refreshPeriodNanos(view.display)
                smoothedFrameSpanNs = if (smoothedFrameSpanNs <= 0L) {
                    spanNs
                } else {
                    smoothedFrameSpanNs + (spanNs - smoothedFrameSpanNs) / FRAME_SPAN_SMOOTHING_DIVISOR
                }
            }
            if (active) start()
        }
    }
}
