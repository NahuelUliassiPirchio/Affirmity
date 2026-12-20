package com.pirxhio.affirmity.ui.meditation

import com.pirxhio.affirmity.meditation.ClockEvent
import com.pirxhio.affirmity.meditation.MonotonicTimeSource
import com.pirxhio.affirmity.meditation.RealSessionClock
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class FreeMeditationTimerTest {
    @Test
    fun `timer advances and completes once without a screen reading its state`() = runTest {
        val clock = RealSessionClock(backgroundScope, MonotonicTimeSource { testScheduler.currentTime })
        val completions = mutableListOf<ClockEvent.Completed>()
        var gongs = 0
        val timer = FreeMeditationTimer(3, clock, wallClockMillis = { 100L })
        backgroundScope.launch { timer.collectClockEvents { gongs++ } }
        runCurrent()

        timer.toggle { startMillis ->
            assertEquals(100L, startMillis)
            val complete: (ClockEvent.Completed) -> Unit = { completions += it }
            complete
        }
        advanceTimeBy(1_000)
        runCurrent()
        assertEquals(2, timer.secondsRemaining)

        advanceTimeBy(2_000)
        runCurrent()
        advanceTimeBy(10_000)

        assertEquals(3_000L, completions.single().activeElapsedMillis)
        assertEquals(1, gongs)
        assertFalse(timer.isRunning)
        assertEquals(3, timer.secondsRemaining)
    }

    @Test
    fun `paused timer excludes time away and keeps the original completion callback`() = runTest {
        val clock = RealSessionClock(backgroundScope, MonotonicTimeSource { testScheduler.currentTime })
        val completions = mutableListOf<Pair<Long, Long>>()
        val timer = FreeMeditationTimer(4, clock, wallClockMillis = { testScheduler.currentTime })
        backgroundScope.launch { timer.collectClockEvents {} }
        runCurrent()

        timer.toggle { startMillis -> { event -> completions += startMillis to event.activeElapsedMillis } }
        advanceTimeBy(1_000)
        runCurrent()
        timer.toggle { error("Pause must not capture a new session") }
        val pausedTime = timer.secondsRemaining
        assertEquals(3, pausedTime)

        timer.applySavedDuration(60)
        advanceTimeBy(20_000)
        runCurrent()
        assertFalse(timer.isRunning)
        assertTrue(timer.hasStarted)
        assertEquals(pausedTime, timer.secondsRemaining)
        assertTrue(completions.isEmpty())

        timer.toggle { error("Resume must not capture a new session") }
        advanceTimeBy(3_000)
        runCurrent()

        assertEquals(listOf(0L to 4_000L), completions)
        assertFalse(timer.hasStarted)
        assertEquals(4, timer.secondsRemaining)
    }

    @Test
    fun `failed gong does not drop completion or stop subsequent timers`() = runTest {
        val clock = RealSessionClock(backgroundScope, MonotonicTimeSource { testScheduler.currentTime })
        val timer = FreeMeditationTimer(1, clock)
        var gongAttempts = 0
        var completions = 0
        backgroundScope.launch {
            timer.collectClockEvents {
                if (++gongAttempts == 1) throw IllegalStateException("Player unavailable")
            }
        }
        runCurrent()

        repeat(2) {
            timer.toggle { { completions++ } }
            advanceTimeBy(1_000)
            runCurrent()
            assertEquals(it + 1, completions)
        }
        assertEquals(2, gongAttempts)
    }
}
