package com.example.learndsandalgorithm.presentation.learn

import androidx.compose.runtime.saveable.SaverScope
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import com.example.learndsandalgorithm.data.repository.PlaybackPreferencesRepository
import com.russhwolf.settings.MapSettings

class VisualizerPlaybackStateTest {
    @Test fun pauseAndResumeBeforeAnOldDelayFinishesDoesNotAdvanceTheNewRun() = runBlocking {
        val state = VisualizerPlaybackState(initialStep = 0, stepCount = 3)
        state.togglePlayback()
        val oldGate = CompletableDeferred<Unit>()
        val old = launch(start = CoroutineStart.UNDISPATCHED) {
            advancePlaybackAfterDelay(state, 1000) { oldGate.await() }
        }
        state.togglePlayback()
        state.togglePlayback()
        val newGate = CompletableDeferred<Unit>()
        val current = launch(start = CoroutineStart.UNDISPATCHED) {
            advancePlaybackAfterDelay(state, 1000) { newGate.await() }
        }
        oldGate.complete(Unit)
        old.join()
        assertEquals(0, state.safeStepIndex)
        assertTrue(state.isPlaying)
        newGate.complete(Unit)
        current.join()
        assertEquals(1, state.safeStepIndex)
    }

    @Test fun directPauseAndResumeAlsoInvalidatesAnEarlierDelay() = runBlocking {
        val state = VisualizerPlaybackState(initialStep = 0, stepCount = 3)
        state.isPlaying = true
        val gate = CompletableDeferred<Unit>()
        val old = launch(start = CoroutineStart.UNDISPATCHED) {
            advancePlaybackAfterDelay(state, 1000) { gate.await() }
        }
        state.isPlaying = false
        state.isPlaying = true
        gate.complete(Unit)
        old.join()
        assertEquals(0, state.safeStepIndex)
        assertTrue(state.isPlaying)
    }

    @Test fun savedDefaultInitializesNewVisualizerWithoutPersistingTemporaryChanges() {
        val preferences = PlaybackPreferencesRepository(MapSettings())
        preferences.setDefaultSpeed(1.5f)
        val first = VisualizerSpeedState(preferences.getDefaultSpeed())
        assertEquals(1.5f, first.multiplier)
        first.multiplier = 2f
        assertEquals(1.5f, preferences.getDefaultSpeed())
        val next = VisualizerSpeedState(preferences.getDefaultSpeed())
        assertEquals(1.5f, next.multiplier)
    }
    @Test fun cancelledDelayCannotDuplicateOrSkipAnAutomaticStep() = runBlocking {
        val state = VisualizerPlaybackState(initialStep = 0, stepCount = 4)
        state.togglePlayback()
        val oldGate = CompletableDeferred<Unit>()
        val old = launch(start = CoroutineStart.UNDISPATCHED) {
            advancePlaybackAfterDelay(state, playbackDelay(1000, 1f)) { oldGate.await() }
        }
        old.cancelAndJoin()
        val newGate = CompletableDeferred<Unit>()
        val next = launch(start = CoroutineStart.UNDISPATCHED) {
            advancePlaybackAfterDelay(state, playbackDelay(1000, 2f)) { newGate.await() }
        }
        oldGate.complete(Unit)
        assertEquals(0, state.safeStepIndex)
        newGate.complete(Unit)
        next.join()
        assertEquals(1, state.safeStepIndex)
        state.togglePlayback()
        advancePlaybackAfterDelay(state, 500) { error("Paused playback must not wait") }
        assertEquals(1, state.safeStepIndex)
    }
    @Test fun manualStepDuringPendingDelayDoesNotAdvanceTwice() = runBlocking {
        val state = VisualizerPlaybackState(initialStep = 0, stepCount = 4)
        val gate = CompletableDeferred<Unit>()
        state.togglePlayback()
        val pending = launch(start = CoroutineStart.UNDISPATCHED) {
            advancePlaybackAfterDelay(state, 1000) { gate.await() }
        }
        state.next()
        gate.complete(Unit)
        pending.join()
        assertEquals(1, state.safeStepIndex)
        assertFalse(state.isPlaying)
    }
    @Test fun playbackSpeedsScaleDelayWithoutMovingPosition() {
        val state = VisualizerPlaybackState(initialStep = 0, stepCount = 5)
        state.next()
        val speed = VisualizerSpeedState()
        assertEquals(1f, speed.multiplier)
        listOf(0.5f to 2000L, 1f to 1000L, 1.5f to 666L, 2f to 500L).forEach { (value, expected) ->
            speed.multiplier = value
            assertEquals(expected, playbackDelay(1000L, speed.multiplier))
            assertEquals(1, state.safeStepIndex)
        }
    }

    @Test fun changingSpeedPreservesPlayingAndPausedState() {
        val playback = VisualizerPlaybackState(initialStep = 0, stepCount = 4)
        val speed = VisualizerSpeedState()
        playback.next()
        playback.togglePlayback()
        speed.multiplier = 2f
        assertTrue(playback.isPlaying)
        assertEquals(1, playback.safeStepIndex)
        playback.togglePlayback()
        speed.multiplier = 0.5f
        assertFalse(playback.isPlaying)
        assertEquals(1, playback.safeStepIndex)
        playback.next()
        assertEquals(2, playback.safeStepIndex)
        playback.reset()
        assertEquals(0, playback.safeStepIndex)
        assertFalse(playback.isPlaying)
    }

    @Test
    fun initialStateZeroBehavesCorrectly() {
        val state = VisualizerPlaybackState(initialStep = 0, stepCount = 5)

        assertEquals(0, state.safeStepIndex)
        assertEquals(0, state.minStepIndex)
        assertEquals(4, state.maxStepIndex)
        assertFalse(state.isCompleted)
        assertFalse(state.canGoPrevious)
        assertFalse(state.isPlaying)
    }

    @Test
    fun initialStateMinusOneBehavesCorrectlyForUnstartedVisualizers() {
        val state = VisualizerPlaybackState(initialStep = -1, stepCount = 5)

        assertEquals(-1, state.safeStepIndex)
        assertEquals(-1, state.minStepIndex)
        assertEquals(4, state.maxStepIndex)
        assertFalse(state.isCompleted)
        assertFalse(state.canGoPrevious)

        state.next()
        assertEquals(0, state.safeStepIndex)
        assertTrue(state.canGoPrevious)

        state.previous()
        assertEquals(-1, state.safeStepIndex)
        assertFalse(state.canGoPrevious)
    }

    @Test
    fun previousAndNextBoundariesRespectStepLimits() {
        val state = VisualizerPlaybackState(initialStep = 0, stepCount = 3)

        assertEquals(0, state.safeStepIndex)
        state.previous() // Should remain at 0
        assertEquals(0, state.safeStepIndex)

        state.next() // Advance to 1
        assertEquals(1, state.safeStepIndex)
        assertTrue(state.canGoPrevious)

        state.next() // Advance to 2 (last step)
        assertEquals(2, state.safeStepIndex)
        assertTrue(state.isCompleted)

        state.next() // Should stay at 2
        assertEquals(2, state.safeStepIndex)
    }

    @Test
    fun resetRestoresInitialStepAndPausesPlayback() {
        val state = VisualizerPlaybackState(initialStep = -1, stepCount = 4)
        state.next()
        state.next()
        state.isPlaying = true

        assertEquals(1, state.safeStepIndex)
        assertTrue(state.isPlaying)

        state.reset()
        assertEquals(-1, state.safeStepIndex)
        assertFalse(state.isPlaying)
    }

    @Test
    fun togglePlaybackEnablesAndDisablesPlaybackUntilCompleted() {
        val state = VisualizerPlaybackState(initialStep = 0, stepCount = 2)

        assertFalse(state.isPlaying)
        state.togglePlayback()
        assertTrue(state.isPlaying)

        state.togglePlayback()
        assertFalse(state.isPlaying)

        state.next() // Move to step 1 (completed)
        assertTrue(state.isCompleted)

        state.togglePlayback() // Cannot play when completed
        assertFalse(state.isPlaying)
    }

    @Test
    fun emptyTracesAreMarkedCompletedSafely() {
        val state = VisualizerPlaybackState(initialStep = 0, stepCount = 0)

        assertTrue(state.isCompleted)
        assertFalse(state.canGoPrevious)
        assertEquals(0, state.safeStepIndex)

        state.next()
        assertEquals(0, state.safeStepIndex)

        state.togglePlayback()
        assertFalse(state.isPlaying)
    }

    @Test
    fun saverPreservesStepIndexAndKeepsPlayingTransient() {
        val state = VisualizerPlaybackState(initialStep = 0, stepCount = 5)
        state.next()
        state.next()
        state.isPlaying = true

        assertEquals(2, state.safeStepIndex)
        assertTrue(state.isPlaying)

        val saver = VisualizerPlaybackState.saver(initialStep = 0, stepCount = 5)
        val dummyScope = SaverScope { true }
        val saved = with(saver) { dummyScope.save(state) }
        assertEquals(2, saved)

        val restored = saver.restore(saved!!)
        requireNotNull(restored)

        assertEquals(2, restored.safeStepIndex)
        assertFalse(restored.isPlaying) // Must be transient and false after recreation
    }
}
