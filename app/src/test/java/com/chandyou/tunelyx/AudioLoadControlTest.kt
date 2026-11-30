package com.chandyou.tunelyx

import androidx.media3.common.C
import androidx.media3.common.Timeline
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.LoadControl
import androidx.media3.exoplayer.analytics.PlayerId
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.TrackGroupArray
import androidx.media3.exoplayer.trackselection.ExoTrackSelection
import androidx.media3.exoplayer.upstream.Allocator
import com.chandyou.tunelyx.audio.PreviewCapLoadControl
import com.chandyou.tunelyx.model.PreloadMode
import com.chandyou.tunelyx.model.SleepTimerOption
import com.chandyou.tunelyx.model.StreamBufferPreset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AudioLoadControlTest {

    @Test
    fun previewCapLoadControl_implementsAllPlayerIdMethodsWithoutThrowing() {
        val baseLoadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(1500, 12000, 250, 500)
            .setPrioritizeTimeOverSizeThresholds(true)
            .setBackBuffer(0, false)
            .build()

        val loadControl = PreviewCapLoadControl(baseLoadControl)

        // Previously threw IllegalStateException: getBackBufferDurationUs not implemented
        assertEquals(baseLoadControl.getBackBufferDurationUs(PlayerId.UNSET), loadControl.getBackBufferDurationUs(PlayerId.UNSET))
        assertEquals(baseLoadControl.retainBackBufferFromKeyframe(PlayerId.UNSET), loadControl.retainBackBufferFromKeyframe(PlayerId.UNSET))
        assertNotNull(loadControl.allocator)

        loadControl.onPrepared(PlayerId.UNSET)
        loadControl.shouldContinuePreloading(Timeline.EMPTY, MediaSource.MediaPeriodId(Any()), 5_000_000L)
        loadControl.onStopped(PlayerId.UNSET)
        loadControl.onReleased(PlayerId.UNSET)
    }

    @Test
    fun previewCapLoadControl_overridesAllNonDeprecatedLoadControlMethods() {
        val wrapperMethods = PreviewCapLoadControl::class.java.declaredMethods
            .map { "${it.name}(${it.parameterTypes.joinToString(",") { p -> p.name }})" }
            .toSet()

        val activeInterfaceMethods = LoadControl::class.java.declaredMethods.filter { method ->
            method.getAnnotation(java.lang.Deprecated::class.java) == null &&
                !method.isSynthetic
        }

        for (method in activeInterfaceMethods) {
            val sig = "${method.name}(${method.parameterTypes.joinToString(",") { p -> p.name }})"
            assertTrue(
                "PreviewCapLoadControl must explicitly override $sig instead of relying on Kotlin interface delegation",
                wrapperMethods.contains(sig)
            )
        }
    }

    @Test
    fun previewCapLoadControl_capsShouldContinueLoadingBeyondPreviewLimit() {
        var delegateCalls = 0
        val delegate = object : LoadControl {
            private val backing = DefaultLoadControl.Builder().build()
            override fun onPrepared(playerId: PlayerId) = backing.onPrepared(playerId)
            override fun onTracksSelected(
                parameters: LoadControl.Parameters,
                trackGroups: TrackGroupArray,
                trackSelections: Array<out ExoTrackSelection?>
            ) = backing.onTracksSelected(parameters, trackGroups, trackSelections)
            override fun onStopped(playerId: PlayerId) = backing.onStopped(playerId)
            override fun onReleased(playerId: PlayerId) = backing.onReleased(playerId)
            override fun getAllocator(): Allocator = backing.allocator
            override fun getBackBufferDurationUs(playerId: PlayerId): Long = backing.getBackBufferDurationUs(playerId)
            override fun retainBackBufferFromKeyframe(playerId: PlayerId): Boolean = backing.retainBackBufferFromKeyframe(playerId)
            override fun shouldContinueLoading(parameters: LoadControl.Parameters): Boolean {
                delegateCalls++
                return true
            }
            override fun shouldContinuePreloading(
                timeline: Timeline,
                mediaPeriodId: MediaSource.MediaPeriodId,
                bufferedDurationUs: Long
            ): Boolean = backing.shouldContinuePreloading(timeline, mediaPeriodId, bufferedDurationUs)
            override fun shouldStartPlayback(parameters: LoadControl.Parameters): Boolean = backing.shouldStartPlayback(parameters)
        }

        val capped = PreviewCapLoadControl(delegate, maxBufferedPositionUs = 31_500_000L)
        val underCap = LoadControl.Parameters(
            PlayerId.UNSET,
            androidx.media3.common.Timeline.EMPTY,
            androidx.media3.exoplayer.source.MediaSource.MediaPeriodId(Any()),
            10_000_000L,
            5_000_000L,
            1.0f,
            true,
            false,
            C.TIME_UNSET
        )
        val overCap = LoadControl.Parameters(
            PlayerId.UNSET,
            androidx.media3.common.Timeline.EMPTY,
            androidx.media3.exoplayer.source.MediaSource.MediaPeriodId(Any()),
            20_000_000L,
            12_000_000L,
            1.0f,
            true,
            false,
            C.TIME_UNSET
        )

        assertTrue(capped.shouldContinueLoading(underCap))
        assertEquals(1, delegateCalls)
        assertFalse(capped.shouldContinueLoading(overCap))
        assertEquals(1, delegateCalls)
    }

    @Test
    fun streamBufferPresetAndSleepTimerOptions_haveOrderedValidValues() {
        assertTrue(StreamBufferPreset.COMPACT.minBufferMs < StreamBufferPreset.BALANCED.minBufferMs)
        assertTrue(StreamBufferPreset.BALANCED.maxBufferMs < StreamBufferPreset.LARGE.maxBufferMs)
        assertTrue(StreamBufferPreset.entries.all { it.playbackStartMs <= it.minBufferMs })

        assertEquals(listOf(PreloadMode.ALWAYS, PreloadMode.WIFI_ONLY, PreloadMode.OFF), PreloadMode.entries)
        assertEquals(null, SleepTimerOption.OFF.durationMinutes)
        assertEquals(0, SleepTimerOption.END_OF_PREVIEW.durationMinutes)
        assertEquals(15, SleepTimerOption.MIN_15.durationMinutes)
        assertEquals(30, SleepTimerOption.MIN_30.durationMinutes)
        assertEquals(60, SleepTimerOption.MIN_60.durationMinutes)
    }
}
